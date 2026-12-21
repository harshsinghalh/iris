package app.iris.overlay

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.ui.text.AnnotatedString
import app.iris.designsystem.Action
import app.iris.designsystem.ReviewState
import app.iris.designsystem.ReviewText
import app.iris.enginebridge.Draft
import app.iris.enginebridge.Event
import app.iris.enginebridge.Writer
import app.iris.nativecore.IrisException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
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

    fun begin(quick: Boolean) {
        if (!quick) landing.reveal()
        job = scope.launch {
            guarded {
                val modes = writer.modes()
                val mode = draft.mode.ifBlank { writer.startingTone(draft.owner) }
                state.value = state.value.copy(mode = mode, modes = modes)
                if (draft.mode.isNotBlank()) runDraft(mode, quick, false)
            }
        }
    }

    fun stop() {
        if (job?.isActive == true) writer.cancel()
        job?.cancel()
        answer = null
    }

    fun action(event: Action, argument: String) {
        when (event) {
            Action.Mode, Action.Retry -> {
                stop()
                job = scope.launch { guarded { runDraft(argument, false, event == Action.Retry) } }
            }
            Action.Close -> landing.close()
            Action.Copy -> copy()
            Action.Replace -> answer?.let { result ->
                state.value = state.value.copy(ready = false)
                job = scope.launch { guarded { commit(result, false) } }
            }
            Action.Undo -> {
                job = scope.launch {
                    if (landing.undo()) {
                        landing.close()
                    } else {
                        status(
                            "The field changed. Undo cancelled."
                        )
                    }
                }
            }
        }
    }

    private suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IllegalStateException) {
            failure("Open Iris and download a model to start.")
        } catch (_: IrisException) {
            failure("Iris could not verify this edit. The original is unchanged.")
        } catch (_: java.security.GeneralSecurityException) {
            failure("Unlock the device to access your Iris settings.")
        }
    }

    private suspend fun runDraft(mode: String, quick: Boolean, retry: Boolean) {
        state.value = state.value.copy(mode = mode, ready = false)
        status("Checking on device…")
        writer.rewrite(draft.copy(mode = mode, retry = retry)).collect { event ->
            when (event) {
                is Event.Stream -> status("Working on device…", AnnotatedString(event.text))
                is Event.Finished -> finish(JSONObject(event.json), quick)
            }
        }
    }

    private fun failure(message: String) {
        status(message)
        landing.reveal()
    }

    private fun status(message: String, body: AnnotatedString = AnnotatedString("")) {
        state.value = state.value.copy(text = ReviewText(draft.text, body, message))
    }

    private suspend fun finish(result: JSONObject, quick: Boolean) {
        val verdict = result.getJSONObject("verdict")
        val clean = verdict.getString("kind") == "unchanged"
        val translation = result.getBoolean("translated")
        val body = formatAnswer(context, result)
        val elapsed = result.getLong("latency_ms")
        val label = if (clean) "Looks good as written" else "On device · $elapsed ms"
        answer = result
        state.value = state.value.copy(
            text = ReviewText(draft.text, body, label, translation),
            ready = !clean
        )
        if (quick && !clean) commit(result, true) else landing.reveal()
    }

    private suspend fun commit(result: JSONObject, quick: Boolean) {
        val replacement = result.getJSONObject("verdict").getString("text")
        when (landing.commit(replacement, result, quick)) {
            Outcome.Applied -> {
                state.value = state.value.copy(undo = true, ready = false)
                status("Fixed", AnnotatedString(replacement))
            }
            Outcome.Abort -> {
                state.value = state.value.copy(ready = false)
                status("The field changed. Nothing was replaced.")
            }
            Outcome.Returned -> return
            Outcome.Review -> state.value = state.value.copy(ready = true)
        }
        landing.reveal()
    }

    private fun copy() {
        val text = answer?.getJSONObject("verdict")?.getString("text") ?: return
        val clip = ClipData.newPlainText("Iris", text)
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        status("Copied", state.value.text.body)
    }
}
