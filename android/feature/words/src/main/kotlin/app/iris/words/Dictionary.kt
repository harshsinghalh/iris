package app.iris.words

import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import org.json.JSONArray
import org.json.JSONObject

private const val MAX_NAME = 1024
private const val MAX_ENTRIES = 10000
const val MAX_IMPORT_BYTES = 4 * 1024 * 1024

fun validTerm(value: String): Boolean = value.isNotBlank() &&
    value.none { it.isISOControl() } && value.toByteArray().size <= MAX_NAME

object Dictionary {
    fun export(terms: Map<String, String>): String {
        val rows = JSONArray()
        terms.toSortedMap().forEach { (name, exact) ->
            rows.put(JSONObject().put("text", name).put("exact", exact.toBooleanStrict()))
        }
        return JSONObject().put("version", 1).put("words", rows).toString(2)
    }

    fun parse(contents: String): PersistentMap<String, String> {
        require(contents.toByteArray().size <= MAX_IMPORT_BYTES)
        val root = JSONObject(contents)
        require(root.getInt("version") == 1)
        val rows = root.getJSONArray("words")
        require(rows.length() <= MAX_ENTRIES)
        val terms = persistentMapOf<String, String>().builder()
        repeat(rows.length()) { i ->
            val row = rows.getJSONObject(i)
            val name = (row.get("text") as? String)?.trim().orEmpty()
            require(validTerm(name) && name !in terms && row.get("exact") is Boolean)
            terms[name] = row.getBoolean("exact").toString()
        }
        return terms.build()
    }
}
