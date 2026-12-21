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
data class Riso(
    val pink: Color,
    val wash: Color,
    val cobalt: Color,
    val strike: Color,
    val mint: Color
)

@Immutable
data class Palette(val paper: Paper, val ink: Ink, val plate: Riso)

private const val PAPER_CANVAS = 0xFFF6F1E7
private const val PAPER_CARD = 0xFFFFFDF8
private const val PAPER_WELL = 0xFFEDE6D8
private const val PAPER_SHADOW = 0xFF1B1917
private const val PAPER_PRIMARY = 0xFF1B1917
private const val PAPER_SECONDARY = 0xFF57524C
private const val PAPER_MUTED = 0xFF8C847A
private const val PAPER_PINK = 0xFFFF4D8D
private const val PAPER_WASH = 0x29FF4D8D
private const val PAPER_COBALT = 0xFF2B59C3
private const val PAPER_STRIKE = 0xFFA63A3A
private const val PAPER_MINT = 0xFF1D8A56
private const val DARK_CANVAS = 0xFF161412
private const val DARK_CARD = 0xFF1F1C1A
private const val DARK_WELL = 0xFF292522
private const val DARK_SHADOW = 0xFF0A0908
private const val DARK_PRIMARY = 0xFFF5EFE6
private const val DARK_SECONDARY = 0xFFB8AFA3
private const val DARK_MUTED = 0xFF7A7269
private const val DARK_PINK = 0xFFFF5C98
private const val DARK_WASH = 0x33FF5C98
private const val DARK_COBALT = 0xFF6B96FF
private const val DARK_STRIKE = 0xFFFF7A7A
private const val DARK_MINT = 0xFF4ADE80
private const val OLED_CARD = 0xFF0D0C0B
private const val OLED_WELL = 0xFF161413
private const val OLED_SHADOW = 0x29FFFFFF
private const val OLED_PRIMARY = 0xFFFAF6F0
private const val OLED_SECONDARY = 0xFFB5ACA0
private const val OLED_MUTED = 0xFF756D64

private val light = Palette(
    Paper(Color(PAPER_CANVAS), Color(PAPER_CARD), Color(PAPER_WELL), Color(PAPER_SHADOW)),
    Ink(Color(PAPER_PRIMARY), Color(PAPER_SECONDARY), Color(PAPER_MUTED)),
    Riso(
        Color(PAPER_PINK),
        Color(PAPER_WASH),
        Color(PAPER_COBALT),
        Color(PAPER_STRIKE),
        Color(PAPER_MINT)
    )
)
private val dark = Palette(
    Paper(Color(DARK_CANVAS), Color(DARK_CARD), Color(DARK_WELL), Color(DARK_SHADOW)),
    Ink(Color(DARK_PRIMARY), Color(DARK_SECONDARY), Color(DARK_MUTED)),
    Riso(
        Color(DARK_PINK),
        Color(DARK_WASH),
        Color(DARK_COBALT),
        Color(DARK_STRIKE),
        Color(DARK_MINT)
    )
)
private val oled = Palette(
    Paper(Color.Black, Color(OLED_CARD), Color(OLED_WELL), Color(OLED_SHADOW)),
    Ink(Color(OLED_PRIMARY), Color(OLED_SECONDARY), Color(OLED_MUTED)),
    dark.plate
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
                background = c.paper.canvas,
                surface = c.paper.card,
                surfaceVariant = c.paper.well,
                primary = c.plate.cobalt,
                secondary = c.plate.pink,
                onSecondary = light.ink.primary,
                onBackground = c.ink.primary,
                onSurface = c.ink.primary,
                onSurfaceVariant = c.ink.secondary,
                outline = c.ink.secondary,
                error = c.plate.strike
            ),
            content = content
        )
    }
}
