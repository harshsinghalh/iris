package app.iris.textbridge

import android.content.Intent
import app.iris.enginebridge.PrivateStore
import app.iris.nativecore.IrisException
import java.io.IOException
import java.security.GeneralSecurityException

private const val MAX_SELECTION = 24000

data class Request(val text: String, val editable: Boolean)

fun incoming(intent: Intent, shared: Boolean): Request? {
    val action = if (shared) Intent.ACTION_SEND else Intent.ACTION_PROCESS_TEXT
    if (intent.action != action || intent.type != "text/plain") return null
    val key = if (shared) Intent.EXTRA_TEXT else Intent.EXTRA_PROCESS_TEXT
    val source = intent.getCharSequenceExtra(key)
    val editable = !shared && !intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
    return source?.takeIf { it.length <= MAX_SELECTION && it.isNotBlank() }
        ?.let { Request(it.toString(), editable) }
}

suspend fun exclusions(store: PrivateStore): Set<String>? = try {
    store.list("blocked").keys
} catch (_: GeneralSecurityException) {
    null
} catch (_: IOException) {
    null
} catch (_: IllegalStateException) {
    null
} catch (_: IrisException) {
    null
}
