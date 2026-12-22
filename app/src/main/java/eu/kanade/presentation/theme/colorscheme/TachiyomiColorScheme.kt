package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Default MangaAPP theme: reading-lamp amber over ink.
 */
internal object TachiyomiColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFFFFC65C),
        onPrimary = Color(0xFF412D00),
        primaryContainer = Color(0xFF5D4200),
        onPrimaryContainer = Color(0xFFFFDEA6),
        inversePrimary = Color(0xFF7B5800),
        secondary = Color(0xFFFFC65C), // Unread badge
        onSecondary = Color(0xFF412D00), // Unread badge text
        secondaryContainer = Color(0xFF54431F), // Navigation bar selector pill & pro
        onSecondaryContainer = Color(0xFFFFDFA3), // Navigation bar selector icon
        tertiary = Color(0xFF8FD6B4), // Downloaded badge
        onTertiary = Color(0xFF00382A), // Downloaded badge text
        tertiaryContainer = Color(0xFF1E5140),
        onTertiaryContainer = Color(0xFFAAF2D0),
        background = Color(0xFF131418),
        onBackground = Color(0xFFE6E3DD),
        surface = Color(0xFF131418),
        onSurface = Color(0xFFE6E3DD),
        surfaceVariant = Color(0xFF1C1D22), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFFCBC5B9),
        surfaceTint = Color(0xFFFFC65C),
        inverseSurface = Color(0xFFE6E3DD),
        inverseOnSurface = Color(0xFF1D1B17),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF958F83),
        outlineVariant = Color(0xFF48453D),
        surfaceContainerLowest = Color(0xFF0E0F12),
        surfaceContainerLow = Color(0xFF18191D),
        surfaceContainer = Color(0xFF1C1D22), // Navigation bar background
        surfaceContainerHigh = Color(0xFF26272D),
        surfaceContainerHighest = Color(0xFF313239),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF7B5800),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDEA6),
        onPrimaryContainer = Color(0xFF271900),
        inversePrimary = Color(0xFFFFC65C),
        secondary = Color(0xFF7B5800), // Unread badge
        onSecondary = Color(0xFFFFFFFF), // Unread badge text
        secondaryContainer = Color(0xFFFBE3B4), // Navigation bar selector pill & progress indicator (remaining)
        onSecondaryContainer = Color(0xFF271900), // Navigation bar selector icon
        tertiary = Color(0xFF1F6B52), // Downloaded badge
        onTertiary = Color(0xFFFFFFFF), // Downloaded badge text
        tertiaryContainer = Color(0xFFAAF2D0),
        onTertiaryContainer = Color(0xFF002117),
        background = Color(0xFFFFFBF5),
        onBackground = Color(0xFF1D1B17),
        surface = Color(0xFFFFFBF5),
        onSurface = Color(0xFF1D1B17),
        surfaceVariant = Color(0xFFF4EDE1), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFF4C463A),
        surfaceTint = Color(0xFF7B5800),
        inverseSurface = Color(0xFF32302B),
        inverseOnSurface = Color(0xFFF6F0E6),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF7E7667),
        outlineVariant = Color(0xFFCFC5B4),
        surfaceContainerLowest = Color(0xFFFBF5EB),
        surfaceContainerLow = Color(0xFFF8F1E6),
        surfaceContainer = Color(0xFFF4EDE1), // Navigation bar background
        surfaceContainerHigh = Color(0xFFFDF7EE),
        surfaceContainerHighest = Color(0xFFFDF7EE),
    )
}
