package app.iris.settings

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.iris.designsystem.Entry
import app.iris.designsystem.Heading
import app.iris.designsystem.InkButton
import app.iris.designsystem.Note
import app.iris.designsystem.Press
import app.iris.designsystem.Stamp
import app.iris.designsystem.Toggle
import app.iris.onboarding.SetupAction

@Immutable
data class Preferences(
    val theme: String = "System",
    val url: String = "",
    val model: String = "",
    val enabled: Boolean = false,
    val audit: String = "",
    val quick: Boolean = true
)

@Composable
internal fun Settings(prefs: Preferences, send: (UiEvent) -> Unit) {
    Heading("Appearance · ${prefs.theme}")
    FlowRow {
        InkButton("System") { send(UiEvent.Setting("theme", "System")) }
        Press.entries.forEach { theme ->
            InkButton(theme.name) { send(UiEvent.Setting("theme", theme.name)) }
        }
    }
    Heading("Where you write")
    InkButton("Accessibility settings") { send(UiEvent.Guided(SetupAction.Accessibility)) }
    Toggle("Double-tap to apply small fixes", prefs.quick) {
        send(UiEvent.Setting("quick", it.toString()))
    }
    Note("Large changes and translations always open for review.")
    Heading("Privacy audit")
    Note("Selection actions and the floating flower run on device. Downloads use the internet.")
    Note("Turn on airplane mode and run the test with a downloaded model.")
    Stamp("Test offline inference") { send(UiEvent.SelfTest) }
    if (prefs.audit.isNotBlank()) Note(prefs.audit)
    Connection(prefs, send)
}

@Composable
private fun Connection(prefs: Preferences, send: (UiEvent) -> Unit) {
    var url by remember(prefs.url) { mutableStateOf(prefs.url) }
    var model by remember(prefs.model) { mutableStateOf(prefs.model) }
    Heading("Local server · Playground only")
    val badge = if (prefs.enabled) "Network enabled · ${prefs.url}" else "Off · On-device model"
    Note(badge)
    Note(
        "Playground will send text and rules to this address. HTTP is unencrypted."
    )
    Entry("Private or loopback IP URL", url) { url = it }
    Entry("OpenAI-compatible model ID", model) { model = it }
    if (prefs.enabled) {
        Stamp("Disable network mode") { send(UiEvent.Connect(prefs.url, prefs.model, false)) }
    } else {
        Stamp("Enable for Playground", enabled = url.isNotBlank() && model.isNotBlank()) {
            send(UiEvent.Connect(url.trim(), model.trim(), true))
        }
    }
}
