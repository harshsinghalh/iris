package app.iris.textbridge

import app.cash.turbine.test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val FOCUS_CHANGES = 10000
private const val OVERFLOW = 1000
private const val BINDER_LANES = 2

class FocusStressTest {
    @Test fun staleEditorsNeverBecomeWritableAgain() = runBlocking {
        val key = Identity("org.editor", 1, 1, "editor", 1L)
        val source = Selection(key, "check this", 0, 5, true)
        flow {
            repeat(FOCUS_CHANGES) { index ->
                val next = if (index % 2 == 0) "org.other" else key.owner
                val current = key.copy(owner = next, generation = key.generation + index + 1)
                emit(source.matches(source.copy(identity = current)))
            }
        }.test {
            repeat(FOCUS_CHANGES) { assertFalse(awaitItem()) }
            awaitComplete()
        }
    }

    @Test fun saturatedBinderHasNoWriteQueue() = runBlocking {
        val waiting = CountDownLatch(BINDER_LANES)
        val blocked = CountDownLatch(1)
        val writes = AtomicInteger()
        Deadline().use { deadline ->
            val requests = List(BINDER_LANES) {
                async(start = CoroutineStart.UNDISPATCHED) {
                    deadline.read {
                        waiting.countDown()
                        blocked.await(2, TimeUnit.SECONDS)
                        "late value"
                    }
                }
            }
            try {
                assertTrue(waiting.await(1, TimeUnit.SECONDS))
                val worst = (1..OVERFLOW).maxOf {
                    measureTimeMillis {
                        assertNull(deadline.read { writes.incrementAndGet() })
                    }
                }
                requests.forEach { assertNull(it.await()) }
                assertTrue(worst <= READ_BUDGET_MS, "Saturated call took $worst ms")
                assertEquals(0, writes.get())
                println("$OVERFLOW saturated reads, worst $worst ms, no write issued")
            } finally {
                blocked.countDown()
            }
        }
    }
}
