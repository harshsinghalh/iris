package app.iris.textbridge

import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class ShieldTest {
    @Test fun passwordFlags() {
        val node = AccessibilityNodeInfo()
        node.isPassword = true
        assertTrue(node.privateField())
        listOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        ).forEach {
            val input = InputType.TYPE_CLASS_TEXT or it or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            assertTrue(Shield.sensitive(input, false, ""))
        }
        val number = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        assertTrue(Shield.sensitive(number, false, ""))
    }

    @Test fun platformHints() {
        val node = AccessibilityNodeInfo()
        node.extras.putStringArray("autofillHints", arrayOf("creditCardNumber"))
        assertTrue(node.privateField())
        node.extras.clear()
        node.hintText = "one-time code"
        assertTrue(node.privateField())
    }

    @Test
    @Config(sdk = [35])
    fun markedSensitiveIsBlockedEvenWithNeutralLabels() {
        val node = AccessibilityNodeInfo()
        node.hintText = "Message"
        node.isAccessibilityDataSensitive = true
        assertTrue(node.privateField())
    }

    @Test fun credentialsAndApps() {
        listOf("smsOTPCode", "creditCardNumber", "newPassword", "TOTP", "CVV").forEach {
            assertTrue(Shield.sensitive(InputType.TYPE_CLASS_TEXT, false, it))
        }
        assertFalse(Shield.sensitive(InputType.TYPE_CLASS_TEXT, false, "Write a message"))
        Shield.locked.forEach { assertTrue(Shield.excluded(it, emptySet())) }
        assertTrue(Shield.excluded("org.secret", setOf("org.secret")))
    }
}
