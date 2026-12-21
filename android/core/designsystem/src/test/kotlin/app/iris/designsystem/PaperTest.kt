package app.iris.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaperTest {
    @Test fun primaryContrast() {
        for (mode in Press.entries) {
            val palette = colors(mode)
            val ink = palette.ink.primary.luminance()
            val canvas = palette.paper.canvas.luminance()
            assertTrue((maxOf(ink, canvas) + 0.05f) / (minOf(ink, canvas) + 0.05f) >= 7f)
        }
    }

    @Test fun oledCanvas() {
        assertEquals(Color.Black, colors(Press.Oled).paper.canvas)
    }
}
