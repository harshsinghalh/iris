package app.iris.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily

enum class Press { Paper, Dark, Oled }

@Immutable
data class Paper(val canvas: Color, val card: Color, val well: Color, val shadow: Color)

@Immutable
data class Ink(val primary: Color, val secondary: Color, val muted: Color)

@Immutable
data class Riso(val pink: Color, val wash: Color, val cobalt: Color, val strike: Color, val mint: Color)

@Immutable
data class Palette(val paper: Paper, val ink: Ink, val plate: Riso)

private val light = Palette(
    Paper(Color(0xFFF6F1E7), Color(0xFFFFFDF8), Color(0xFFEDE6D8), Color(0xFF1B1917)),
    Ink(Color(0xFF1B1917), Color(0xFF57524C), Color(0xFF8C847A)),
    Riso(Color(0xFFFF4D8D), Color(0x29FF4D8D), Color(0xFF2B59C3), Color(0xFFA63A3A), Color(0xFF1D8A56)),
)
private val dark = Palette(
    Paper(Color(0xFF161412), Color(0xFF1F1C1A), Color(0xFF292522), Color(0xFF0A0908)),
    Ink(Color(0xFFF5EFE6), Color(0xFFB8AFA3), Color(0xFF7A7269)),
    Riso(Color(0xFFFF5C98), Color(0x33FF5C98), Color(0xFF6B96FF), Color(0xFFFF7A7A), Color(0xFF4ADE80)),
)
private val oled = Palette(
    Paper(Color.Black,Color(0xFF0D0C0B), Color(0xFF161413), Color(0x29FFFFFF)),
    Ink(Color(0xFFFAF6F0), Color(0xFFB5ACA0), Color(0xFF756D64)),
    dark.plate,
)

val LocalPress = staticCompositionLocalOf { light }

object Lettering {
    val mono = FontFamily(Font(R.font.martianmono))
    val brush = FontFamily(Font(R.font.caveatbrush))
    val poster = FontFamily(Font(R.font.londrinasolid))
    val bold = FontFamily(Font(R.font.knewave))
    val doodle = FontFamily(Font(R.font.rubikdoodleshadow))
    val note = FontFamily(Font(R.font.mansalva))
}

fun colors(press: Press): Palette = when (press) {
    Press.Paper -> light
    Press.Dark -> dark
    Press.Oled -> oled
}

@Composable
fun IrisTheme(press: Press? = null, content: @Composable () -> Unit) {
    val selected = press ?: if (isSystemInDarkTheme()) Press.Dark else Press.Paper
    val c = colors(selected)
    val scheme = if (selected == Press.Paper) lightColorScheme() else darkColorScheme()
    CompositionLocalProvider(LocalPress provides c) {
        MaterialTheme(
            colorScheme = scheme.copy(
                background = c.paper.canvas, surface = c.paper.card, surfaceVariant = c.paper.well,
                primary = c.plate.cobalt, secondary = c.plate.pink, onSecondary = light.ink.primary,
                onBackground = c.ink.primary, onSurface = c.ink.primary, onSurfaceVariant = c.ink.secondary,
                outline = c.ink.secondary, error = c.plate.strike,
            ), content = content,
        )
    }
}
