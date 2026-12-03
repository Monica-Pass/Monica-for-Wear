package ru.monica.wear.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.MotionScheme
import androidx.wear.compose.material3.Shapes

/**
 * Monica Wear OS Material 3 Expressive theme tuned for round OLED displays:
 * true-black bezel background, luminous tonal containers, official M3E Shapes,
 * and official Wear Compose M3E expressive MotionScheme.
 */
internal val MonicaWearColorScheme = ColorScheme(
    primary = Color(0xFFD4C2FF),
    primaryDim = Color(0xFFB69DF8),
    primaryContainer = Color(0xFF3E2D6E),
    onPrimary = Color(0xFF281259),
    onPrimaryContainer = Color(0xFFF0E8FF),
    secondary = Color(0xFFCDC2DF),
    secondaryDim = Color(0xFFB1A5C6),
    secondaryContainer = Color(0xFF352E47),
    onSecondary = Color(0xFF282038),
    onSecondaryContainer = Color(0xFFEBE2FC),
    tertiary = Color(0xFF8BE4C5),
    tertiaryDim = Color(0xFF6BC7A8),
    tertiaryContainer = Color(0xFF194B3E),
    onTertiary = Color(0xFF07382B),
    onTertiaryContainer = Color(0xFFBDF7E2),
    surfaceContainerLow = Color(0xFF14121A),
    surfaceContainer = Color(0xFF1E1B26),
    surfaceContainerHigh = Color(0xFF2A2635),
    onSurface = Color(0xFFF4EFFA),
    onSurfaceVariant = Color(0xFFC8C1D4),
    outline = Color(0xFF7D768B),
    outlineVariant = Color(0xFF423C50),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF4EFFA),
    error = Color(0xFFFFB4AB),
    errorDim = Color(0xFFE58A80),
    errorContainer = Color(0xFF7A2220),
    onError = Color(0xFF5C0B0A),
    onErrorContainer = Color(0xFFFFDAD6),
)

/**
 * Matching standard Material 3 color scheme for M3 text fields inside Wear input screens,
 * keeping colors 100% unified with MonicaWearColorScheme.
 */
internal val MonicaMaterial3ColorScheme = darkColorScheme(
    primary = Color(0xFFD4C2FF),
    onPrimary = Color(0xFF281259),
    primaryContainer = Color(0xFF3E2D6E),
    onPrimaryContainer = Color(0xFFF0E8FF),
    secondary = Color(0xFFCDC2DF),
    onSecondary = Color(0xFF282038),
    secondaryContainer = Color(0xFF352E47),
    onSecondaryContainer = Color(0xFFEBE2FC),
    tertiary = Color(0xFF8BE4C5),
    onTertiary = Color(0xFF07382B),
    tertiaryContainer = Color(0xFF194B3E),
    onTertiaryContainer = Color(0xFFBDF7E2),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF4EFFA),
    surface = Color(0xFF14121A),
    onSurface = Color(0xFFF4EFFA),
    surfaceVariant = Color(0xFF2A2635),
    onSurfaceVariant = Color(0xFFC8C1D4),
    surfaceContainerLowest = Color(0xFF0D0B12),
    surfaceContainerLow = Color(0xFF14121A),
    surfaceContainer = Color(0xFF1E1B26),
    surfaceContainerHigh = Color(0xFF2A2635),
    surfaceContainerHighest = Color(0xFF353042),
    outline = Color(0xFF7D768B),
    outlineVariant = Color(0xFF423C50),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF5C0B0A),
    errorContainer = Color(0xFF7A2220),
    onErrorContainer = Color(0xFFFFDAD6),
)

internal val MonicaWearShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

@Composable
fun MonicaWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MonicaWearColorScheme,
        shapes = MonicaWearShapes,
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}
