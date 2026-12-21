package app.iris.panel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import app.iris.designsystem.Action
import app.iris.designsystem.Entry
import app.iris.designsystem.Heading
import app.iris.designsystem.InkButton
import app.iris.designsystem.Note
import app.iris.designsystem.ReviewCard
import app.iris.designsystem.ReviewState
import app.iris.designsystem.Stamp

@Immutable
data class Writing(
    val draft: String = "",
    val review: ReviewState? = null,
    val destination: String = "",
    val hinge: Int = 0
)

private val digits = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six)

private const val PANE_GAP = 16

private fun trigger(key: KeyEvent) =
    key.isAltPressed && (key.key == Key.I || (key.isCtrlPressed && key.key == Key.G))

private fun ReviewState?.canReplace() = this != null && ready && editable

private fun ReviewState?.modeKey(key: Key): String? {
    if (this == null || undo) return null
    return modes.keys.elementAtOrNull(digits.indexOf(key))
}

private fun shortcut(
    key: KeyEvent,
    state: Writing,
    run: (String) -> Unit,
    action: (Action, String) -> Unit
): Boolean {
    if (key.type != KeyEventType.KeyDown || state.review?.busy == true) return false
    val review = state.review
    val mode = review.modeKey(key.key)
    return when {
        trigger(key) && state.draft.isNotBlank() -> run("fix")
        key.key == Key.Enter && review.canReplace() -> action(Action.Replace, "")
        key.key == Key.Escape && review != null -> action(Action.Close, "")
        key.key == Key.Z && key.isCtrlPressed && review?.undo == true -> action(Action.Undo, "")
        mode != null -> action(Action.Mode, mode)
        else -> null
    } != null
}

@Composable
fun Playground(
    state: Writing,
    change: (String) -> Unit,
    run: (String) -> Unit,
    action: (Action, String) -> Unit
) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().onPreviewKeyEvent { shortcut(it, state, run, action) }
    ) {
        val review = state.review
        if (maxWidth >= 550.dp && review != null) {
            Row(horizontalArrangement = Arrangement.spacedBy((state.hinge + PANE_GAP).dp)) {
                Column(Modifier.weight(1f)) { Editor(state, change, run) }
                Column(Modifier.weight(1f)) { ReviewCard(review, action) }
            }
        } else {
            Column {
                if (review != null) ReviewCard(review, action)
                Editor(state, change, run)
            }
        }
    }
}

@Composable
private fun Editor(state: Writing, change: (String) -> Unit, run: (String) -> Unit) {
    val allowed = state.draft.isNotBlank() && state.review?.busy != true
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Playground")
        Note(state.destination.ifEmpty { "100% offline · On device" })
        Entry("Your text", state.draft, lines = 4) {
            if (it.length <= MAX_DRAFT && state.review?.busy != true) change(it)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stamp("Fix", enabled = allowed) { run("fix") }
            InkButton("Change tone", allowed) { run("") }
            InkButton("Clear", allowed) { change("") }
        }
    }
}

private const val MAX_DRAFT = 24000
