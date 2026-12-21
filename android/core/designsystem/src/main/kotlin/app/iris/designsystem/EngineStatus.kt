package app.iris.designsystem

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import kotlinx.coroutines.flow.StateFlow

fun ComponentActivity.showEngineStatus(
    updates: StateFlow<String>,
    release: () -> Unit,
    download: () -> Unit
) {
    setContent {
        IrisTheme {
            val state by updates.collectAsState()
            EngineStatus(state, release, download)
        }
    }
}

@Composable
private fun EngineStatus(state: String, release: () -> Unit, download: () -> Unit) {
    val c = LocalPress.current
    Column(
        modifier = Modifier.fillMaxSize().paperTexture(c).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Title("Iris")
        Text("Model & memory", fontFamily = Lettering.poster, color = c.ink.primary)
        Text(
            if (state.isBlank()) "No model in memory" else state,
            fontFamily = Lettering.mono,
            color = c.ink.secondary
        )
        Stamp("Download recommended model", action = download)
        Stamp("Free memory now", enabled = state.isNotBlank(), action = release)
    }
}
