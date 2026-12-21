package app.iris.models

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.iris.designsystem.Heading
import app.iris.designsystem.InkButton
import app.iris.designsystem.Note
import app.iris.designsystem.Stamp
import app.iris.designsystem.Toggle
import kotlin.math.roundToInt
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf

private const val MAX_PERCENT = 100f
private const val MIN_IDLE = 5f
private const val MAX_IDLE = 240f
private const val DEFAULT_IDLE = 30

@Immutable
data class ModelItem(
    val id: String,
    val name: String,
    val size: String,
    val installed: Boolean,
    val progress: Int? = null,
    val status: String = "",
    val recommended: Boolean = false,
    val partial: Boolean = false
)

@Immutable
data class Shelf(
    val models: PersistentList<ModelItem> = persistentListOf(),
    val selected: String = "",
    val usable: String = "",
    val loaded: String = "",
    val footprint: String = "",
    val idle: Int = DEFAULT_IDLE,
    val gpu: Boolean = false,
    val eco: Boolean = false,
    val checking: Boolean = false
)

enum class Command { Download, Pause, Cancel, Select, Delete, Release, Probe, Cpu, Import }

data class ModelAction(val command: Command, val id: String = "")

@Composable
fun Models(shelf: Shelf, command: (ModelAction) -> Unit, preference: (String, String) -> Unit) {
    Heading("Models & memory")
    Note(shelf.footprint)
    Note("In memory · ${shelf.loaded.ifEmpty { "None" }}")
    Stamp("Free memory now", enabled = shelf.loaded.isNotEmpty()) {
        command(ModelAction(Command.Release))
    }
    Memory(shelf, preference, command)
    ModelPicker(shelf, command)
    Heading("Import a local GGUF")
    Note("Choose the prompt format matching your GGUF. Iris copies it to private storage.")
    FlowRow {
        InkButton("Qwen format") { command(ModelAction(Command.Import, "custom-qwen")) }
        InkButton("Gemma format") { command(ModelAction(Command.Import, "custom-gemma")) }
    }
}

@Composable
private fun Memory(
    shelf: Shelf,
    preference: (String, String) -> Unit,
    send: (ModelAction) -> Unit
) {
    var minutes by remember(shelf.idle) { mutableFloatStateOf(shelf.idle.toFloat()) }
    Note("Unload after ${minutes.roundToInt()} idle minutes")
    Slider(
        value = minutes,
        valueRange = MIN_IDLE..MAX_IDLE,
        onValueChange = { minutes = it },
        onValueChangeFinished = { preference("idle", minutes.roundToInt().toString()) }
    )
    Toggle("Use one CPU thread instead of four", shelf.eco) {
        preference("eco", it.toString())
    }
    Note("High temperature always limits processing to one CPU thread.")
    val label = if (shelf.checking) "Checking GPU…" else "Vulkan acceleration"
    Toggle(label, shelf.gpu, !shelf.checking && shelf.models.any { it.installed }) {
        send(ModelAction(if (it) Command.Probe else Command.Cpu, shelf.selected))
    }
}

@Composable
fun ModelPicker(shelf: Shelf, command: (ModelAction) -> Unit) {
    Note("Free space · ${shelf.usable}")
    shelf.models.forEach { model ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Heading(model.name)
            val advice = if (model.recommended) " · Recommended for your RAM" else ""
            Note(model.size + advice)
            if (model.status.isNotEmpty()) Note(model.status)
            ModelActions(model, shelf.selected, command)
        }
    }
}

@Composable
private fun ModelActions(item: ModelItem, selected: String, send: (ModelAction) -> Unit) {
    var confirm by remember(item.id, item.installed) { mutableStateOf(false) }
    val progress = item.progress
    when {
        progress != null -> {
            LinearProgressIndicator(
                progress = { progress / MAX_PERCENT },
                modifier = Modifier.fillMaxWidth()
            )
            FlowRow {
                InkButton("Pause") { send(ModelAction(Command.Pause, item.id)) }
                InkButton("Cancel") { send(ModelAction(Command.Cancel, item.id)) }
            }
        }
        item.installed -> FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (item.id == selected) {
                Note("Selected")
            } else {
                InkButton("Use model") { send(ModelAction(Command.Select, item.id)) }
            }
            if (confirm) {
                InkButton("Confirm deletion") { send(ModelAction(Command.Delete, item.id)) }
                InkButton("Keep") { confirm = false }
            } else {
                InkButton("Delete") { confirm = true }
            }
        }
        else -> FlowRow {
            Stamp(if (item.partial) "Resume" else "Download") {
                send(ModelAction(Command.Download, item.id))
            }
            if (item.partial) {
                InkButton("Discard partial") {
                    send(ModelAction(Command.Cancel, item.id))
                }
            }
        }
    }
}
