package app.iris.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.iris.enginebridge.Transfer
import app.iris.enginebridge.TransferResult
import app.iris.enginebridge.obtain

private const val CHANNEL = "iris.downloads"

class ModelWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val model = inputData.getString(MODEL).orEmpty()
    private var last = -1

    override suspend fun doWork(): Result {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Model downloads", NotificationManager.IMPORTANCE_LOW)
        )
        setForeground(notification(0))
        val outcome = obtain(applicationContext, model) { current, total ->
            val percent = percentage(current, total)
            if (percent != last && !isStopped) {
                last = percent
                setProgressAsync(workDataOf(PERCENT to percent))
                setForegroundAsync(notification(percent))
            }
            if (isStopped) Transfer.Pause else Transfers.status(model)
        }
        val data = workDataOf(OUTCOME to outcome.name)
        return when (outcome) {
            TransferResult.Verified, TransferResult.Paused -> Result.success(data)
            TransferResult.Interrupted -> Result.retry()
            else -> Result.failure(data)
        }
    }

    private fun action(transfer: Transfer): PendingIntent {
        val intent = Intent(
            applicationContext,
            TransferReceiver::class.java
        ).setAction(transfer.name).putExtra(MODEL, model)
        return PendingIntent.getBroadcast(
            applicationContext,
            model.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notification(percent: Int): ForegroundInfo {
        val note = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading Iris · $model")
            .setProgress(FULL, percent, false).setOnlyAlertOnce(true).setOngoing(true)
            .addAction(
                0,
                "Pause",
                action(Transfer.Pause)
            ).addAction(0, "Cancel", action(Transfer.Cancel)).build()
        val type = if (Build.VERSION.SDK_INT >=
            Build.VERSION_CODES.Q
        ) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        return ForegroundInfo(model.hashCode(), note, type)
    }
}
