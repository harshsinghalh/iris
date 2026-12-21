package app.iris.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

class PositionTest {
    @Test fun draggingStaysClearOfKeyboard() {
        val original = Position(80, 700)
        assertEquals(Position(80, 390), original.clamp(360, 390, false))
        assertEquals(Position(0, 0), original.clamp(-1, -1, false))
        assertEquals(Position(0, 0), Position(-1, -5).clamp(360, 390, false))
    }

    @Test fun releaseSnapsToNearestEdge() {
        assertEquals(Position(0, 40), Position(150, 40).clamp(360, 390, true))
        assertEquals(Position(360, 40), Position(200, 40).clamp(360, 390, true))
    }
}
