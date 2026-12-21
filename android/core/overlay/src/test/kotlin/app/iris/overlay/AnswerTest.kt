package app.iris.overlay

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AnswerTest {
    private fun response(row: JSONObject): JSONObject {
        val segments = row.getJSONArray("segments")
        var id = 0
        var previous = ""
        val parts = JSONArray()
        repeat(segments.length()) { i ->
            val pair = segments.getJSONArray(i)
            val kind = pair.getString(0)
            if (kind == "removed" || (kind == "added" && previous != "removed")) id++
            val group = if (kind == "same") 0 else id
            parts.put(JSONObject().put("kind", kind).put("hunk", group).put("text", pair[1]))
            previous = kind
        }
        val verdict = JSONObject().put("text", row.getString("text")).put("segments", parts)
        return JSONObject().put("original", row.getString("a")).put("verdict", verdict)
    }

    @Test fun everyDesktopDiffReconstructsBothSides() {
        val path = checkNotNull(System.getProperty("iris.diff.fixtures"))
        val rows = JSONArray(File(path).readText())
        assertEquals(20, rows.length())
        repeat(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            val edits = parseChanges(response(row))
            assertEquals(row.getString("text"), edits.selected())
            val reverted = edits.parts.fold(edits) { current, item -> current.toggle(item.id) }
            assertEquals(row.getString("a"), reverted.selected())
            edits.parts.forEach { assertEquals(edits, edits.toggle(it.id).toggle(it.id)) }
        }
    }

    @Test fun inconsistentAnswerCannotBeApplied() {
        val malformed = JSONObject().put("original", "before").put(
            "verdict",
            JSONObject().put("text", "after").put("segments", JSONArray())
        )
        assertThrows(IllegalStateException::class.java) { parseChanges(malformed) }
    }
}
