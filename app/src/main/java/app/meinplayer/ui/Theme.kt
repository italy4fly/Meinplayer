package app.meinplayer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Colors = darkColorScheme(
    primary = Color(0xFFF5B84B),
    onPrimary = Color(0xFF2A1C00),
    primaryContainer = Color(0xFF4A3510),
    onPrimaryContainer = Color(0xFFFFE0A8),
    secondary = Color(0xFF9DB2D6),
    onSecondary = Color(0xFF0F1B30),
    secondaryContainer = Color(0xFF26344D),
    onSecondaryContainer = Color(0xFFDCE6FA),
    tertiary = Color(0xFFFF6B5E),
    background = Color(0xFF0B0F17),
    onBackground = Color(0xFFEDF1F8),
    surface = Color(0xFF0B0F17),
    onSurface = Color(0xFFEDF1F8),
    surfaceVariant = Color(0xFF1A2231),
    onSurfaceVariant = Color(0xFFA6B1C4),
    surfaceContainerLowest = Color(0xFF070A10),
    surfaceContainerLow = Color(0xFF111723),
    surfaceContainer = Color(0xFF141B28),
    surfaceContainerHigh = Color(0xFF1A2231),
    surfaceContainerHighest = Color(0xFF222C3E),
    outline = Color(0xFF55617A),
    outlineVariant = Color(0xFF29344A),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3B0A06),
)

private val Type = Typography().run {
    copy(
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )
}

/** Immer dunkel: Zum Fernsehen am Abend das Angenehmste, und Poster kommen besser zur Geltung. */
@Composable
fun MeinPlayerTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Colors, typography = Type, content = content)

val LiveRed = Color(0xFFFF6B5E)
