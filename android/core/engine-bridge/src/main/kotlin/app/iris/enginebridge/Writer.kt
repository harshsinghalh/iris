package app.iris.enginebridge

import android.content.Context
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.toPersistentMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class Draft(val text: String, val owner: String, val mode: String, val retry: Boolean = false)

fun defaultTone(owner: String): String = when (owner) {
    "com.whatsapp", "org.telegram.messenger", "com.Slack" -> "friendly"
    "com.google.android.gm", "com.microsoft.office.outlook", "com.linkedin.android" ->
        "professional"
    else -> "fix"
}

private fun protectedTerms(words: Map<String, String>): JSONArray {
    val array = JSONArray()
    words.forEach { (term, exact) ->
        array.put(JSONObject().put("text", term).put("exact", exact.toBoolean()))
    }
    return array
}

class Writer(
    private val context: Context,
    private val engine: IrisEngine,
    private val store: PrivateStore
) {
    suspend fun theme(): String? = store.list("prefs")["theme"]

    suspend fun startingTone(owner: String) = store.list("apps")[owner] ?: defaultTone(owner)

    suspend fun modes(): PersistentMap<String, String> = withContext(Dispatchers.IO) {
        val result = linkedMapOf("fix" to "Fix")
        val defaults = JSONArray(toneCatalog())
        repeat(defaults.length()) { index ->
            val mode = defaults.getJSONObject(index)
            result[mode.getString("id")] = mode.getString("label")
        }
        store.list("tones").forEach { (id, json) ->
            result[id] = JSONObject(json).getString("label")
        }
        result.toPersistentMap()
    }

    private suspend fun input(draft: Draft): String {
        val custom = store.list("tones")[draft.mode]
        return JSONObject().apply {
            put("text", draft.text)
            put("mode", draft.mode)
            put("terms", protectedTerms(store.list("words")))
            put("styles", JSONArray(store.list("style").values))
            put("retry", draft.retry)
            if (custom != null) put("custom", JSONObject(custom).put("id", draft.mode))
        }.toString()
    }

    suspend fun prepare() = withContext(Dispatchers.IO) {
        val settings = store.list("prefs")
        val selected = settings["model"] ?: recommendedModel(context)
        val available = installedModels(context)
        val model = available.firstOrNull { it.id == selected }
            ?: available.firstOrNull { it.id == recommendedModel(context) }
            ?: available.firstOrNull()
        checkNotNull(model) { "Download an Iris model first" }
        engine.idleMinutes = settings["idle"]?.toIntOrNull() ?: DEFAULT_IDLE
        engine.workers.economy(settings["eco"].toBoolean())
        if (engine.state.value != model.id) {
            val probe = "${android.os.Build.FINGERPRINT}|${model.id}|${model.bytes}"
            val enabled = probe == settings["gpuProbe"]
            if (!engine.load(model, enabled) && enabled) store.put("prefs", "gpuProbe", null)
        }
    }

    fun rewrite(draft: Draft, server: Server? = null): Flow<Event> = flow {
        if (server == null) prepare()
        emitAll(engine.check(input(draft), server))
    }.flowOn(Dispatchers.IO)

    suspend fun remember(words: List<String>) {
        if (words.isEmpty()) return
        val protected = store.list("words")
        words.distinct().filter { it.isNotBlank() && it !in protected }.forEach {
            if (it.toByteArray().size <= MAX_TERM_BYTES) store.put("learned", it, "true")
        }
    }

    fun cancel() = engine.cancel()
}

private const val MAX_TERM_BYTES = 1024
private const val DEFAULT_IDLE = 30
