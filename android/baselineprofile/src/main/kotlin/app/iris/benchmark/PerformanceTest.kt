package app.iris.benchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val ITERATIONS = 10

@RunWith(AndroidJUnit4::class)
class PerformanceTest {
    @get:Rule val bench = MacrobenchmarkRule()
    private val compiled = CompilationMode.Partial(BaselineProfileMode.Require)

    @Test fun coldStart() = bench.measureRepeated(
        packageName = APP,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = compiled,
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
        setupBlock = { pressHome() }
    ) { home() }

    @Test fun streamingRewrite() = bench.measureRepeated(
        packageName = APP,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = compiled,
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
        setupBlock = {
            home()
            prepareDraft()
        }
    ) { rewrite() }

    @Test fun wordsFling() = flings("Words")

    @Test fun appsFling() = flings("Apps")

    private fun flings(page: String) = bench.measureRepeated(
        packageName = APP,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = compiled,
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
        setupBlock = {
            home()
            openList(page)
        }
    ) { flingList() }
}
