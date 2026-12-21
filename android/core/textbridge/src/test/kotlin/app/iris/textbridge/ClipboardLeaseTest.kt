package app.iris.textbridge

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ClipboardLeaseTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(ClipboardManager::class.java)
    private val lease = ClipboardLease(manager)

    private fun actual() = manager.primaryClip?.getItemAt(0)?.text?.toString()

    @Test fun restoreOnFailure() = runBlocking {
        manager.setPrimaryClip(ClipData.newPlainText("existing", "prior value"))
        val pasted = lease.paste("new value") {
            assertEquals("new value", actual())
            val metadata = manager.primaryClipDescription?.extras
            assertTrue(metadata?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true)
            false
        }
        assertFalse(pasted)
        assertEquals("prior value", actual())
    }

    @Test fun externalChangesWin() = runBlocking {
        manager.setPrimaryClip(ClipData.newPlainText("existing", "prior value"))
        assertTrue(
            lease.paste("rewrite") {
                manager.setPrimaryClip(ClipData.newPlainText("user", "copied meanwhile"))
                true
            }
        )
        assertEquals("copied meanwhile", actual())
    }

    @Test fun cancellationRestoresOriginalClip() = runBlocking {
        manager.setPrimaryClip(ClipData.newPlainText("user", "owned before paste"))
        val started = CompletableDeferred<Unit>()
        val job = launch {
            lease.paste("temporary") {
                started.complete(Unit)
                awaitCancellation()
            }
        }
        started.await()
        job.cancelAndJoin()
        assertEquals("owned before paste", actual())
    }

    @Test fun unreadableClipboardRefusesPaste() = runBlocking {
        manager.clearPrimaryClip()
        assertFalse(lease.paste("rewrite") { true })
    }
}
