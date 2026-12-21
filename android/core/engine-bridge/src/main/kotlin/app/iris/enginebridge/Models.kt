package app.iris.enginebridge

import android.app.ActivityManager
import android.content.Context
import app.iris.nativecore.IrisException
import app.iris.nativecore.Progress
import app.iris.nativecore.catalog
import app.iris.nativecore.download
import app.iris.nativecore.recommend
import java.io.File
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

data class Model(val id: String, val filename: String, val bytes: Long)
enum class Transfer { Continue, Pause, Cancel }
enum class TransferResult { Verified, Paused, Cancelled, NoSpace, Corrupted, Interrupted }

fun modelDirectory(context: Context) = File(context.noBackupFilesDir, "models")

fun officialModels() = persistentListOf<Model>().builder().apply {
    val rows = JSONArray(catalog())
    repeat(rows.length()) { i ->
        val item = rows.getJSONObject(i)
        add(Model(item.getString("id"), item.getString("file"), item.getLong("size")))
    }
}.build()

val importIds = listOf("custom-gemma", "custom-qwen")

fun installedModels(context: Context): List<Model> {
    val root = modelDirectory(context)
    val pinned = officialModels().filter { File(root, it.filename).length() == it.bytes }
    val custom = importIds.mapNotNull { id ->
        val file = File(root, "$id.gguf")
        if (file.isFile && file.length() > 0) Model(id, file.name, file.length()) else null
    }
    return pinned + custom
}

fun recommendedModel(context: Context): String {
    val memory = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
    return recommend(memory.totalMem.toULong())
}

suspend fun obtain(
    context: Context,
    id: String,
    onProgress: (Long, Long) -> Transfer
): TransferResult = withContext(Dispatchers.IO) {
    val observer = object : Progress {
        override fun update(received: ULong, total: ULong): UByte =
            onProgress(received.toLong(), total.toLong()).ordinal.toUByte()
    }
    try {
        download(modelDirectory(context).absolutePath, id, observer)
        TransferResult.Verified
    } catch (error: IrisException) {
        when (error) {
            is IrisException.Paused -> TransferResult.Paused
            is IrisException.Cancelled -> TransferResult.Cancelled
            is IrisException.Integrity -> TransferResult.Corrupted
            is IrisException.NoSpace -> TransferResult.NoSpace
            else -> TransferResult.Interrupted
        }
    }
}
