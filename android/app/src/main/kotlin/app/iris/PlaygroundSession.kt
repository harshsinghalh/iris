package app.iris

import android.content.Context
import app.iris.designsystem.Action
import app.iris.enginebridge.Draft
import app.iris.enginebridge.Server
import app.iris.enginebridge.Writer
import app.iris.overlay.Landing
import app.iris.overlay.Outcome
import app.iris.overlay.ReviewSession
import app.iris.panel.Writing
import app.iris.settings.Home
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

class PlaygroundSession(
    private val context: Context,
    private val scope: CoroutineScope,
    private val writer: Writer,
    private val state: MutableStateFlow<Home>
) : Landing {
    private var original = ""
    private var applied: String? = null
    private var review: ReviewSession? = null
    private var subscription: Job? = null

    private fun update(change: (Writing) -> Writing) {
        state.update { it.copy(writing = change(it.writing)) }
    }

    fun edit(text: String) {
        close()
        update { it.copy(draft = text) }
    }

    fun start(mode: String) {
        close()
        val current = state.value
        original = current.writing.draft
        val prefs = current.preferences
        val endpoint = if (prefs.enabled) Server(prefs.url, prefs.model) else null
        val draft = Draft(original, context.packageName, mode)
        val session = ReviewSession(context, scope, writer, draft, this, true)
        review = session
        session.begin(false, endpoint)
    }

    fun action(action: Action, value: String) {
        review?.action(action, value)
    }

    override fun reveal() {
        if (subscription?.isActive == true) return
        val session = review ?: return
        subscription = scope.launch {
            session.state.collect { snapshot -> update { it.copy(review = snapshot) } }
        }
    }

    override suspend fun commit(text: String, answer: JSONObject, quick: Boolean): Outcome {
        if (state.value.writing.draft != original || applied != null) return Outcome.Abort
        applied = text
        update { it.copy(draft = text) }
        return Outcome.Applied
    }

    override suspend fun undo(): Boolean {
        if (state.value.writing.draft != applied) return false
        update { it.copy(draft = original) }
        return true
    }

    override fun close() {
        subscription?.cancel()
        subscription = null
        review?.stop()
        review = null
        applied = null
        original = ""
        update { it.copy(review = null) }
    }
}
