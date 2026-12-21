package app.iris

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class IrisTile : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching: kotlinx.coroutines.Job? = null

    override fun onStartListening() {
        super.onStartListening()
        watching?.cancel()
        watching = scope.launch {
            dependencies().engine().state.map { it.isNotBlank() }.collect { loaded ->
                qsTile?.apply {
                    label = if (loaded) "Free Iris memory" else "Iris Fix"
                    state = if (loaded) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                    updateTile()
                }
            }
        }
    }

    override fun onStopListening() {
        watching?.cancel()
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val engine = dependencies().engine()
        if (engine.state.value.isNotBlank()) engine.release() else openIris()
    }

    // The PendingIntent API is available starting on Android 14.
    @Suppress("DEPRECATION")
    private fun openIris() {
        val open = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE)
            )
        } else {
            startActivityAndCollapse(open)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
