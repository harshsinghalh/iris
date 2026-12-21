package app.iris.enginebridge

import android.content.Context
import java.io.File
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

    private suspend fun activate(settings: Map<String, String>) {
        val root = modelDirectory(context)
        val selected = settings["model"] ?: recommendedModel(context)
        val available = officialModels().filter { File(root, it.filename).length() == it.bytes }
        val model = available.firstOrNull { it.id == selected } ?: available.firstOrNull()
        checkNotNull(model) { "Download an Iris model first" }
        engine.idleMinutes = settings["idle"]?.toIntOrNull() ?: DEFAULT_IDLE
        if (engine.state.value != model.id) engine.load(model, settings["vulkan"].toBoolean())
    }

    fun rewrite(draft: Draft, server: Server? = null): Flow<Event> = flow {
        if (server == null) activate(store.list("prefs"))
        emitAll(engine.check(input(draft), server))
    }.flowOn(Dispatchers.IO)

    fun cancel() = engine.cancel()
}

private const val DEFAULT_IDLE = 30
