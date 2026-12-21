package app.iris.overlay

import android.accessibilityservice.AccessibilityService
import app.iris.designsystem.reviewView
import app.iris.enginebridge.Draft
import app.iris.enginebridge.PrivateStore
import app.iris.enginebridge.Writer
import app.iris.enginebridge.quickDecision
import app.iris.textbridge.FocusedField
import app.iris.textbridge.Receipt
import app.iris.textbridge.Selection
import app.iris.textbridge.Shield
import app.iris.textbridge.exclusions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject

class BridgeController(
    private val service: AccessibilityService,
    private val scope: CoroutineScope,
    private val store: PrivateStore,
    private val writer: Writer
) : Landing {
    private val windows = WindowHost(service)

    @Volatile private var blocked = emptySet<String>()
    private val field = FocusedField(service) { blocked }
    private var inspection: Job? = null
    private var review: ReviewSession? = null
    private var selection: Selection? = null
    private var receipt: Receipt? = null

    fun focus(owner: String) {
        interrupt()
        if (owner == service.packageName || Shield.excluded(owner, emptySet())) return
        inspection = scope.launch {
            if (allowed(owner) && field.canOffer(owner)) {
                windows.offer({ begin(owner, false) }, { begin(owner, true) })
            }
        }
    }

    private suspend fun allowed(owner: String): Boolean {
        blocked = exclusions(store) ?: return false
        return !Shield.excluded(owner, blocked)
    }

    private fun begin(owner: String, quick: Boolean) {
        if (inspection?.isActive == true || review != null) return
        inspection = scope.launch {
            windows.hide()
            if (!allowed(owner)) return@launch
            val source = field.read() ?: return@launch
            if (source.identity.owner != owner || source.selected.isBlank()) return@launch
            selection = source
            val inline = quick && store.list("prefs")["quick"] != "false"
            val mode = if (inline) "fix" else ""
            val draft = Draft(source.selected, owner, mode)
            val session = ReviewSession(
                service,
                scope,
                writer,
                draft,
                this@BridgeController,
                source.editable
            )
            review = session
            session.begin(inline)
        }
    }

    override fun reveal() {
        val session = review ?: return
        if (!windows.panelVisible) {
            windows.present(service.reviewView(session.state, session::action))
        }
    }

    private suspend fun decision(source: Selection, answer: JSONObject): String {
        val current = field.read()
        val verdict = answer.getJSONObject("verdict")
        val json = JSONObject().apply {
            put("verdict", verdict.getString("kind"))
            put("panel", windows.panelVisible)
            put("editable", source.editable)
            put("translated", answer.getBoolean("translated"))
            put("known", current != null)
            put("holds", source.matches(current))
            put("ms", answer.getLong("latency_ms"))
        }
        return quickDecision(json.toString(), answer.getString("mode"))
    }

    override suspend fun commit(text: String, answer: JSONObject, quick: Boolean): Outcome {
        val source = selection ?: return Outcome.Abort
        val action = when {
            receipt != null || !allowed(source.identity.owner) -> "abort"
            quick -> decision(source, answer)
            else -> "replace"
        }
        return when (action) {
            "review" -> Outcome.Review
            "replace" -> {
                receipt = field.replace(source, text)
                if (receipt != null) Outcome.Applied else Outcome.Abort
            }
            else -> Outcome.Abort
        }
    }

    override suspend fun undo(): Boolean {
        val edit = receipt ?: return false
        return allowed(edit.before.identity.owner) && field.undo(edit)
    }

    override fun close() {
        val owner = selection?.identity?.owner
        if (owner != null) focus(owner) else interrupt()
    }

    fun interrupt() {
        field.invalidate()
        inspection?.cancel()
        review?.stop()
        selection = null
        receipt = null
        review = null
        windows.hide()
    }

    fun destroy() {
        interrupt()
        field.close()
        windows.close()
    }
}
