package app.iris

import android.app.Application
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.iris.enginebridge.Event
import app.iris.enginebridge.IrisEngine
import app.iris.enginebridge.installedModels
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val IDLE_MINUTES = 5
private const val IDLE_LIMIT = 330000L
private const val EVICTION_LIMIT = 10000L
private const val ROUNDS = 1000
private const val MAX_DRIFT_KIB = 10 * 1024L
private const val SETTLE_MS = 1000L
private const val CRITICAL_MEMORY = 80
private const val ORIGINAL = "She go to school every day with @Iris."
private const val EXPECTED = "She goes to school every day with @Iris."
private const val IDLE_MINIMUM = 299000L

private fun rss(): Long = File("/proc/self/status").useLines { lines ->
    lines.first { it.startsWith("VmRSS:") }.split(Regex("\\s+"))[1].toLong()
}

private fun handles(): Int = checkNotNull(File("/proc/self/fd").list()).size

private suspend fun IrisEngine.correction(source: String): String {
    val input = JSONObject().put("text", source).put("mode", "fix")
    var streamed = false
    var verdict: String? = null
    this.check(input.toString()).collect {
        when (it) {
            is Event.Stream -> if (it.text.isNotBlank()) streamed = true
            is Event.Finished -> {
                val response = JSONObject(it.json)
                assertEquals(source, response.getString("original"))
                verdict = response.getJSONObject("verdict").getString("text")
            }
        }
    }
    assertTrue("No streamed model output", streamed)
    return checkNotNull(verdict)
}

@RunWith(AndroidJUnit4::class)
class LiveModelTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext.applicationContext as Application
    private val engine = context.dependencies().engine()
    private val model by lazy {
        checkNotNull(installedModels(context).firstOrNull { it.id == "tiny" }) {
            "Install the pinned Tiny GGUF using stress-tests/device.sh before running this suite."
        }
    }

    @Before fun load() = runBlocking {
        engine.idleMinutes = IDLE_MINUTES
        engine.load(model, false)
        assertEquals("tiny", engine.state.value)
    }

    @After fun unload() = runBlocking { engine.evict() }

    @Test fun liveStreamIdleTrimAndReload() = runBlocking {
        assertEquals(EXPECTED, engine.correction(ORIGINAL))
        val loaded = rss()
        val start = SystemClock.elapsedRealtime()
        withTimeout(IDLE_LIMIT) { engine.state.first { it.isEmpty() } }
        val idle = SystemClock.elapsedRealtime() - start
        val empty = rss()
        assertTrue("No RSS drop after idle", empty < loaded)
        assertTrue("Engine evicted before its idle deadline", idle >= IDLE_MINIMUM)
        evidence("eviction", "idleMs" to idle, "loadedKiB" to loaded, "unloadedKiB" to empty)
        engine.load(model, false)
        assertEquals(EXPECTED, engine.correction(ORIGINAL))
        instrumentation.runOnMainSync { context.onTrimMemory(CRITICAL_MEMORY) }
        withTimeout(EVICTION_LIMIT) { engine.state.first { it.isEmpty() } }
        engine.load(model, false)
        assertEquals(EXPECTED, engine.correction(ORIGINAL))
    }

    @Test fun continuousRewrites() = runBlocking {
        val inputs = listOf(
            ORIGINAL to "@Iris",
            "Kal main @Asha se mila aur baat ki." to "@Asha",
            "Please run `git status` after the update." to "`git status`",
            "We meets at https://example.org/team today." to "https://example.org/team"
        )
        inputs.forEach { (input, token) -> assertTrue(token in engine.correction(input)) }
        settle()
        val initial = rss()
        val open = handles()
        repeat(ROUNDS) { index ->
            val (input, token) = inputs[index % inputs.size]
            val result = engine.correction(input)
            assertTrue("Lost token at rewrite $index", token in result)
            assertEquals(
                "Duplicated token at rewrite $index",
                result.indexOf(token),
                result.lastIndexOf(token)
            )
            if (input == ORIGINAL) assertEquals(EXPECTED, result)
        }
        settle()
        val drift = rss() - initial
        val growth = handles() - open
        evidence("rewrites", "cycles" to ROUNDS, "driftKiB" to drift, "descriptorGrowth" to growth)
        assertTrue("Memory drift of $drift KiB", drift < MAX_DRIFT_KIB)
        assertTrue("File descriptor growth of $growth", growth <= 0)
    }

    private suspend fun settle() {
        delay(SETTLE_MS)
    }
}
