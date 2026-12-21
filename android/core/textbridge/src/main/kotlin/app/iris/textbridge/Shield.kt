package app.iris.textbridge

import android.text.InputType
import java.util.Locale
import kotlinx.collections.immutable.persistentSetOf

private val credentials = Regex(
    "password|passphrase|passcode|passwd|one.?time|verification.?code|security.?code|" +
        "auth.?code|otp|\\bpin(code)?\\b|pin_field|credit.?card|debit.?card|card.?number|" +
        "cvv|cvc|cc.?num|bank.?account|routing.?number|card.?expir|totp|sms.?code|" +
        "पासवर्ड|ओटीपी|पिन|contraseña|mot de passe|パスワード|密码",
    RegexOption.IGNORE_CASE
)

object Shield {
    val locked = persistentSetOf(
        "com.x8bit.bitwarden", "com.bitwarden.authenticator", "com.agilebits.onepassword",
        "com.onepassword.android", "com.onepassword.android.beta", "com.kunzisoft.keepass.free",
        "com.kunzisoft.keepass.libre", "com.kunzisoft.keepass.pro", "com.android.keepass",
        "proton.android.pass", "com.protonvpn.android", "com.dashlane", "com.nordpass.android",
        "com.google.android.apps.passwordmanager", "com.google.android.gms",
        "com.google.android.apps.authenticator2", "com.azure.authenticator", "com.authy.authy",
        "com.beemdevelopment.aegis", "com.duosecurity.duomobile", "com.lastpass.lpandroid",
        "com.android.settings", "com.google.android.apps.nbu.paisa.user", "com.phonepe.app",
        "net.one97.paytm", "com.sbi.lotusintouch", "com.snapwork.hdfc",
        "com.csam.icici.bank.imobile", "com.axis.mobile"
    )
    private val privateApp = Regex("authenticator|password|keepass|banking|mobilebank|[.]bank[.]")

    fun excluded(owner: String, blocked: Set<String>): Boolean {
        val name = owner.lowercase(Locale.ROOT)
        return name.isBlank() || name in locked || blocked.any { name.equals(it, true) } ||
            privateApp.containsMatchIn(name)
    }

    fun sensitive(input: Int, password: Boolean, hints: String): Boolean {
        val variation = input and InputType.TYPE_MASK_VARIATION
        val hidden = when (input and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT ->
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
        return password || hidden || credentials.containsMatchIn(hints)
    }
}
