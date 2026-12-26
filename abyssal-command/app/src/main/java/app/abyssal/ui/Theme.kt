package app.abyssal.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.abyssal.game.LogLevel

object Deck {
    val Abyss = Color(0xFF061014)
    val Panel = Color(0xFF0B1A20)
    val PanelHigh = Color(0xFF12262E)
    val Line = Color(0xFF1F3B45)
    val Text = Color(0xFFD5E5E8)
    val Muted = Color(0xFF8AA5AC)
    val Amber = Color(0xFFF59E0B)
    val Teal = Color(0xFF2DD4BF)
    val Red = Color(0xFFFF6B5E)

    /** Ziffern in fester Breite, damit Werte beim Ändern nicht springen. */
    fun mono(size: Int, weight: FontWeight = FontWeight.Medium) =
        TextStyle(fontFamily = FontFamily.Monospace, fontSize = size.sp, fontWeight = weight)

    val Label = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp)

    fun level(level: LogLevel) = when (level) {
        LogLevel.INFO -> Muted
        LogLevel.GOOD -> Teal
        LogLevel.WARN -> Amber
        LogLevel.ALARM -> Red
    }

    /** Türkis im Normalbereich, Bernstein bei Vorsicht, Rot bei Gefahr. */
    fun gauge(percent: Int) = if (percent < 25) Red else if (percent < 50) Amber else Teal
}

@Composable
fun AbyssalTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Deck.Teal,
        onPrimary = Deck.Abyss,
        secondary = Deck.Amber,
        onSecondary = Deck.Abyss,
        background = Deck.Abyss,
        onBackground = Deck.Text,
        surface = Deck.Panel,
        onSurface = Deck.Text,
        onSurfaceVariant = Deck.Muted,
        outline = Deck.Line,
        error = Deck.Red,
    ),
    content = content,
)
