package app.iris.words

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.iris.designsystem.Entry
import app.iris.designsystem.Heading
import app.iris.designsystem.InkButton
import app.iris.designsystem.Note
import app.iris.designsystem.Stamp
import app.iris.designsystem.Toggle
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf

@Immutable
data class WordBook(
    val terms: PersistentMap<String, String> = persistentMapOf(),
    val learned: PersistentMap<String, String> = persistentMapOf()
)

@Immutable
sealed interface WordEdit {
    data class Save(val previous: String, val term: String, val exact: Boolean) : WordEdit
    data class Remove(val term: String) : WordEdit
    data class Learn(val term: String, val keep: Boolean) : WordEdit
    data object Import : WordEdit
    data object Export : WordEdit
}

@Composable
fun Words(book: WordBook, edit: (WordEdit) -> Unit) {
    var previous by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("") }
    val names = remember(book.terms, filter) {
        book.terms.keys.filter {
            it.contains(filter, true)
        }.sortedWith(String.CASE_INSENSITIVE_ORDER)
    }
    Heading("Words Iris never changes")
    Note("Protect names, product codes and your own language. Stored only on this device.")
    EditTerm(previous, book, edit) { previous = "" }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        InkButton("Import JSON") { edit(WordEdit.Import) }
        InkButton("Export JSON", book.terms.isNotEmpty()) { edit(WordEdit.Export) }
    }
    if (book.learned.isNotEmpty()) Learned(book, edit)
    Entry("Find a word", filter) { filter = it }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
        items(names, key = { it }) { term ->
            Column {
                Note(term + if (book.terms[term].toBoolean()) " · exact case" else " · any case")
                FlowRow {
                    InkButton("Edit") { previous = term }
                    InkButton("Remove") {
                        if (previous == term) previous = ""
                        edit(WordEdit.Remove(term))
                    }
                }
            }
        }
    }
}

@Composable
private fun EditTerm(old: String, book: WordBook, edit: (WordEdit) -> Unit, done: () -> Unit) {
    var value by remember(old) { mutableStateOf(old) }
    var exact by remember(old) { mutableStateOf(book.terms[old].toBoolean()) }
    val name = value.trim()
    val duplicate = name != old && name in book.terms
    Entry(if (old.isEmpty()) "New word or phrase" else "Edit $old", value) { value = it }
    Toggle("Match exact case", exact) { exact = it }
    if (duplicate) Note("This word is already protected.")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Stamp("Save word", enabled = validTerm(name) && !duplicate) {
            edit(WordEdit.Save(old, name, exact))
            value = ""
            exact = false
            done()
        }
        if (old.isNotEmpty()) InkButton("Cancel") { done() }
    }
}

@Composable
private fun Learned(book: WordBook, edit: (WordEdit) -> Unit) {
    Heading("Words you kept")
    Note("Choose which reverted words Iris should always protect.")
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
        items(book.learned.keys.toList(), key = { it }) { word ->
            Column {
                Note(word)
                FlowRow {
                    InkButton("Protect") { edit(WordEdit.Learn(word, true)) }
                    InkButton("Dismiss") { edit(WordEdit.Learn(word, false)) }
                }
            }
        }
    }
}
