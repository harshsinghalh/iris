package app.iris.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class DictionaryTest {
    @Test fun exactCaseAndUnicodeSurviveRoundTrip() {
        val terms = mapOf("Harsh" to "true", "हिन्दी" to "false", "SKU-42" to "true")
        assertEquals(terms, Dictionary.parse(Dictionary.export(terms)))
    }

    @Test fun invalidNamesAndConflictsAreRejected() {
        assertFalse(validTerm(" \n"))
        assertFalse(validTerm("a".repeat(1025)))
        val entry = """{"text":"Iris","exact":false}"""
        val duplicate = """{"version":1,"words":[$entry,$entry]}"""
        assertThrows(IllegalArgumentException::class.java) { Dictionary.parse(duplicate) }
        val future = """{"version":2,"words":[$entry]}"""
        assertThrows(IllegalArgumentException::class.java) { Dictionary.parse(future) }
    }
}
