package tachiyomi.core.common.storage

import android.content.Context
import java.io.File

class UniFileTempFileManager(
    context: Context,
) {

    private val dir = File(context.externalCacheDir, "tmp")

    fun deleteTempFiles() {
        dir.deleteRecursively()
    }
}
