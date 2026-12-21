package app.iris.textbridge

import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class FocusRaceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val owner = "org.editor"
    private val node = AccessibilityNodeInfo().apply {
        packageName = owner
        isVisibleToUser = true
        isFocused = true
        isEnabled = true
        isEditable = true
        text = "Say hello"
        setTextSelection(4, 9)
        shadowOf(this).setRefreshReturnValue(true)
    }

    @Test fun permissionChangeRefusesAllWrites() = runBlocking {
        var exclusions = emptySet<String>()
        FocusedField(context, { exclusions }, { node }).use { field ->
            assertTrue(field.canOffer(owner))
            val first = checkNotNull(field.read())
            exclusions = setOf("org.Editor")
            assertNull(field.replace(first, "hi"))
            assertFalse(field.canOffer(owner))
            exclusions = emptySet()
            node.isPassword = true
            assertNull(field.read())
            assertNull(field.replace(first, "hi"))
            assertTrue(shadowOf(node).performedActions.isEmpty())
        }
    }

    @Test fun refocusWhileBinderIsReturningAborts() = runBlocking {
        val started = CountDownLatch(1)
        val wait = CountDownLatch(1)
        var writing = false
        FocusedField(context, { emptySet() }) {
            if (writing) {
                started.countDown()
                wait.await(1, TimeUnit.SECONDS)
            }
            node
        }.use { field ->
            val source = checkNotNull(field.read())
            assertEquals("hello", source.selected)
            writing = true
            val delayed = async(start = CoroutineStart.UNDISPATCHED) {
                field.replace(source, "hi")
            }
            assertTrue(started.await(1, TimeUnit.SECONDS))
            field.invalidate()
            wait.countDown()
            assertNull(delayed.await())
            assertTrue(shadowOf(node).performedActions.isEmpty())
        }
    }

    @Test fun cancelledReplacementSurvivesAnUninterruptibleEditor() = runBlocking {
        val reading = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val worker = AtomicReference<Thread>()
        var pause = false
        FocusedField(context, {
            if (pause) {
                worker.set(Thread.currentThread())
                reading.countDown()
                try {
                    resume.await(1, TimeUnit.SECONDS)
                } catch (_: InterruptedException) {
                    // Binder can still deliver a snapshot after cancellation.
                    Thread.currentThread().interrupt()
                }
            }
            emptySet()
        }, { node }).use { field ->
            val source = checkNotNull(field.read())
            pause = true
            val delivery = async(start = CoroutineStart.UNDISPATCHED) {
                field.replace(source, "hi")
            }
            assertTrue(reading.await(1, TimeUnit.SECONDS))
            delivery.cancel()
            resume.countDown()
            delivery.join()
            val thread = checkNotNull(worker.get())
            thread.join(TimeUnit.SECONDS.toMillis(1))
            assertFalse(thread.isAlive)
            assertTrue(shadowOf(node).performedActions.isEmpty())
        }
    }

    @Test fun cursorRestoredAndUndoCannotClobberTyping() = runBlocking {
        FocusedField(context, { emptySet() }, { node }).use { field ->
            val source = checkNotNull(field.read())
            val receipt = checkNotNull(field.replace(source, "hi"))
            val actions = shadowOf(node).performedActionsWithArgs
            assertEquals(AccessibilityNodeInfo.ACTION_SET_TEXT, actions[0].first)
            assertEquals(AccessibilityNodeInfo.ACTION_SET_SELECTION, actions[1].first)
            val key = AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT
            assertEquals(6, actions[1].second.getInt(key))
            node.text = "Say hi!"
            node.setTextSelection(7, 7)
            assertFalse(field.undo(receipt))
            assertEquals(2, shadowOf(node).performedActions.size)
            node.text = "Say hi"
            node.setTextSelection(6, 6)
            assertTrue(field.undo(receipt))
            assertEquals(4, shadowOf(node).performedActions.size)
        }
    }
}
