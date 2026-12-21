package app.iris.overlay

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import app.iris.nativecore.IrisException
import java.io.IOException
import java.security.GeneralSecurityException
import kotlinx.coroutines.CancellationException
import org.json.JSONException

internal suspend fun guarded(failure: (String) -> Unit, block: suspend () -> Unit) {
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: IllegalStateException) {
        failure("Check your model in Iris and try again.")
    } catch (_: IrisException) {
        failure("Iris could not verify this edit. The original is unchanged.")
    } catch (_: GeneralSecurityException) {
        failure("Unlock the device to access your Iris settings.")
    } catch (_: IOException) {
        failure("Iris could not read local storage.")
    } catch (_: JSONException) {
        failure("Invalid response. Nothing was replaced.")
    } catch (_: SecurityException) {
        failure("Android blocked access to this action.")
    }
}

internal fun Context.copyPrivate(text: String) {
    val clip = ClipData.newPlainText("Iris", text)
    clip.description.extras = PersistableBundle().apply {
        putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
    }
    getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}
