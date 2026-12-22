package dev.school.warpproxy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.amnezia.awg.backend.GoBackend
import org.amnezia.awg.backend.Tunnel
import org.amnezia.awg.config.Config

class ProxyService : Service() {
    companion object {
        const val ACTION_START = "dev.school.warpproxy.START"
        const val ACTION_STOP = "dev.school.warpproxy.STOP"
        private const val CHANNEL = "awg-vpn"
        private const val NOTIF_ID = 1
        private const val TAG = "AwgProxyService"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private lateinit var store: SecureStore
    private var backend: GoBackend? = null

    override fun onCreate() {
        super.onCreate()
        store = SecureStore(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "AWG 3.1 VPN", NotificationManager.IMPORTANCE_LOW),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTunnel(startId)
            return START_NOT_STICKY
        }

        ServiceCompat.startForeground(
            this,
            NOTIF_ID,
            notification("Запуск AWG…"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        job?.cancel()
        job = scope.launch { runTunnel() }
        return START_STICKY
    }

    private suspend fun runTunnel() {
        ProxyState.status.value = Status.Starting
        try {
            val rawConfig = store.loadConfig() ?: error("AWG-конфигурация не импортирована.")
            val config = withContext(Dispatchers.IO) {
                Config.parse(rawConfig.inputStream())
            }
            withContext(Dispatchers.IO) {
                backend().setState(AwgTunnel, Tunnel.State.UP, config)
            }
            ProxyState.status.value = Status.Running
            ProxyState.addLog("AWG 3.1 VPN активен.")
            notify("AWG 3.1 · VPN подключён")
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ProxyState.status.value = Status.Error(e.message ?: e.toString())
            ProxyState.addLog("Ошибка: ${e.message ?: e}")
            stopBackend()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun stopTunnel(startId: Int) {
        job?.cancel()
        job = null
        scope.launch {
            stopBackend()
            ProxyState.status.value = Status.Stopped
            withContext(Dispatchers.Main) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }
    }

    private suspend fun stopBackend() {
        val activeBackend = backend ?: return
        try {
            withContext(Dispatchers.IO) {
                activeBackend.setState(AwgTunnel, Tunnel.State.DOWN, null)
            }
        } catch (e: Exception) {
            ProxyState.addLog("Ошибка остановки AWG: ${e.message ?: e}")
            Log.e(TAG, "Failed to stop AWG tunnel", e)
        }
    }

    private fun backend(): GoBackend =
        backend ?: GoBackend(this).also { backend = it }

    private fun notification(text: String): Notification {
        val stop = PendingIntent.getService(
            this,
            0,
            Intent(this, ProxyService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("AWG 3.1 VPN")
            .setContentText(text)
            .setContentIntent(open)
            .addAction(0, "Стоп", stop)
            .setOngoing(true)
            .build()
    }

    private fun notify(text: String) =
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification(text))

    override fun onDestroy() {
        job?.cancel()
        backend?.let { activeBackend ->
            try {
                activeBackend.setState(AwgTunnel, Tunnel.State.DOWN, null)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to stop AWG tunnel during service destruction", e)
            }
        }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

private object AwgTunnel : Tunnel {
    override fun getName() = "burdproxy"

    override fun onStateChange(newState: Tunnel.State) {
        if (newState == Tunnel.State.DOWN && ProxyState.status.value is Status.Running) {
            ProxyState.status.value = Status.Stopped
        }
    }
}
