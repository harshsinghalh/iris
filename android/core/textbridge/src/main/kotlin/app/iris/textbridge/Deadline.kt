package app.iris.textbridge

import java.io.Closeable
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

const val READ_BUDGET_MS = 250L
private const val DISPATCH_ALLOWANCE_MS = 45L
internal const val IPC_BUDGET_MS = READ_BUDGET_MS - DISPATCH_ALLOWANCE_MS
private const val MAX_READERS = 2

/** A blocked Binder call may ignore interrupts. Only the first completion reaches the caller. */
class Deadline : Closeable {
    private val pool = ThreadPoolExecutor(
        0,
        MAX_READERS,
        READ_BUDGET_MS,
        TimeUnit.MILLISECONDS,
        SynchronousQueue()
    )
    private val timer = ScheduledThreadPoolExecutor(1).apply {
        removeOnCancelPolicy = true
        prestartCoreThread()
    }

    suspend fun <T> read(operation: (active: () -> Boolean) -> T?): T? {
        val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(IPC_BUDGET_MS)
        return suspendCancellableCoroutine { waiter ->
            val done = AtomicBoolean()
            fun finish(result: T?) {
                if (done.compareAndSet(false, true)) waiter.resume(result)
            }
            fun active() = waiter.isActive && !done.get() && System.nanoTime() < end
            val alarm = try {
                timer.schedule({ finish(null) }, end - System.nanoTime(), TimeUnit.NANOSECONDS)
            } catch (_: RejectedExecutionException) {
                finish(null)
                return@suspendCancellableCoroutine
            }
            try {
                val request = pool.submit {
                    val result = if (active()) safely { operation(::active) } else null
                    finish(if (System.nanoTime() < end) result else null)
                    alarm.cancel(false)
                }
                waiter.invokeOnCancellation {
                    done.set(true)
                    request.cancel(true)
                    alarm.cancel(false)
                }
            } catch (_: RejectedExecutionException) {
                alarm.cancel(false)
                finish(null)
            }
        }
    }

    private fun <T> safely(operation: () -> T?): T? = try {
        operation()
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalStateException) {
        null
    }

    override fun close() {
        pool.shutdownNow()
        timer.shutdown()
    }
}
