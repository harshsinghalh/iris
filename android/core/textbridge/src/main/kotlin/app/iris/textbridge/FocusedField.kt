package app.iris.textbridge

import android.accessibilityservice.AccessibilityService
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import java.io.Closeable
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_FIELD = 24000

internal fun AccessibilityNodeInfo.privateField(): Boolean {
    val sensitive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        isAccessibilityDataSensitive
    val hints = buildList {
        add(hintText)
        add(viewIdResourceName)
        add(contentDescription)
        extras.keySet().filter { it.contains("hint", ignoreCase = true) }.forEach {
            add(extras.getCharSequence(it))
            addAll(extras.getStringArray(it).orEmpty())
        }
    }
    return sensitive || Shield.sensitive(inputType, isPassword, hints.filterNotNull().joinToString())
}

// Android 13 removed node pooling. Prior releases require explicit recycling.
@Suppress("DEPRECATION")
private fun AccessibilityNodeInfo.releaseNode() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) recycle()
}

internal fun AccessibilityNodeInfo.snapshot(revision: Long, blocked: Set<String>): Selection? {
    val owner = packageName?.toString().orEmpty()
    val allowed = isFocused && isEnabled && isVisibleToUser && !isShowingHintText
    if (!allowed || Shield.excluded(owner, blocked) || privateField()) return null
    val field = text?.toString().orEmpty()
    val id = Identity(owner, windowId, hashCode(), viewIdResourceName, revision)
    val start = textSelectionStart
    val end = textSelectionEnd
    val valid = start >= 0 && end >= start && end <= field.length
    return if (field.isBlank() || field.length > MAX_FIELD) null else {
        Selection(id, field, start, end, isEditable && valid)
    }
}

private fun AccessibilityNodeInfo.setRange(start: Int, end: Int) {
    val args = Bundle().apply {
        putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
        putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
    }
    performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
}

private fun AccessibilityNodeInfo.overwrite(desired: Selection): Boolean {
    val args = Bundle().apply {
        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, desired.text)
    }
    val result = performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    if (result && desired.start >= 0 && desired.end >= desired.start) {
        setRange(desired.start, desired.end)
    }
    return result
}

class FocusedField(
    private val service: AccessibilityService,
    private val blocked: () -> Set<String>
) : Closeable {
    private val deadline = Deadline()
    private val generation = AtomicLong()
    private val clipboard by lazy {
        ClipboardLease(service.getSystemService(ClipboardManager::class.java))
    }

    fun invalidate() {
        generation.incrementAndGet()
    }

    private suspend fun <T> focused(action: (AccessibilityNodeInfo, Selection) -> T?): T? {
        val rev = generation.get()
        val expires = SystemClock.elapsedRealtime() + IPC_BUDGET_MS
        return deadline.read {
            val root = service.rootInActiveWindow ?: return@read null
            val node = try {
                root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            } finally {
                root.releaseNode()
            } ?: return@read null
            try {
                if (!node.refresh()) return@read null
                val captured = node.snapshot(rev, blocked()) ?: return@read null
                if (generation.get() == rev && SystemClock.elapsedRealtime() < expires) {
                    action(node, captured)
                } else {
                    null
                }
            } finally {
                node.releaseNode()
            }
        }
    }

    suspend fun read(): Selection? = focused { _, selection -> selection }

    suspend fun replace(source: Selection, value: String): Receipt? {
        val target = source.apply(value)
        val result = focused { node, current ->
            if (source.matches(current)) node.overwrite(target) else null
        } ?: return null
        val written = result || (source.hasRange && paste(source, value))
        return if (written) Receipt(source, target) else null
    }

    private suspend fun paste(source: Selection, value: String): Boolean = withContext(Dispatchers.IO) {
        try {
            clipboard.paste(value) {
                focused { node, current ->
                    source.matches(current) && node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                } == true
            }
        } catch (_: SecurityException) {
            false
        }
    }

    suspend fun undo(receipt: Receipt): Boolean = focused { node, current ->
        receipt.after.matches(current) && node.overwrite(receipt.before)
    } == true

    override fun close() {
        invalidate()
        deadline.close()
    }
}
