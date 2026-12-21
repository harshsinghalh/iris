package app.iris

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.iris.designsystem.IrisTheme
import app.iris.designsystem.Lettering
import app.iris.designsystem.LocalPress
import app.iris.designsystem.Stamp
import app.iris.designsystem.Title
import app.iris.designsystem.paperTexture
import app.iris.enginebridge.IrisEngine
import app.iris.enginebridge.recommendedModel
import app.iris.work.Transfers
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var engine: IrisEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            IrisTheme {
                val state by engine.state.collectAsState()
                EngineStatus(state, engine::release) {
                    Transfers.start(this, recommendedModel(this))
                }
            }
        }
    }
}

@Composable
private fun EngineStatus(state: String, release: () -> Unit, download: () -> Unit) {
    val c = LocalPress.current
    Column(
        modifier = Modifier.fillMaxSize().paperTexture(c).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Title("Iris")
        Text("Model & memory", fontFamily = Lettering.poster, color = c.ink.primary)
        Text(
            if (state.isBlank()) "No model in memory" else state,
            fontFamily = Lettering.mono, color = c.ink.secondary,
        )
        Stamp("Download recommended model", action = download)
        Stamp("Free memory now", enabled = state.isNotBlank(), action = release)
    }
}
