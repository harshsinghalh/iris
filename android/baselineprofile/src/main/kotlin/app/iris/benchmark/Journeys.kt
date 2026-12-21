package app.iris.benchmark

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until

internal const val APP = "app.iris.android.benchmark"
private const val SCREEN_TIMEOUT = 10000L
private const val MODEL_TIMEOUT = 120000L
private const val FLINGS = 8
private const val EDGE_DIVISOR = 8

private fun UiDevice.text(value: String, timeout: Long = SCREEN_TIMEOUT): UiObject2 =
    checkNotNull(wait(Until.findObject(By.text(value)), timeout)) { "Missing control $value" }

internal fun MacrobenchmarkScope.home() {
    startActivityAndWait()
    device.text("Fix")
}

internal fun MacrobenchmarkScope.openList(name: String) {
    device.text(name).click()
    val first = if (name == "Words") {
        By.textContains("Benchmark-term-")
    } else {
        By.text("Find app or package")
    }
    checkNotNull(device.wait(Until.findObject(first), SCREEN_TIMEOUT))
    device.waitForIdle()
}

internal fun MacrobenchmarkScope.flingList() {
    val controls = device.findObjects(By.scrollable(true))
    val list = checkNotNull(controls.minByOrNull { it.visibleBounds.height() })
    list.setGestureMargin(device.displayWidth / EDGE_DIVISOR)
    repeat(FLINGS) { list.fling(Direction.DOWN) }
    repeat(FLINGS) { list.fling(Direction.UP) }
}

internal fun MacrobenchmarkScope.prepareDraft() {
    val input = checkNotNull(
        device.wait(
            Until.findObject(By.clazz("android.widget.EditText")),
            SCREEN_TIMEOUT
        )
    )
    input.text = "She go to school every day with @Iris."
    device.waitForIdle()
}

internal fun MacrobenchmarkScope.rewrite() {
    device.text("Fix").click()
    device.text("Replace", MODEL_TIMEOUT)
    device.waitForIdle()
}
