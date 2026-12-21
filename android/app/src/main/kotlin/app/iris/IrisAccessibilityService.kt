package app.iris

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import app.iris.enginebridge.Writer
import app.iris.overlay.BridgeController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class IrisAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: BridgeController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        controller?.destroy()
        val deps = dependencies()
        val writer = Writer(applicationContext, deps.engine(), deps.store())
        controller = BridgeController(this, scope, deps.store(), writer)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val owner = event.packageName?.toString().orEmpty()
        val window = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (window && owner == packageName && event.className != MainActivity::class.java.name) {
            return
        }
        if (window || event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED) {
            if (event.isPassword) onInterrupt() else controller?.focus(owner)
        }
    }

    override fun onInterrupt() {
        controller?.interrupt()
    }

    override fun onDestroy() {
        controller?.destroy()
        controller = null
        scope.cancel()
        super.onDestroy()
    }
}
