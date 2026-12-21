package app.iris.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.iris.enginebridge.Transfer
import java.util.concurrent.ConcurrentHashMap

const val MODEL = "model"
const val PERCENT = "percent"
const val OUTCOME = "result"

object Transfers {
    private val operations = ConcurrentHashMap<String, Transfer>()

    fun name(id: String) = "iris.model.$id"

    fun start(context: Context, id: String) {
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build()
        val work = OneTimeWorkRequestBuilder<ModelWorker>()
            .setConstraints(constraints).setInputData(workDataOf(MODEL to id)).build()
        operations.remove(id)
        WorkManager.getInstance(context).enqueueUniqueWork(name(id), ExistingWorkPolicy.KEEP, work)
    }

    fun control(id: String, action: Transfer) {
        operations[id] = action
    }

    internal fun status(id: String): Transfer = operations[id] ?: Transfer.Continue
}

class TransferReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(MODEL) ?: return
        val action = Transfer.entries.firstOrNull { it.name == intent.action } ?: return
        Transfers.control(id, action)
    }
}

internal fun percentage(current: Long, total: Long): Int =
    if (total > 0) ((current.coerceIn(0, total) * FULL) / total).toInt() else 0

internal const val FULL = 100
