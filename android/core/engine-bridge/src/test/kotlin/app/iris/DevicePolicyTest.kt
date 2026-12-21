package app.iris.enginebridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DevicePolicyTest {
    @Test fun evictsCriticalOrHidden() {
        assertFalse(requiresEviction(10))
        assertTrue(requiresEviction(15))
        assertTrue(requiresEviction(20))
        assertTrue(requiresEviction(80))
    }

    @Test fun clampsIdleTime() {
        assertEquals(300000L, timeout(0))
        assertEquals(1800000L, timeout(30))
        assertEquals(14400000L, timeout(Int.MAX_VALUE))
    }

    @Test fun thermalThreshold() {
        assertFalse(throttle(2))
        assertTrue(throttle(3))
    }

    @Test fun resetDiscardsPreviousCandidate() {
        val values = mutableListOf<String>()
        val buffer = StreamBuffer { values.add(it) }
        buffer.token("first")
        buffer.reset()
        buffer.token("second")
        assertEquals(listOf("first", "", "second"), values)
    }
}
