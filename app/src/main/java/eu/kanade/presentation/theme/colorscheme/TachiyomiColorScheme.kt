package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Colors for Fukurō Brand Theme (Yellow & AMOLED Black like the logo)
 *
 * Key colors:
 * Primary: #E5A823 (Fukurō Yellow)
 * Background / Surface: #000000 (AMOLED Black)
 * Surface Variant: #1C1E20 (Logo Dark Accent)
 */
internal object TachiyomiColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFFE5A823),
        onPrimary = Color(0xFF1C1E20),
        primaryContainer = Color(0xFF382A08),
        onPrimaryContainer = Color(0xFFFFDF9E),
        inversePrimary = Color(0xFFE5A823),
        secondary = Color(0xFFE5A823), // Unread badge
        onSecondary = Color(0xFF1C1E20), // Unread badge text
        secondaryContainer = Color(0xFF382A08), // Navigation bar selector pill & progress indicator (remaining)
        onSecondaryContainer = Color(0xFFFFDF9E), // Navigation bar selector icon
        tertiary = Color(0xFFE5A823), // Downloaded badge
        onTertiary = Color(0xFF1C1E20), // Downloaded badge text
        tertiaryContainer = Color(0xFF382A08),
        onTertiaryContainer = Color(0xFFFFDF9E),
        background = Color(0xFF000000),
        onBackground = Color(0xFFFFFFFF),
        surface = Color(0xFF000000),
        onSurface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFF1C1E20), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFFC7C5D0),
        surfaceTint = Color(0xFFE5A823),
        inverseSurface = Color(0xFFE3E2E6),
        inverseOnSurface = Color(0xFF1C1E20),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF8F9099),
        outlineVariant = Color(0xFF2C2D30),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF0B0C0D),
        surfaceContainer = Color(0xFF141517), // Navigation bar background
        surfaceContainerHigh = Color(0xFF1C1E20),
        surfaceContainerHighest = Color(0xFF25272A),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF9E6E00),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDF9E),
        onPrimaryContainer = Color(0xFF261A00),
        inversePrimary = Color(0xFFE5A823),
        secondary = Color(0xFF9E6E00), // Unread badge
        onSecondary = Color(0xFFFFFFFF), // Unread badge text
        secondaryContainer = Color(0xFFFFDF9E), // Navigation bar selector pill & progress indicator (remaining)
        onSecondaryContainer = Color(0xFF261A00), // Navigation bar selector icon
        tertiary = Color(0xFF9E6E00), // Downloaded badge
        onTertiary = Color(0xFFFFFFFF), // Downloaded badge text
        tertiaryContainer = Color(0xFFFFDF9E),
        onTertiaryContainer = Color(0xFF261A00),
        background = Color(0xFFFFFDF9),
        onBackground = Color(0xFF1C1E20),
        surface = Color(0xFFFFFDF9),
        onSurface = Color(0xFF1C1E20),
        surfaceVariant = Color(0xFFF3EDDF), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFF4C473B),
        surfaceTint = Color(0xFF9E6E00),
        inverseSurface = Color(0xFF32302A),
        inverseOnSurface = Color(0xFFF6F0E7),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF7E7769),
        outlineVariant = Color(0xFFCFC6B4),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF9F3EA),
        surfaceContainer = Color(0xFFF4EEE5), // Navigation bar background
        surfaceContainerHigh = Color(0xFFEEE8DF),
        surfaceContainerHighest = Color(0xFFE8E2D9),
    )
}
