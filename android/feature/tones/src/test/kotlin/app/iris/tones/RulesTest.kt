package app.iris.tones

import kotlinx.collections.immutable.persistentMapOf
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    @Test fun namesMayBeEditedButNeverDuplicated() {
        val tone = Tone("custom-1", "Diplomatic", "Use plain language")
        val saved = Rules(persistentMapOf(tone.id to tone))
        assertTrue(validTone(tone.copy(instruction = "Be polite"), saved))
        assertFalse(validTone(tone.copy(id = "", name = "DIPLOMATIC"), saved))
        assertFalse(validTone(tone.copy(instruction = " "), saved))
    }
}
