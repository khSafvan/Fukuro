package eu.kanade.tachiyomi.ui.main

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.SurfaceTexture
import android.os.SystemClock
import android.provider.Settings
import android.view.TextureView
import android.view.ViewGroup
import androidx.core.graphics.PathParser
import kotlin.concurrent.thread
import kotlin.math.min

/**
 * Pure native vector liquid-in-tube splash loader.
 * Renders on a dedicated background thread at 60 fps to ensure silky-smooth
 * animation even while Jetpack Compose is compiling and composing the UI on the main thread.
 */
class LiquidOwlSplashView(
    context: Context,
    private val isMonochrome: Boolean,
) : TextureView(context), TextureView.SurfaceTextureListener {

    private val bgColor = if (isMonochrome) Color.WHITE else Color.parseColor("#E5A823")
    private val strokeColor = Color.BLACK

    private val pathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = strokeColor
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private class ContourData(
        val originalPath: Path,
        var scaledPath: Path = Path(),
        var measure: PathMeasure = PathMeasure(),
        var scaledLength: Float = 0f,
    )

    private val contours = mutableListOf<ContourData>()
    private val originalBoundsWidth = 592f
    private val originalBoundsHeight = 580f
    private val viewBoxOffsetX = -40f
    private val viewBoxOffsetY = -20f

    @Volatile
    private var isDone = false

    @Volatile
    private var isDismissing = false

    @Volatile
    private var fillStartTime = 0L

    @Volatile
    private var isRunning = false

    private val startTime = SystemClock.uptimeMillis()
    private val prefersReducedMotion: Boolean
    private val drawSegmentPath = Path()

    private var renderThread: Thread? = null

    init {
        surfaceTextureListener = this
        isOpaque = true
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )

        prefersReducedMotion = try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        } catch (_: Exception) {
            false
        }

        // Initialize SVG paths
        parseContours(MASTER_CONTOURS)
        parseContours(LEFT_EYE)
        parseContours(RIGHT_EYE)
    }

    private fun parseContours(pathString: String) {
        val path = PathParser.createPathFromPathData(pathString) ?: return
        val measure = PathMeasure(path, false)
        do {
            val len = measure.length
            if (len > 0f) {
                val dst = Path()
                measure.getSegment(0f, len, dst, true)
                contours.add(ContourData(dst))
            }
        } while (measure.nextContour())
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        setupScaling(width, height)
        startRenderer()
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        setupScaling(width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        stopRenderer()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
        // No-op
    }

    private fun setupScaling(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return

        val density = resources.displayMetrics.density
        val maxLogoPx = 320f * density
        val targetSize = min(w * 0.78f, maxLogoPx)
        val scale = targetSize / originalBoundsWidth

        pathPaint.strokeWidth = 9f * scale

        val targetLeft = (w - targetSize) / 2f
        val targetTop = (h - (originalBoundsHeight * scale)) / 2f

        val matrix = Matrix()
        matrix.postTranslate(-viewBoxOffsetX, -viewBoxOffsetY)
        matrix.postScale(scale, scale)
        matrix.postTranslate(targetLeft, targetTop)

        synchronized(contours) {
            for (contour in contours) {
                contour.scaledPath = Path()
                contour.originalPath.transform(matrix, contour.scaledPath)
                contour.measure = PathMeasure(contour.scaledPath, false)
                contour.scaledLength = contour.measure.length
            }
        }
    }

    private fun startRenderer() {
        if (isRunning) return
        isRunning = true

        renderThread = thread(name = "LiquidOwlRenderer", isDaemon = true) {
            while (isRunning) {
                val canvas = lockCanvas()
                if (canvas != null) {
                    try {
                        renderFrame(canvas)
                    } finally {
                        unlockCanvasAndPost(canvas)
                    }
                }
                // Target ~60 fps
                SystemClock.sleep(16)
            }
        }
    }

    private fun stopRenderer() {
        isRunning = false
        renderThread?.interrupt()
        renderThread = null
    }

    private fun renderFrame(canvas: Canvas) {
        canvas.drawColor(bgColor)

        synchronized(contours) {
            if (contours.isEmpty()) return

            if (prefersReducedMotion) {
                for (contour in contours) {
                    canvas.drawPath(contour.scaledPath, pathPaint)
                }
                return
            }

            val now = SystemClock.uptimeMillis()

            if (isDone) {
                // When done, fill completely over 350ms
                val fillElapsed = (now - fillStartTime).coerceAtLeast(0L)
                val fillProgress = (fillElapsed / 350f).coerceIn(0f, 1f)

                for (contour in contours) {
                    val len = contour.scaledLength
                    if (len <= 0f) continue
                    if (fillProgress >= 0.999f) {
                        canvas.drawPath(contour.scaledPath, pathPaint)
                    } else {
                        drawSegmentPath.reset()
                        contour.measure.getSegment(0f, fillProgress * len, drawSegmentPath, true)
                        canvas.drawPath(drawSegmentPath, pathPaint)
                    }
                }
                return
            }

            // Active liquid loop matching @keyframes liquidLoop:
            // 0%: dash 50, gap 50, offset 0
            // 35%: dash 100, gap 0, offset -35
            // 65%: dash 100, gap 0, offset -65
            // 100%: dash 50, gap 50, offset -100
            val loopCycleMs = 2200L
            val elapsed = (now - startTime) % loopCycleMs
            val p = elapsed.toFloat() / loopCycleMs.toFloat()

            val dashPercent: Float
            val offsetPercent: Float

            when {
                p < 0.35f -> {
                    val frac = p / 0.35f
                    dashPercent = 50f + 50f * frac
                    offsetPercent = -35f * frac
                }
                p < 0.65f -> {
                    val frac = (p - 0.35f) / 0.30f
                    dashPercent = 100f
                    offsetPercent = -35f - 30f * frac
                }
                else -> {
                    val frac = (p - 0.65f) / 0.35f
                    dashPercent = 100f - 50f * frac
                    offsetPercent = -65f - 35f * frac
                }
            }

            val startPercent = (-offsetPercent) % 100f
            val endPercent = startPercent + dashPercent

            for (contour in contours) {
                val len = contour.scaledLength
                if (len <= 0f) continue

                if (dashPercent >= 99.9f) {
                    canvas.drawPath(contour.scaledPath, pathPaint)
                } else {
                    drawSegmentPath.reset()
                    val s = (startPercent / 100f) * len
                    val e = (endPercent / 100f) * len

                    if (e <= len) {
                        contour.measure.getSegment(s, e, drawSegmentPath, true)
                    } else {
                        contour.measure.getSegment(s, len, drawSegmentPath, true)
                        contour.measure.getSegment(0f, e - len, drawSegmentPath, true)
                    }
                    canvas.drawPath(drawSegmentPath, pathPaint)
                }
            }
        }
    }

    fun dismiss(onDismissed: () -> Unit) {
        if (isDismissing) return
        isDismissing = true

        if (prefersReducedMotion) {
            stopRenderer()
            (parent as? ViewGroup)?.removeView(this@LiquidOwlSplashView)
            onDismissed()
            return
        }

        // Ensure the loading animation plays at least one clean cycle so the whole logo
        // is visible and not just a split-second flash
        val elapsed = SystemClock.uptimeMillis() - startTime
        val minDisplayTime = 2200L
        val remainingDelay = (minDisplayTime - elapsed).coerceAtLeast(0L)

        postDelayed({
            fillStartTime = SystemClock.uptimeMillis()
            isDone = true

            // After 350ms of filling solid, fade out smoothly over 400ms
            postDelayed({
                animate()
                    .alpha(0f)
                    .setDuration(400L)
                    .withEndAction {
                        stopRenderer()
                        (parent as? ViewGroup)?.removeView(this@LiquidOwlSplashView)
                        onDismissed()
                    }
                    .start()
            }, 350L)
        }, remainingDelay)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopRenderer()
    }

    companion object {
        private const val MASTER_CONTOURS =
            "M108.652,443.615c0,5.83 4.726,10.557 10.557,10.557h79.632l-7.151,19.844c-3.132,8.677 -1.836,18.366,3.467,25.918c5.305,7.555,13.982,12.066,23.212,12.066h75.262c9.23,0 17.907,-4.511 23.212,-12.066c5.303,-7.552 6.599,-17.241 3.468,-25.914l-7.153,-19.849h79.633c5.829,0 10.557,-4.726 10.557,-10.557s-4.727,-10.557 -10.557,-10.557h-75.498c44.079,-32.422 72.577,-98.13 72.577,-171.147c0,-21.141 -2.356,-41.867 -7.001,-61.673c8.907,-18.778 13.421,-38.926 13.421,-59.949c0,-10.726 -1.228,-21.379 -3.624,-31.701c-0.087,-0.666 -0.233,-1.333 -0.454,-1.993c-0.024,-0.072 -0.05,-0.146 -0.074,-0.215c-7.387,-29.755 -24.694,-56.689 -48.813,-75.895C318.279,10.541 288.083,0 256.001,0c-32.071,0 -62.26,10.536 -87.303,30.47c-24.224,19.282 -41.587,46.353 -48.92,76.231c-0.052,0.186 -0.096,0.372 -0.137,0.558c-2.603,10.718 -3.928,21.828 -3.928,33.03c0,21.026 4.515,41.172 13.421,59.947c-4.645,19.808 -7.001,40.535 -7.001,61.675c0,73.018 28.498,138.725 72.578,171.147h-75.5C113.378,433.058 108.652,437.784 108.652,443.615z M212.436,487.801c-0.65,-0.926 -2.038,-3.426 -0.886,-6.62l9.733,-27.009h24.16v36.715h-27.075C214.97,490.887 213.088,488.729 212.436,487.801z M300.451,481.185c1.153,3.191 -0.236,5.69 -0.887,6.616c-0.651,0.928 -2.534,3.086 -5.933,3.086h-27.074v-36.715h24.16L300.451,481.185z M346.024,364.611c-10.012,20.099 -22.973,36.758 -37.554,48.553c11.243,-20.664 20.056,-48.428 25.418,-81.678c0.929,-5.756 -2.984,-11.174 -8.741,-12.103c-5.756,-0.928 -11.174,2.985 -12.102,8.741c-9.845,61.039 -33.054,104.187 -56.483,104.929c-0.185,0.006 -0.378,0.004 -0.562,0.004c-0.184,0 -0.376,0.002 -0.605,-0.005c-28.706,-0.91 -60.642,-69.481 -61.528,-166.984c19.217,9.512 40.376,14.497 62.133,14.497c21.757,0 42.916,-4.985 62.133,-14.496c-0.016,1.69 -0.038,3.375 -0.073,5.042c-0.119,5.828 4.509,10.652 10.338,10.771c0.074,0.001 0.148,0.002 0.221,0.002c5.729,0 10.432,-4.586 10.55,-10.34c0.065,-3.175 0.098,-6.416 0.098,-9.633c0,-2.796 -0.031,-5.703 -0.084,-8.671c10.207,-7.528 19.35,-16.402 27.16,-26.335c1.586,11.45 2.413,23.147 2.413,35.005C368.757,299.243 360.895,334.756 346.024,364.611z M149.714,194.254c-0.054,-0.108 -0.102,-0.22 -0.16,-0.324c-8.443,-16.707 -12.728,-34.751 -12.728,-53.641c0,-9.422 1.102,-18.755 3.268,-27.77c7.79,-21.391 28.232,-35.731 51.042,-35.731c14.505,0 28.147,5.648 38.405,15.896c10.256,10.266 15.904,23.907 15.904,38.413v45.531c0,5.83 4.726,10.557 10.557,10.557c5.829,0 10.557,-4.726 10.557,-10.557v-45.531c0,-14.506 5.649,-28.147 15.897,-38.405c10.266,-10.256 23.907,-15.904 38.413,-15.904c22.828,0 43.274,14.358 51.052,35.778c2.157,9.004 3.257,18.327 3.257,27.724c0,19 -4.331,37.147 -12.874,53.938c-9.168,18.034 -22.897,33.561 -39.707,44.902c-19.696,13.295 -42.724,20.323 -66.594,20.323s-46.897,-7.028 -66.596,-20.325C172.607,227.794 158.883,212.278 149.714,194.254z M256.001,21.113c34.195,0 65.477,14.369 87.425,38.031c-7.18,-2.258 -14.769,-3.47 -22.559,-3.47c-20.141,0 -39.082,7.842 -53.341,22.088c-4.496,4.5 -8.35,9.469 -11.525,14.794c-3.177,-5.327 -7.032,-10.298 -11.531,-14.802c-14.253,-14.239 -33.195,-22.081 -53.335,-22.081c-7.791,0 -15.38,1.212 -22.561,3.471C190.523,35.483 221.806,21.113 256.001,21.113z M165.977,364.611c-14.871,-29.854 -22.733,-65.367 -22.733,-102.7c0,-11.858 0.828,-23.555 2.413,-35.005c7.81,9.933 16.953,18.807 27.159,26.334c-0.054,2.958 -0.083,5.835 -0.083,8.671c0,49.425 7.716,96.16 21.727,131.595c2.832,7.162 5.881,13.736 9.122,19.701C188.98,401.408 176.001,384.733 165.977,364.611z"

        private const val LEFT_EYE =
            "M221.479,136.388c0,-16.731 -13.613,-30.344 -30.345,-30.344s-30.345,13.613 -30.345,30.344c0,16.732 13.613,30.345 30.345,30.345S221.479,153.121 221.479,136.388z M181.903,136.388c0,-5.09 4.141,-9.231 9.232,-9.231c5.09,0 9.232,4.14 9.232,9.231c0,5.09 -4.141,9.232 -9.232,9.232C186.044,145.62 181.903,141.479 181.903,136.388z"

        private const val RIGHT_EYE =
            "M320.866,166.734c16.732,0 30.344,-13.613 30.344,-30.345c0,-16.731 -13.613,-30.344 -30.344,-30.344c-16.731,0 -30.344,13.613 -30.344,30.344C290.522,153.121 304.135,166.734 320.866,166.734z M320.866,127.158c5.089,0 9.231,4.14 9.231,9.231c0,5.09 -4.141,9.232 -9.232,9.232c-5.089,0 -9.231,-4.141 -9.231,-9.232C311.635,131.298 315.777,127.158 320.866,127.158z"
    }
}
