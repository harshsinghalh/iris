package app.iris

import android.content.Context
import android.os.Build
import android.os.Debug
import android.text.format.Formatter
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.iris.enginebridge.IrisEngine
import app.iris.enginebridge.Model
import app.iris.enginebridge.PrivateStore
import app.iris.enginebridge.Transfer
import app.iris.enginebridge.importIds
import app.iris.enginebridge.installedModels
import app.iris.enginebridge.modelDirectory
import app.iris.enginebridge.officialModels
import app.iris.enginebridge.recommendedModel
import app.iris.models.Command
import app.iris.models.ModelAction
import app.iris.models.ModelItem
import app.iris.models.Shelf
import app.iris.settings.Home
import app.iris.work.OUTCOME
import app.iris.work.PERCENT
import app.iris.work.Transfers
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val MEMORY_INTERVAL = 2500L
private const val KIB = 1024L
private const val DEFAULT_IDLE = 30

private fun Model.display() = when (id) {
    "tiny" -> "Tiny · Qwen 0.8B"
    "fast" -> "Fast · Qwen 2B"
    "lighter" -> "Lighter · Gemma E2B"
    "best" -> "Best quality · Gemma E4B"
    "custom-gemma" -> "Imported · Gemma"
    else -> "Imported · Qwen"
}

private fun Model.marker() = "${Build.FINGERPRINT}|$id|$bytes"

class ModelController(
    private val context: Context,
    private val store: PrivateStore,
    private val engine: IrisEngine,
    private val state: MutableStateFlow<Home>
) {
    private val work = WorkManager.getInstance(context)
    private val jobs = ConcurrentHashMap<String, WorkInfo>()
    private val gate = Mutex()

    fun observe(scope: CoroutineScope, refresh: () -> Unit) {
        scope.launch(Dispatchers.IO) {
            officialModels().forEach { model ->
                launch {
                    work.getWorkInfosForUniqueWorkFlow(Transfers.name(model.id)).collect { rows ->
                        val latest = rows.firstOrNull { !it.state.isFinished } ?: rows.firstOrNull()
                        if (latest != null) jobs[model.id] = latest else jobs.remove(model.id)
                        refresh()
                    }
                }
            }
        }
        scope.launch(Dispatchers.IO) {
            while (isActive) {
                val memory = Formatter.formatFileSize(context, Debug.getPss() * KIB)
                state.update {
                    it.copy(shelf = it.shelf.copy(footprint = "App memory · $memory PSS"))
                }
                delay(MEMORY_INTERVAL)
            }
        }
        scope.launch {
            engine.state.collect { name ->
                state.update { it.copy(shelf = it.shelf.copy(loaded = name)) }
            }
        }
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        gate.withLock {
            val prefs = store.list("prefs")
            val ready = installedModels(context)
            val recommended = recommendedModel(context)
            val chosen = ready.firstOrNull { it.id == prefs["model"] } ?: ready.firstOrNull {
                it.id == recommended
            } ?: ready.firstOrNull()
            val catalog = officialModels() + ready.filter { it.id in importIds }
            val items = catalog.map { item(it, it in ready, it.id == recommended) }
            val space = Formatter.formatFileSize(context, context.noBackupFilesDir.usableSpace)
            state.update {
                val shelf = it.shelf.copy(
                    models = items.toPersistentList(),
                    selected = chosen?.id.orEmpty(),
                    usable = space,
                    idle = prefs["idle"]?.toIntOrNull() ?: DEFAULT_IDLE,
                    eco = prefs["eco"].toBoolean(),
                    gpu = chosen != null && chosen.marker() == prefs["gpuProbe"]
                )
                it.copy(shelf = shelf)
            }
        }
    }

    private fun item(model: Model, installed: Boolean, recommended: Boolean): ModelItem {
        val job = jobs[model.id]
        val active = job != null && !job.state.isFinished
        val progress = if (active) job?.progress?.getInt(PERCENT, 0) else null
        val partial = File(modelDirectory(context), model.filename + ".part").isFile
        val status = when {
            active && job?.state == WorkInfo.State.RUNNING -> "Downloading · $progress%"
            active -> "Waiting for network, battery and space"
            installed -> "On device"
            else -> job?.outputData?.getString(OUTCOME).orEmpty()
        }
        return ModelItem(
            model.id,
            model.display(),
            Formatter.formatFileSize(context, model.bytes),
            installed,
            progress,
            status,
            recommended,
            partial
        )
    }

    suspend fun command(action: ModelAction) {
        val id = action.id
        when (action.command) {
            Command.Download -> Transfers.start(context, id)
            Command.Pause, Command.Cancel -> control(id, action.command == Command.Cancel)
            Command.Release -> engine.evict()
            Command.Select -> select(id)
            Command.Delete -> remove(id)
            Command.Probe -> probe(id)
            Command.Cpu -> {
                store.put("prefs", "gpuProbe", null)
                engine.evict()
            }
            Command.Import -> error("Choose a model document first")
        }
        refresh()
    }

    private suspend fun control(id: String, cancel: Boolean) = withContext(Dispatchers.IO) {
        if (jobs[id]?.state == WorkInfo.State.RUNNING) {
            Transfers.control(id, if (cancel) Transfer.Cancel else Transfer.Pause)
        } else {
            work.cancelUniqueWork(Transfers.name(id)).result.get()
            val file = officialModels().first { it.id == id }.filename
            if (cancel) File(modelDirectory(context), "$file.part").delete()
        }
    }

    suspend fun select(id: String) {
        engine.evict()
        store.put("prefs", "gpuProbe", null)
        store.put("prefs", "model", id)
    }

    private suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        if (id in importIds) {
            if (engine.state.value == id) engine.evict()
            check(File(modelDirectory(context), "$id.gguf").delete())
        } else {
            engine.delete(id)
        }
        if (store.list("prefs")["model"] == id) store.put("prefs", "model", null)
    }

    private suspend fun probe(id: String) {
        if (state.value.shelf.checking) return
        val model = withContext(Dispatchers.IO) { installedModels(context).first { it.id == id } }
        state.update { it.copy(shelf = it.shelf.copy(checking = true)) }
        try {
            store.put("prefs", "gpuProbe", null)
            engine.evict()
            val success = context.probeGpu(id)
            if (success) store.put("prefs", "gpuProbe", model.marker())
            val note = if (success) "Vulkan probe passed." else "GPU check failed. Using CPU."
            state.update { it.copy(notice = note) }
        } finally {
            state.update { it.copy(shelf = it.shelf.copy(checking = false)) }
        }
    }
}
