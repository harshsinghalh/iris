package app.iris.overlay

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.iris.designsystem.petalView
import java.io.Closeable
import kotlin.math.roundToInt

internal data class Position(val x: Int, val y: Int) {
    fun clamp(right: Int, bottom: Int, snap: Boolean): Position {
        val side = if (x >= right / 2) right else 0
        val next = if (snap) side else x
        return Position(
            next.coerceIn(0, right.coerceAtLeast(0)),
            y.coerceIn(0, bottom.coerceAtLeast(0))
        )
    }
}

class WindowHost(private val service: AccessibilityService) :
    SavedStateRegistryOwner,
    Closeable {
    private val manager = service.getSystemService(WindowManager::class.java)
    private val controller = SavedStateRegistryController.create(this)
    override val savedStateRegistry get() = controller.savedStateRegistry
    override val lifecycle = LifecycleRegistry(this)
    private var window: View? = null
    private var position: Position? = null
    var panelVisible = false
        private set

    init {
        controller.performAttach()
        controller.performRestore(null)
        lifecycle.currentState = Lifecycle.State.RESUMED
    }

    private fun params(width: Int) = LayoutParams(
        width,
        LayoutParams.WRAP_CONTENT,
        LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or
            LayoutParams.FLAG_SECURE,
        PixelFormat.TRANSLUCENT
    ).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or
                WindowInsets.Type.ime()
        }
    }

    private fun attach(view: View, layout: LayoutParams) {
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        try {
            manager.addView(view, layout)
            window = view
        } catch (_: WindowManager.BadTokenException) {
            panelVisible = false
        }
    }

    fun present(view: View) {
        if (panelVisible) return
        hide()
        panelVisible = true
        attach(
            view,
            params(LayoutParams.MATCH_PARENT).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            }
        )
    }

    fun offer(tap: () -> Unit, quick: () -> Unit) {
        hide()
        val config = params(LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = 0f
        }
        val view = service.petalView(tap, quick, { x, y -> move(x, y, false) }, { snap() })
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (config.alpha == 0f) snap()
        }
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            view.post { if (view == window) snap() }
            insets
        }
        attach(view, config)
    }

    private fun snap() = move(0f, 0f, true)

    private fun move(dx: Float, dy: Float, snap: Boolean) {
        val view = window ?: return
        if (panelVisible || view.width == 0) return
        val metrics = service.resources.displayMetrics
        val bars = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        val insets = ViewCompat.getRootWindowInsets(view)?.getInsets(
            bars or WindowInsetsCompat.Type.ime()
        )
        val right = metrics.widthPixels - view.width - (insets?.left ?: 0) - (insets?.right ?: 0)
        val bottom = metrics.heightPixels - view.height - (insets?.bottom ?: 0) - (insets?.top ?: 0)
        val start = position ?: Position(right, bottom / 2)
        val rtl = view.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val horizontal = if (rtl) -dx else dx
        val next = Position(start.x + horizontal.roundToInt(), start.y + dy.roundToInt())
            .clamp(right, bottom, snap)
        val layout = view.layoutParams as LayoutParams
        if (position != next || layout.alpha == 0f) {
            position = next
            layout.x = next.x
            layout.y = next.y
            layout.alpha = 1f
            manager.updateViewLayout(view, layout)
        }
    }

    fun hide() {
        val old = window
        window = null
        panelVisible = false
        if (old != null) manager.removeViewImmediate(old)
    }

    override fun close() {
        hide()
        lifecycle.currentState = Lifecycle.State.DESTROYED
    }
}
