package app.iris.enginebridge

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi

private const val RUNNING_CRITICAL = 15
private const val UI_HIDDEN = 20
private const val SEVERE = 3

internal fun requiresEviction(level: Int) = level == RUNNING_CRITICAL || level >= UI_HIDDEN

internal fun throttle(status: Int) = status >= SEVERE

class DeviceMonitor(private val engine: IrisEngine) : ComponentCallbacks2 {
    fun attach(context: Context) {
        context.registerComponentCallbacks(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            watch(context.getSystemService(PowerManager::class.java))
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun watch(manager: PowerManager) {
        manager.addThermalStatusListener { status -> engine.thermal(throttle(status)) }
    }

    override fun onTrimMemory(level: Int) {
        if (requiresEviction(level)) engine.release()
    }

    @Deprecated("Legacy Android memory pressure signal")
    override fun onLowMemory() = engine.release()

    override fun onConfigurationChanged(newConfig: Configuration) = Unit
}
