package app.iris.designsystem

import android.content.Context
import android.os.SystemClock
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

@Immutable
data class ReviewText(
    val source: String,
    val body: AnnotatedString = AnnotatedString(""),
    val status: String = "Choose a tone",
    val translation: Boolean = false,
    val choices: Choices = Choices()
)

@Immutable
data class ReviewState(
    val text: ReviewText,
    val modes: PersistentMap<String, String> = persistentMapOf(),
    val mode: String = "fix",
    val editable: Boolean = false,
    val ready: Boolean = false,
    val undo: Boolean = false,
    val destination: String = "100% offline · On device",
    val started: Long? = null,
    val busy: Boolean = false,
    val theme: Press? = null
)

enum class Action { Mode, Replace, Copy, Undo, Close, Retry, Toggle }

fun Context.reviewView(updates: StateFlow<ReviewState>, onAction: (Action, String) -> Unit): View =
    ComposeView(this).apply {
        setContent {
            val state by updates.collectAsState()
            IrisTheme(state.theme) { ReviewCard(state, onAction) }
        }
    }

@Composable
fun ReviewCard(state: ReviewState, onAction: (Action, String) -> Unit) {
    val palette = LocalPress.current
    val shape = RoundedCornerShape(18.dp)
    val limit = if (LocalDensity.current.fontScale > 1f) 740.dp else 580.dp
    var open by remember { mutableStateOf(false) }
    val zoom by animateFloatAsState(if (open) 1f else 0f, bloomSpring(), label = "Bloom")
    LaunchedEffect(Unit) { open = true }
    Column(
        modifier = Modifier.safeDrawingPadding().imePadding().padding(12.dp)
            .graphicsLayer {
                scaleX = zoom
                scaleY = zoom
            }
            .fillMaxWidth().heightIn(max = limit).background(palette.paper.card, shape)
            .border(1.5.dp, palette.ink.primary, shape)
            .verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Title("Iris")
        Meter(state.destination, state.started)
        val showModes = !state.undo && !state.busy
        if (showModes && !state.ready) ModeRail(state, onAction)
        ReviewBody(state.text) { onAction(Action.Toggle, it.toString()) }
        Actions(state, onAction)
        if (showModes && state.ready) ModeRail(state, onAction)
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
private fun Meter(destination: String, started: Long?) {
    var now by remember(started) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(started) {
        while (started != null) {
            delay(METER_TICK)
            now = SystemClock.elapsedRealtime()
        }
    }
    val label = if (started == null) destination else "$destination · ${now - started} ms"
    Text(
        label,
        fontFamily = Lettering.mono,
        color = LocalPress.current.ink.primary,
        modifier = Modifier.background(LocalPress.current.plate.wash).padding(8.dp),
        fontSize = 13.sp
    )
}

private const val METER_TICK = 100L

@Composable
private fun ReviewBody(text: ReviewText, toggle: (Int) -> Unit) {
    val palette = LocalPress.current
    Text(
        text.status,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        fontFamily = Lettering.mono,
        color = palette.ink.secondary,
        fontSize = 13.sp
    )
    when {
        text.translation -> Bilingual(text)
        text.choices.parts.isNotEmpty() -> EditPreview(text.choices, toggle)
        text.body.isEmpty() -> Text(
            text.source,
            fontFamily = Lettering.mono,
            color = palette.ink.secondary
        )
        else -> Text(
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
        if (state.undo && !state.busy) {
            Stamp("Undo") { onAction(Action.Undo, "") }
        } else if (state.ready && !state.busy) {
            if (state.editable) Stamp("Replace") { onAction(Action.Replace, "") }
            Stamp("Copy") { onAction(Action.Copy, "") }
            InkButton("Regenerate") { onAction(Action.Retry, state.mode) }
        }
        if (!state.busy) InkButton("Close") { onAction(Action.Close, "") }
    }
}
