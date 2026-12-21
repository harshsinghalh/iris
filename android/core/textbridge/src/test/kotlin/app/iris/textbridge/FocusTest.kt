package app.iris.textbridge

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusTest {
    @Test fun slowBinderDoesNotBlockCaller() = runBlocking {
        val latch = CountDownLatch(1)
        Deadline().use { deadline ->
            val elapsed = measureTimeMillis {
                assertNull(
                    deadline.read {
                        latch.await(2, TimeUnit.SECONDS)
                        "late"
                    }
                )
            }
            latch.countDown()
            println("Blocked focus call returned in $elapsed ms")
            assertTrue("Timed out after $elapsed ms", elapsed <= READ_BUDGET_MS)
        }
    }

    @Test fun anyChangedWatermarkAborts() {
        val id = Identity("org.editor", 5, 2, "compose", 1)
        val original = Selection(id, "Did you talks to Ana?", 8, 13, true)
        val after = original.apply("talk")
        assertEquals("Did you talk to Ana?", after.text)
        assertEquals(12, after.start)
        assertFalse(original.matches(null))
        assertFalse(original.matches(original.copy(start = 0)))
        assertFalse(original.matches(original.copy(editable = false)))
        assertFalse(original.matches(original.copy(text = "another draft")))
        listOf(
            id.copy(window = 3),
            id.copy(owner = "org.other"),
            id.copy(generation = 2),
            id.copy(source = 10),
            id.copy(viewId = "different")
        ).forEach {
            assertFalse(original.matches(original.copy(identity = it)))
        }
        assertTrue(original.matches(original.copy()))
        assertFalse(after.matches(original))
    }
}
