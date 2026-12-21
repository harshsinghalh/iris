package app.iris.overlay

import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.text.AnnotatedString
import app.iris.designsystem.Action
import app.iris.designsystem.Choices
import app.iris.designsystem.Press
import app.iris.designsystem.ReviewState
import app.iris.designsystem.ReviewText
import app.iris.enginebridge.Draft
import app.iris.enginebridge.Event
import app.iris.enginebridge.Server
import app.iris.enginebridge.Writer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class Outcome { Applied, Review, Abort, Returned }

interface Landing {
    fun reveal()
    suspend fun commit(text: String, answer: JSONObject, quick: Boolean): Outcome
    suspend fun undo(): Boolean
    fun close()
}

class ReviewSession(
    private val context: Context,
    private val scope: CoroutineScope,
    private val writer: Writer,
    private val draft: Draft,
    private val landing: Landing,
    editable: Boolean
) {
    val state = MutableStateFlow(ReviewState(ReviewText(draft.text), editable = editable))
    private var job: Job? = null
    private var answer: JSONObject? = null
    private var endpoint: Server? = null

    fun begin(quick: Boolean, server: Server? = null) {
        endpoint = server
        if (server != null) {
            state.value = state.value.copy(destination = "Network enabled · ${server.url}")
        }
        if (!quick) landing.reveal()
        start {
            val modes = writer.modes()
            val choice = draft.mode.ifBlank { writer.startingTone(draft.owner) }
            val mode = choice.takeIf { it in modes } ?: "fix"
            val theme = writer.theme()
            val press = Press.entries.firstOrNull { it.name == theme }
            state.value = state.value.copy(mode = mode, modes = modes, theme = press)
            if (draft.mode.isNotBlank()) runDraft(mode, quick, false)
        }
    }

    fun stop() {
        if (state.value.started != null && job?.isActive == true) writer.cancel()
        job?.cancel()
        answer = null
    }

    fun action(event: Action, argument: String) {
        val current = state.value
        if (current.busy) return
        when (event) {
            Action.Mode, Action.Retry -> {
                stop()
                start { runDraft(argument, false, event == Action.Retry) }
            }
            Action.Close -> landing.close()
            Action.Toggle -> {
                val choices = current.text.choices
                val next = choices.toggle(argument.toIntOrNull() ?: 0)
                state.value = current.copy(text = current.text.copy(choices = next))
            }
            Action.Copy, Action.Replace -> if (current.ready) {
                if (event == Action.Replace && !current.editable) return
                answer?.let { result -> start { deliver(result, false, event == Action.Copy) } }
            }
            Action.Undo -> if (current.undo) {
                start {
                    state.value = current.copy(busy = true)
                    if (landing.undo()) {
                        landing.close()
                    } else {
                        failure("The field changed. Undo cancelled.")
                    }
                }
            }
        }
    }

    private fun start(block: suspend () -> Unit) {
        job = scope.launch { guarded(::failure, block) }
    }

    private fun failure(message: String) {
        answer = null
        state.value = state.value.copy(
            text = ReviewText(draft.text, status = message),
            started = null,
            ready = false,
            busy = false,
            undo = false
        )
        landing.reveal()
    }

    private suspend fun runDraft(mode: String, quick: Boolean, retry: Boolean) {
        val label = if (endpoint == null) "Checking on device…" else "Contacting local server…"
        state.value = state.value.copy(
            mode = mode,
            ready = false,
            started = SystemClock.elapsedRealtime(),
            text = ReviewText(draft.text, status = label)
        )
        writer.rewrite(draft.copy(mode = mode, retry = retry), endpoint).collect { event ->
            when (event) {
                is Event.Stream -> {
                    val stream = ReviewText(draft.text, AnnotatedString(event.text), label)
                    state.value = state.value.copy(text = stream)
                }
                is Event.Finished -> finish(event.json, quick)
            }
        }
    }

    private suspend fun finish(json: String, quick: Boolean) {
        val (result, text) = withContext(Dispatchers.Default) {
            val result = JSONObject(json)
            check(result.getString("original") == draft.text)
            val verdict = result.getJSONObject("verdict")
            val clean = verdict.getString("kind") == "unchanged"
            val translation = result.getBoolean("translated")
            val changes = if (clean || translation) Choices() else parseChanges(result)
            val elapsed = result.getLong("latency_ms")
            val count = verdict.getInt("count")
            val label = if (clean) "Looks good as written" else "$count words changed"
            val body = AnnotatedString(verdict.getString("text"))
            result to ReviewText(draft.text, body, "$label · $elapsed ms", translation, changes)
        }
        answer = result
        val changed = text.body.text != draft.text
        state.value = state.value.copy(text = text, ready = changed, started = null)
        if (quick && changed) deliver(result, true, false) else landing.reveal()
    }

    private suspend fun deliver(result: JSONObject, quick: Boolean, copy: Boolean) {
        val current = state.value
        state.value = current.copy(busy = true)
        val output = resolve(result, current.text.choices)
        if (copy) {
            context.copyPrivate(output.text)
            state.value = current.copy(text = current.text.copy(status = "Copied"))
            learn(writer, output.learn)
        } else {
            val outcome = landing.commit(output.text, result, quick)
            when (outcome) {
                Outcome.Applied -> {
                    val preview = ReviewText(draft.text, AnnotatedString(output.text), "Fixed")
                    state.value = current.copy(undo = true, ready = false, text = preview)
                }
                Outcome.Abort -> failure("The field changed. Nothing was replaced.")
                Outcome.Returned -> Unit
                Outcome.Review -> state.value = current.copy(ready = true)
            }
            if (outcome != Outcome.Returned) landing.reveal()
            if (outcome == Outcome.Applied || outcome == Outcome.Returned) {
                learn(writer, output.learn)
            }
        }
    }
}

private suspend fun learn(writer: Writer, terms: List<String>) {
    if (terms.isNotEmpty()) {
        withContext(NonCancellable) {
            guarded({ android.util.Log.w("Iris", "Could not save learned words") }) {
                writer.remember(terms)
            }
        }
    }
}
