package app.iris.apps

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
import app.iris.designsystem.Toggle
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf

@Immutable
data class Profile(
    val owner: String,
    val name: String,
    val blocked: Boolean,
    val locked: Boolean,
    val mode: String
)

@Immutable
data class Profiles(
    val installed: PersistentList<Profile> = persistentListOf(),
    val labels: PersistentMap<String, String> = persistentMapOf()
)

@Immutable
sealed interface PolicyChange {
    data class Exclude(val owner: String, val blocked: Boolean) : PolicyChange
    data class Start(val owner: String, val mode: String?) : PolicyChange
}

fun Profile.visible(query: String): Boolean =
    name.contains(query, true) || owner.contains(query, true)

@Composable
fun Apps(profiles: Profiles, change: (PolicyChange) -> Unit) {
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf("") }
    val filtered = remember(query, profiles) {
        profiles.installed.filter { it.visible(query.trim()) }
    }
    Heading("Where Iris works")
    Note("Exclude private apps or choose a starting tone. Protected apps stay locked.")
    Entry("Find app or package", query) { query = it }
    Note("${filtered.size} apps and protected packages")
    LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(filtered, key = { it.owner }) { app ->
            Column {
                val label = if (app.locked) "Always excluded" else "Exclude"
                Toggle("$label · ${app.name}", app.blocked || app.locked, !app.locked) {
                    change(PolicyChange.Exclude(app.owner, it))
                }
                Note(app.owner)
                if (!app.blocked && !app.locked) {
                    val mode = profiles.labels[app.mode] ?: "Fix"
                    InkButton("Starts with $mode") {
                        selected = if (selected == app.owner) "" else app.owner
                    }
                    if (selected == app.owner) {
                        Modes(profiles.labels) {
                            change(PolicyChange.Start(app.owner, it))
                            selected = ""
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Modes(labels: PersistentMap<String, String>, select: (String?) -> Unit) {
    FlowRow {
        InkButton("Default") { select(null) }
        labels.forEach { (id, label) -> InkButton(label) { select(id) } }
    }
}
