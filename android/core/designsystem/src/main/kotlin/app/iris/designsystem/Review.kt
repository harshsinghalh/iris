package app.iris.designsystem

import android.content.Context
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.flow.StateFlow

@Immutable
data class ReviewText(
    val source: String,
    val body: AnnotatedString = AnnotatedString(""),
    val status: String = "Choose a tone",
    val translation: Boolean = false
)

@Immutable
data class ReviewState(
    val text: ReviewText,
    val modes: PersistentMap<String, String> = persistentMapOf(),
    val mode: String = "fix",
    val editable: Boolean = false,
    val ready: Boolean = false,
    val undo: Boolean = false
)

enum class Action { Mode, Replace, Copy, Undo, Close, Retry }

fun Context.reviewView(updates: StateFlow<ReviewState>, onAction: (Action, String) -> Unit): View =
    ComposeView(this).apply {
        setContent {
            IrisTheme {
                val state by updates.collectAsState()
                ReviewCard(state, onAction)
            }
        }
    }

@Composable
fun ReviewCard(state: ReviewState, onAction: (Action, String) -> Unit) {
    val palette = LocalPress.current
    val shape = RoundedCornerShape(18.dp)
    var open by remember { mutableStateOf(false) }
    val zoom by animateFloatAsState(if (open) 1f else 0f, bloomSpring(), label = "Bloom")
    LaunchedEffect(Unit) { open = true }
    Column(
        modifier = Modifier.safeDrawingPadding().imePadding().padding(12.dp)
            .graphicsLayer {
                scaleX = zoom
                scaleY = zoom
            }
            .fillMaxWidth().heightIn(max = 580.dp).background(palette.paper.card, shape)
            .border(1.5.dp, palette.ink.primary, shape)
            .verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Title("Iris")
        if (!state.undo) ModeRail(state, onAction)
        ReviewBody(state.text)
        Actions(state, onAction)
    }
}

@Composable
private fun ModeRail(state: ReviewState, onAction: (Action, String) -> Unit) {
    val ink = LocalPress.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        state.modes.forEach { (key, label) ->
            val fill = if (key == state.mode) ink.plate.wash else ink.paper.well
            TextButton(
                modifier = Modifier.background(fill, RoundedCornerShape(8.dp)),
                onClick = { onAction(Action.Mode, key) }
            ) {
                Text(label, fontFamily = Lettering.mono, color = ink.ink.primary)
            }
        }
    }
}

@Composable
private fun ReviewBody(text: ReviewText) {
    val palette = LocalPress.current
    Text(
        text.status,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        fontFamily = Lettering.mono,
        color = palette.ink.secondary,
        fontSize = 13.sp
    )
    if (text.translation || text.body.isEmpty()) {
        if (text.translation) Text("ORIGINAL", color = palette.plate.cobalt)
        Text(text.source, fontFamily = Lettering.mono, color = palette.ink.secondary)
    }
    if (text.translation) Text("ENGLISH", color = palette.plate.cobalt)
    if (text.body.isNotEmpty()) {
        Text(
            text.body,
            fontFamily = Lettering.mono,
            fontSize = 17.sp,
            color = palette.ink.primary,
            lineHeight = 26.sp
        )
    }
}

@Composable
private fun Actions(state: ReviewState, onAction: (Action, String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.undo) {
            Stamp("Undo") { onAction(Action.Undo, "") }
        } else if (state.ready) {
            if (state.editable) Stamp("Replace") { onAction(Action.Replace, "") }
            Stamp("Copy") { onAction(Action.Copy, "") }
            TextButton(onClick = { onAction(Action.Retry, state.mode) }) { Text("Regenerate") }
        }
        TextButton(onClick = { onAction(Action.Close, "") }) { Text("Close") }
    }
}
