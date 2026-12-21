package app.iris.tones

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import app.iris.designsystem.Entry
import app.iris.designsystem.Heading
import app.iris.designsystem.InkButton
import app.iris.designsystem.Note
import app.iris.designsystem.Stamp
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf

@Immutable
data class Tone(val id: String = "", val name: String = "", val instruction: String = "")

@Immutable
data class Rules(
    val tones: PersistentMap<String, Tone> = persistentMapOf(),
    val style: PersistentMap<String, String> = persistentMapOf()
)

@Immutable
sealed interface RuleEdit {
    data class ToneChange(val tone: Tone) : RuleEdit
    data class StyleChange(val id: String, val rule: String?) : RuleEdit
    data class DeleteTone(val id: String) : RuleEdit
}

fun validTone(tone: Tone, current: Rules): Boolean =
    tone.name.isNotBlank() && tone.instruction.isNotBlank() &&
        current.tones.values.none { it.id != tone.id && it.name.equals(tone.name, true) }

@Composable
fun Tones(rules: Rules, edit: (RuleEdit) -> Unit) {
    var draft by remember { mutableStateOf(Tone()) }
    Heading("Your tones")
    Note("Describe how the rewrite should sound. Your tones join the review panel.")
    Entry("Tone name", draft.name) { draft = draft.copy(name = it) }
    Entry("Writing instructions", draft.instruction, lines = 3) {
        draft = draft.copy(instruction = it)
    }
    val prepared = draft.copy(name = draft.name.trim(), instruction = draft.instruction.trim())
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Stamp("Save tone", enabled = validTone(prepared, rules)) {
            edit(RuleEdit.ToneChange(prepared))
            draft = Tone()
        }
        if (draft.id.isNotBlank()) InkButton("Cancel") { draft = Tone() }
    }
    rules.tones.values.forEach { tone ->
        Note(tone.name)
        Note(tone.instruction)
        FlowRow {
            InkButton("Edit") { draft = tone }
            InkButton("Delete") {
                edit(RuleEdit.DeleteTone(tone.id))
                if (draft.id == tone.id) draft = Tone()
            }
        }
    }
    Styles(rules, edit)
}

@Composable
private fun Styles(rules: Rules, edit: (RuleEdit) -> Unit) {
    var id by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    Heading("Writing style")
    Note("Rules apply across tones. Try “Use British spelling” or “Avoid exclamation marks”.")
    Entry("Style rule", value, lines = 2) { value = it }
    FlowRow {
        Stamp("Save rule", enabled = value.isNotBlank()) {
            edit(RuleEdit.StyleChange(id, value.trim()))
            value = ""
            id = ""
        }
        if (id.isNotEmpty()) {
            InkButton("Cancel") {
                id = ""
                value = ""
            }
        }
    }
    rules.style.forEach { (key, text) ->
        Note(text)
        FlowRow {
            InkButton("Edit") {
                id = key
                value = text
            }
            InkButton("Remove") {
                if (id == key) {
                    id = ""
                    value = ""
                }
                edit(RuleEdit.StyleChange(key, null))
            }
        }
    }
}
