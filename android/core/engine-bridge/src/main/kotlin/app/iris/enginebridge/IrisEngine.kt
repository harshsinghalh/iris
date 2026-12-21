package app.iris.enginebridge

import android.content.Context
import app.iris.nativecore.Listener
import app.iris.nativecore.LocalEndpoint
import app.iris.nativecore.Runtime
import app.iris.nativecore.applyHunks
import app.iris.nativecore.quick
import app.iris.nativecore.tones
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val MINUTES = 60_000L
private const val COALESCE_NS = 33_000_000L
private const val CONTEXT_SIZE = 2048u
private const val DEFAULT_TIMEOUT = 30
private const val MIN_TIMEOUT = 5
private const val MAX_TIMEOUT = 240

sealed interface Event {
    data class Stream(val text: String) : Event
    data class Finished(val json: String) : Event
}
data class Server(val url: String, val model: String)

internal fun timeout(ms: Int): Long = ms.coerceIn(MIN_TIMEOUT, MAX_TIMEOUT) * MINUTES

internal class StreamBuffer(private val publish: (String) -> Unit) : Listener {
    private val text = StringBuilder()
    private var last = 0L

    override fun token(delta: String) {
        text.append(delta)
        val now = System.nanoTime()
        if (last == 0L || now - last >= COALESCE_NS) {
            publish(text.toString())
            last = now
        }
    }

    override fun reset() {
        text.clear()
        last = 0
        publish("")
    }
}

class IrisEngine(private val context: Context) {
    private val runtime by lazy { Runtime() }
    private val gate = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val status = MutableStateFlow("")
    val state = status.asStateFlow()
    private var sleep: Job? = null
    var idleMinutes: Int = DEFAULT_TIMEOUT
        set(value) {
            field = value.coerceIn(MIN_TIMEOUT, MAX_TIMEOUT)
            scheduleSleep()
        }

    private fun scheduleSleep() {
        sleep?.cancel()
        sleep = scope.launch {
            delay(timeout(idleMinutes))
            gate.withLock {
                if (runtime.idle(idleMinutes.toUInt())) status.value = ""
            }
        }
    }

    suspend fun load(model: Model, vulkan: Boolean): Boolean = withContext(Dispatchers.IO) {
        gate.withLock {
            val file = File(modelDirectory(context), model.filename)
            require(file.canonicalFile.parentFile == modelDirectory(context).canonicalFile)
            status.value = "loading"
            try {
                runtime.load(file.absolutePath, model.id, CONTEXT_SIZE, vulkan)
            } finally {
                status.value = runtime.state()
                scheduleSleep()
            }
        }
    }

    fun check(input: String, server: Server? = null): Flow<Event> = channelFlow {
        val endpoint = server?.let { LocalEndpoint(true, it.url, it.model) }
        val observer = StreamBuffer { trySend(Event.Stream(it)) }
        gate.withLock {
            sleep?.cancel()
            try {
                val answer = runtime.check(input, endpoint, observer)
                send(Event.Finished(answer))
            } finally {
                scheduleSleep()
            }
        }
    }.flowOn(Dispatchers.Default)

    fun cancel() {
        scope.launch { runtime.cancel() }
    }

    fun release() {
        scope.launch { evict() }
    }

    suspend fun evict() = withContext(Dispatchers.IO) {
        runtime.cancel()
        gate.withLock {
            runtime.unload()
            status.value = ""
            sleep?.cancel()
        }
        Unit
    }

    val workers = CpuPolicy { runtime.thermal(it) }

    fun thermal(severe: Boolean) {
        scope.launch { workers.thermal(severe) }
    }

    suspend fun prewarm(mode: String, rules: List<String>) = withContext(Dispatchers.Default) {
        gate.withLock {
            runtime.prewarm(mode, rules)
            scheduleSleep()
        }
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        gate.withLock {
            runtime.delete(modelDirectory(context).absolutePath, id)
            status.value = runtime.state()
        }
    }

    suspend fun selfTest() = withContext(Dispatchers.Default) {
        gate.withLock {
            val result = runtime.selftest(StreamBuffer {})
            scheduleSleep()
            result
        }
    }
}

fun resolveEdits(json: String, rejected: Collection<Int>) = JSONObject(
    applyHunks(
        json,
        rejected.map {
            it.toUInt()
        }
    )
)

fun quickDecision(json: String, mode: String): String = quick(json, mode)

fun toneCatalog(): String = tones()
