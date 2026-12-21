package app.iris

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import app.iris.designsystem.showEngineStatus
import app.iris.enginebridge.recommendedModel
import app.iris.work.Transfers
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val engine = dependencies().engine()
        showEngineStatus(engine.state, engine::release) {
            Transfers.start(this, recommendedModel(this))
        }
    }
}
