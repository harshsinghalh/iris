package app.iris.textbridge

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val RESTORE_DELAY = 120L

class ClipboardLease(private val clipboard: ClipboardManager) {
    private val gate = Mutex()

    suspend fun paste(value: String, commit: suspend () -> Boolean): Boolean = gate.withLock {
        val previous = clipboard.primaryClip
        // A background reader cannot distinguish an empty clipboard from one hidden by Android.
        val restricted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        if (previous == null && (restricted || clipboard.hasPrimaryClip())) return@withLock false
        val label = UUID.randomUUID().toString()
        val clip = ClipData.newPlainText(label, value)
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
        clipboard.setPrimaryClip(clip)
        try {
            owns(label, value) && commit()
        } finally {
            withContext(NonCancellable) {
                delay(RESTORE_DELAY)
                if (owns(label, value)) {
                    if (previous == null) {
                        clipboard.clearPrimaryClip()
                    } else {
                        clipboard.setPrimaryClip(previous)
                    }
                }
            }
        }
    }

    private fun owns(label: String, text: String): Boolean {
        val current = clipboard.primaryClip ?: return false
        return current.description.label == label && current.itemCount == 1 &&
            current.getItemAt(0).text?.toString() == text
    }
}
