package app.iris

import android.app.Application
import android.content.Context
import android.os.StrictMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.lifecycle.ViewModelProvider
import androidx.metrics.performance.JankStats
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.accessibility.AccessibilityChecks
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.turbine.test
import app.iris.settings.Page
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import leakcanary.AppWatcher
import leakcanary.DetectLeaksAfterTestSuccess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

private const val FROZEN_NANOS = 700000000L
private const val APPEAR_MS = 15000L

private class OnboardingState : ExternalResource() {
    private val store by lazy {
        ApplicationProvider.getApplicationContext<Context>().dependencies().store()
    }
    private var previous: String? = null

    override fun before() = runBlocking {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val app = ApplicationProvider.getApplicationContext<Application>()
            if (!AppWatcher.isInstalled) AppWatcher.manualInstall(app)
            check(AppWatcher.isInstalled)
        }
        previous = store.list("prefs")["step"]
        store.put("prefs", "step", "Enable")
    }

    override fun after() = runBlocking {
        store.put("prefs", "step", previous)
    }
}

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class DeviceTraversalTest {
    private val ui = createAndroidComposeRule<MainActivity>()

    @get:Rule val rules: RuleChain = RuleChain.outerRule(OnboardingState())
        .around(DetectLeaksAfterTestSuccess()).around(ui)

    private val violations = ConcurrentLinkedQueue<String>()
    private val frames = AtomicInteger()
    private val frozen = AtomicInteger()
    private val jank = AtomicInteger()
    private lateinit var prior: StrictMode.ThreadPolicy
    private lateinit var tracker: JankStats

    private fun begin() {
        ui.enableAccessibilityChecks(AccessibilityChecks.enable().setRunChecksFromRootView(true))
        ui.runOnUiThread {
            tracker = JankStats.createAndTrack(ui.activity.window) {
                frames.incrementAndGet()
                if (it.isJank) jank.incrementAndGet()
                if (it.frameDurationUiNanos >= FROZEN_NANOS) frozen.incrementAndGet()
            }
            prior = StrictMode.getThreadPolicy()
            val policy = StrictMode.ThreadPolicy.Builder(prior)
                .detectDiskReads().detectDiskWrites().detectNetwork()
                .penaltyListener({ it.run() }) { violations.add(it.javaClass.simpleName) }
                .build()
            StrictMode.setThreadPolicy(policy)
        }
    }

    private fun activate(label: String) {
        ui.waitUntilAtLeastOneExists(hasText(label), APPEAR_MS)
        ui.onNodeWithText(label).performScrollTo().performClick()
        ui.waitForIdle()
        ui.onRoot().tryPerformAccessibilityChecks()
    }

    private fun checkNavigation() = runBlocking {
        val model = ui.runOnIdle { ViewModelProvider(ui.activity)[HomeModel::class.java] }
        model.state.map { it.page }.distinctUntilChanged().test {
            assertEquals(Page.Playground, awaitItem())
            val pages = Page.entries.filterNot { it == Page.Playground } + Page.Playground
            pages.forEach { page ->
                activate(page.name)
                assertEquals(page, awaitItem())
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun walkAndCloseEveryScreen() {
        ui.waitUntilAtLeastOneExists(hasText("Choose a model"), APPEAR_MS)
        begin()
        try {
            ui.onRoot().tryPerformAccessibilityChecks()
            activate("Choose a model")
            activate("Try a sentence")
            activate("Finish setup")
            checkNavigation()
        } finally {
            ui.runOnUiThread {
                StrictMode.setThreadPolicy(prior)
                tracker.isTrackingEnabled = false
            }
            AccessibilityChecks.disable()
        }
        evidence(
            "traversal",
            "frames" to frames.get(),
            "jank" to jank.get(),
            "frozen" to frozen.get(),
            "violations" to violations.size
        )
        assertTrue("No frame measurements", frames.get() > 0)
        assertEquals(0, frozen.get())
        assertTrue("Main-thread violations $violations", violations.isEmpty())
    }
}
