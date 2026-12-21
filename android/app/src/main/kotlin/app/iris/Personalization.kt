package app.iris

import android.content.Context
import android.content.Intent
import android.net.Uri
import app.iris.apps.PolicyChange
import app.iris.apps.Profile
import app.iris.apps.Profiles
import app.iris.enginebridge.PrivateStore
import app.iris.enginebridge.Writer
import app.iris.enginebridge.defaultTone
import app.iris.settings.Home
import app.iris.textbridge.Shield
import app.iris.tones.RuleEdit
import app.iris.tones.Rules
import app.iris.tones.Tone
import app.iris.words.Dictionary
import app.iris.words.MAX_IMPORT_BYTES
import app.iris.words.WordBook
import app.iris.words.WordEdit
import app.iris.words.validTerm
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.collections.immutable.toPersistentList
import kotlinx.collections.immutable.toPersistentMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class Personalization(
    private val context: Context,
    private val store: PrivateStore,
    private val writer: Writer
) {
    suspend fun load(): (Home) -> Home = withContext(Dispatchers.IO) {
        val book = WordBook(store.list("words"), store.list("learned"))
        val tones = store.list("tones").mapValues { (key, value) ->
            val row = JSONObject(value)
            Tone(key, row.getString("label"), row.getString("instruction"))
        }
        val rules = Rules(tones.toPersistentMap(), store.list("style"))
        val profiles = profiles()
        val update: (Home) -> Home = { it.copy(book = book, rules = rules, profiles = profiles) }
        update
    }

    private suspend fun profiles(): Profiles {
        val manager = context.packageManager
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val names = manager.queryIntentActivities(query, 0).associate {
            it.activityInfo.packageName to it.loadLabel(manager).toString()
        }
        val overrides = store.list("apps")
        val blocked = store.list("blocked").keys
        val owners = (names.keys + Shield.locked + blocked + overrides.keys) - context.packageName
        val apps = owners.map { owner ->
            val locked = Shield.excluded(owner, emptySet())
            val mode = overrides[owner] ?: defaultTone(owner)
            Profile(owner, names[owner] ?: owner, locked || owner in blocked, locked, mode)
        }.sortedBy { it.name.lowercase() }
        return Profiles(apps.toPersistentList(), writer.modes())
    }

    suspend fun policy(change: PolicyChange) {
        when (change) {
            is PolicyChange.Exclude -> {
                require(!Shield.excluded(change.owner, emptySet()))
                store.put("blocked", change.owner, if (change.blocked) "true" else null)
            }
            is PolicyChange.Start -> store.put("apps", change.owner, change.mode)
        }
    }

    suspend fun rule(edit: RuleEdit) {
        when (edit) {
            is RuleEdit.ToneChange -> {
                val tone = edit.tone
                val id = tone.id.ifEmpty { "custom-${UUID.randomUUID()}" }
                require(id.startsWith("custom-"))
                val data = JSONObject().put("label", tone.name).put("instruction", tone.instruction)
                store.put("tones", id, data.toString())
            }
            is RuleEdit.StyleChange -> {
                val id = edit.id.ifEmpty { UUID.randomUUID().toString() }
                store.put("style", id, edit.rule)
            }
            is RuleEdit.DeleteTone -> {
                store.list("apps").filterValues { it == edit.id }.keys.forEach {
                    store.put("apps", it, null)
                }
                store.put("tones", edit.id, null)
            }
        }
    }

    suspend fun word(edit: WordEdit) {
        when (edit) {
            is WordEdit.Save -> {
                require(validTerm(edit.term))
                store.put("words", edit.term, edit.exact.toString())
                if (edit.previous.isNotEmpty() && edit.previous != edit.term) {
                    store.put("words", edit.previous, null)
                }
                store.put("learned", edit.term, null)
            }
            is WordEdit.Remove -> store.put("words", edit.term, null)
            is WordEdit.Learn -> {
                if (edit.keep) store.put("words", edit.term, "false")
                store.put("learned", edit.term, null)
            }
            WordEdit.Export, WordEdit.Import -> error("Document selection required")
        }
    }

    suspend fun export(uri: Uri): String = withContext(Dispatchers.IO) {
        val terms = store.list("words")
        val bytes = Dictionary.export(terms).toByteArray()
        require(bytes.size <= MAX_IMPORT_BYTES)
        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
        "Exported ${terms.size} protected words."
    }

    suspend fun import(uri: Uri): String = withContext(Dispatchers.IO) {
        val bytes = ByteArrayOutputStream()
        checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var size = input.read(buffer)
            while (size != -1) {
                require(bytes.size() + size <= MAX_IMPORT_BYTES)
                bytes.write(buffer, 0, size)
                size = input.read(buffer)
            }
        }
        val json = bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
        val incoming = Dictionary.parse(json)
        val known = store.list("words")
        val additions = incoming.filterKeys { it !in known }
        additions.forEach { (term, flag) -> store.put("words", term, flag) }
        "Imported ${additions.size} words. Existing entries kept."
    }
}
