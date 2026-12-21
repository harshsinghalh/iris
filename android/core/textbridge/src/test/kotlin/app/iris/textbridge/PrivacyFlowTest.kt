package app.iris.textbridge

import android.text.InputType
import app.cash.turbine.test
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PrivacyFlowTest {
    @Test fun passwordAndBlocklistChangesTakeEffectImmediately() = runBlocking {
        val owner = "org.editor"
        val plain = InputType.TYPE_CLASS_TEXT
        val secret = plain or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val fields = flow {
            emit(Shield.sensitive(plain, false, "Message"))
            emit(Shield.sensitive(secret, false, "Message"))
            emit(Shield.sensitive(plain, true, "Message"))
            emit(Shield.sensitive(plain, false, "smsOTPCode"))
            emit(Shield.excluded(owner, setOf(owner.uppercase())))
            emit(Shield.excluded(owner, emptySet()))
            Shield.locked.forEach { emit(Shield.excluded(it, emptySet())) }
        }
        fields.test {
            assertFalse(awaitItem())
            assertTrue(awaitItem())
            assertTrue(awaitItem())
            assertTrue(awaitItem())
            assertTrue(awaitItem())
            assertFalse(awaitItem())
            repeat(Shield.locked.size) { assertTrue(awaitItem()) }
            awaitComplete()
        }
    }
}
