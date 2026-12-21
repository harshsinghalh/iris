package app.iris

import android.app.Application
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.RemoteException
import app.iris.enginebridge.installedModels
import app.iris.nativecore.IrisException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TIMEOUT_MS = 120000L

class GpuCanary : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val messenger = Messenger(
        Handler(Looper.getMainLooper()) { request ->
            val destination = request.replyTo
            val id = request.data.getString("model")
            scope.launch {
                val success = probe(id)
                val response = Message.obtain().apply { arg1 = if (success) 1 else 0 }
                try {
                    destination.send(response)
                } catch (_: RemoteException) {
                    stopSelf()
                }
            }
            true
        }
    )

    private suspend fun probe(id: String?): Boolean {
        val engine = dependencies().engine()
        return try {
            val model = installedModels(this).firstOrNull { it.id == id }
            model != null && engine.load(model, true) && engine.selfTest()
        } catch (_: IrisException) {
            false
        } finally {
            engine.evict()
        }
    }

    override fun onBind(intent: Intent): IBinder = messenger.binder

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
        // A hung driver can outlive coroutine cancellation. Retire the dedicated probe process.
        if (Application.getProcessName() ==
            "$packageName:probe"
        ) {
            Process.killProcess(Process.myPid())
        }
    }
}

private class ProbeConnection(private val id: String) : ServiceConnection {
    val result = CompletableDeferred<Boolean>()
    private val receiver = Messenger(
        Handler(Looper.getMainLooper()) {
            result.complete(it.arg1 == 1)
            true
        }
    )

    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
        val request = Message.obtain().apply {
            data = Bundle().apply { putString("model", id) }
            replyTo = receiver
        }
        try {
            Messenger(binder).send(request)
        } catch (_: RemoteException) {
            result.complete(false)
        }
    }

    override fun onServiceDisconnected(name: ComponentName) {
        result.complete(false)
    }

    override fun onBindingDied(name: ComponentName) {
        result.complete(false)
    }

    override fun onNullBinding(name: ComponentName) {
        result.complete(false)
    }
}

suspend fun Context.probeGpu(id: String): Boolean {
    val connection = ProbeConnection(id)
    val intent = Intent(this, GpuCanary::class.java)
    if (!bindService(intent, connection, Context.BIND_AUTO_CREATE)) return false
    return try {
        withTimeoutOrNull(TIMEOUT_MS) { connection.result.await() } == true
    } finally {
        unbindService(connection)
    }
}
