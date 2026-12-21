package app.iris.settings

import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.iris.apps.Apps
import app.iris.apps.PolicyChange
import app.iris.apps.Profiles
import app.iris.designsystem.Action
import app.iris.designsystem.InkButton
import app.iris.designsystem.IrisTheme
import app.iris.designsystem.LocalPress
import app.iris.designsystem.Note
import app.iris.designsystem.Press
import app.iris.designsystem.Title
import app.iris.designsystem.paperTexture
import app.iris.models.ModelAction
import app.iris.models.Models
import app.iris.models.Shelf
import app.iris.onboarding.GuidedSetup
import app.iris.onboarding.Setup
import app.iris.onboarding.SetupAction
import app.iris.onboarding.Step
import app.iris.panel.Playground
import app.iris.panel.Writing
import app.iris.tones.RuleEdit
import app.iris.tones.Rules
import app.iris.tones.Tones
import app.iris.words.WordBook
import app.iris.words.WordEdit
import app.iris.words.Words
import kotlinx.coroutines.flow.StateFlow

enum class Page { Playground, Words, Tones, Apps, Models, Settings }

@Immutable
data class Home(
    val setup: Setup = Setup(),
    val page: Page = Page.Playground,
    val ready: Boolean = false,
    val writing: Writing = Writing(),
    val book: WordBook = WordBook(),
    val rules: Rules = Rules(),
    val profiles: Profiles = Profiles(),
    val shelf: Shelf = Shelf(),
    val preferences: Preferences = Preferences(),
    val notice: String = ""
)

sealed interface UiEvent {
    data class Open(val page: Page) : UiEvent
    data class Guided(val action: SetupAction) : UiEvent
    data class Edit(val text: String) : UiEvent
    data class Run(val mode: String) : UiEvent
    data class Review(val action: Action, val argument: String) : UiEvent
    data class Word(val action: WordEdit) : UiEvent
    data class Rule(val action: RuleEdit) : UiEvent
    data class App(val action: PolicyChange) : UiEvent
    data class Model(val action: ModelAction) : UiEvent
    data class Setting(val key: String, val value: String) : UiEvent
    data class Connect(val url: String, val model: String, val enabled: Boolean) : UiEvent
    data object SelfTest : UiEvent
    data object Dismiss : UiEvent
}

fun ComponentActivity.showIris(updates: StateFlow<Home>, send: (UiEvent) -> Unit) {
    setContent {
        val state by updates.collectAsState()
        ReportDrawnWhen { state.ready }
        val press = Press.entries.firstOrNull { it.name == state.preferences.theme }
        IrisTheme(press) { Notebook(state, send) }
    }
}

private const val BACK_SCALE = 0.08f

@Composable
fun Notebook(state: Home, send: (UiEvent) -> Unit) {
    val complete = state.setup.step == Step.Complete
    val review = state.writing.review != null
    val detail = state.page != Page.Playground
    var progress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = detail || review) { events ->
        try {
            events.collect { progress = it.progress }
            if (review) {
                send(
                    UiEvent.Review(Action.Close, "")
                )
            } else {
                send(UiEvent.Open(Page.Playground))
            }
        } finally {
            progress = 0f
        }
    }
    val palette = LocalPress.current
    val frame = Modifier.fillMaxSize().paperTexture(palette).safeDrawingPadding().imePadding()
        .graphicsLayer {
            scaleX = 1f - BACK_SCALE * progress
            scaleY = scaleX
        }
    BoxWithConstraints(frame) {
        val wide = complete && maxWidth >= 600.dp && detail
        Row(Modifier.fillMaxSize()) {
            if (wide) {
                Column(
                    Modifier.width(192.dp).background(palette.paper.well)
                        .verticalScroll(rememberScrollState()).padding(16.dp)
                ) {
                    Title("Iris")
                    Navigation(state.page, send)
                }
            }
            key(state.page, state.setup.step) {
                Content(state, complete && !wide, send)
            }
        }
    }
}

@Composable
private fun Navigation(page: Page, send: (UiEvent) -> Unit) {
    FlowRow {
        Page.entries.forEach {
            val name = if (it == page) "• ${it.name}" else it.name
            InkButton(name) { send(UiEvent.Open(it)) }
        }
    }
}

@Composable
private fun Content(state: Home, navigate: Boolean, send: (UiEvent) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (navigate) Navigation(state.page, send)
        if (state.notice.isNotBlank()) {
            Note(state.notice)
            InkButton("Dismiss") { send(UiEvent.Dismiss) }
        }
        when {
            !state.ready -> Title("Iris")
            state.setup.step != Step.Complete -> GuidedSetup(
                state.setup,
                state.shelf,
                { send(UiEvent.Guided(it)) },
                { send(UiEvent.Model(it)) }
            ) { Editor(state.writing, send) }
            else -> Screen(state, send)
        }
    }
}

@Composable
private fun Screen(state: Home, send: (UiEvent) -> Unit) {
    when (state.page) {
        Page.Playground -> Editor(state.writing, send)
        Page.Words -> Words(state.book) { send(UiEvent.Word(it)) }
        Page.Tones -> Tones(state.rules) { send(UiEvent.Rule(it)) }
        Page.Apps -> Apps(state.profiles) { send(UiEvent.App(it)) }
        Page.Models -> Models(state.shelf, { send(UiEvent.Model(it)) }) { key, value ->
            send(UiEvent.Setting(key, value))
        }
        Page.Settings -> Settings(state.preferences, send)
    }
}

@Composable
private fun Editor(writing: Writing, send: (UiEvent) -> Unit) {
    Playground(
        writing,
        { send(UiEvent.Edit(it)) },
        { send(UiEvent.Run(it)) },
        { action, argument -> send(UiEvent.Review(action, argument)) }
    )
}
