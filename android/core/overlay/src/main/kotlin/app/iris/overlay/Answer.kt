package app.iris.overlay

import app.iris.designsystem.Change
import app.iris.designsystem.Choices
import app.iris.enginebridge.resolveEdits
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal fun parseChanges(result: JSONObject): Choices {
    val verdict = result.getJSONObject("verdict")
    val parts = verdict.getJSONArray("segments")
    val changes = mutableListOf<Change>()
    repeat(parts.length()) { index ->
        val item = parts.getJSONObject(index)
        val id = item.getInt("hunk")
        val text = item.getString("text")
        val previous = changes.lastOrNull()
        when (item.getString("kind")) {
            "same" -> changes.add(Change(0, text, text))
            "removed" -> changes.add(Change(id, text, ""))
            "added" -> if (previous != null && previous.id == id) {
                changes[changes.lastIndex] = previous.copy(after = text)
            } else {
                changes.add(Change(id, "", text))
            }
            else -> error("Unknown edit type")
        }
    }
    val choices = Choices(changes.toPersistentList())
    check(choices.selected() == verdict.getString("text"))
    check(changes.joinToString("") { it.before } == result.getString("original"))
    return choices
}

internal data class Output(val text: String, val learn: List<String>)

internal suspend fun resolve(answer: JSONObject, choices: Choices): Output =
    withContext(Dispatchers.Default) {
        val selected = resolveEdits(answer.toString(), choices.rejected)
        val terms = selected.getJSONArray("learn")
        val text = selected.getString("text")
        check(choices.parts.isEmpty() || text == choices.selected())
        Output(text, List(terms.length()) { i -> terms.getString(i) })
    }
