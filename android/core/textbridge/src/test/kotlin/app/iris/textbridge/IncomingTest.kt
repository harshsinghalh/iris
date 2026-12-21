package app.iris.textbridge

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class IncomingTest {
    private val process = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
        .putExtra(Intent.EXTRA_PROCESS_TEXT, "Hello @Mina 👋")

    @Test fun editableRequiresPositiveSignal() {
        val expected = Request("Hello @Mina 👋", false)
        assertEquals(expected, incoming(process, false))
        process.putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        assertEquals(expected, incoming(process, false))
        process.putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
        assertEquals(expected.copy(editable = true), incoming(process, false))
    }

    @Test fun shareNeverReturnsAnEdit() {
        val shared = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "Meet here")
            .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
        assertEquals(Request("Meet here", false), incoming(shared, true))
        assertNull(incoming(shared, false))
        assertNull(incoming(process, true))
    }

    @Test fun rejectOtherTypesBlankAndOversizedSelection() {
        assertNull(incoming(Intent(process).setType("image/png"), false))
        for (invalid in listOf("   ", "x".repeat(24001))) {
            assertNull(incoming(process.putExtra(Intent.EXTRA_PROCESS_TEXT, invalid), false))
        }
    }
}
