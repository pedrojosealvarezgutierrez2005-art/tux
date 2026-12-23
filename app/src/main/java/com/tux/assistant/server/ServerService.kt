package com.tux.assistant.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.tux.assistant.TuxApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ServerService : Service() {

    companion object {
        private const val CHANNEL = "tux_server"
        private const val ID = 41
    }

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Servidor de Tux", NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    private var scope: CoroutineScope? = null
    private var watch: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as TuxApp
        if (!app.server.start()) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(ID, aviso(app.server.publica.value))
        if (watch == null) {
            val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
            scope = newScope
            watch = newScope.launch {
                app.server.publica.collect { url ->
                    getSystemService(NotificationManager::class.java)?.notify(ID, aviso(url))
                }
            }
        }
        return START_STICKY
    }

    private fun aviso(publica: String?): Notification {
        val ip = TuxServer.localIp() ?: "tu red local"
        return Notification.Builder(this, CHANNEL)
            .setContentTitle(if (publica != null) "Tux en internet" else "Tux en tu red local")
            .setContentText(publica ?: "Abre http://$ip:8765 desde otro dispositivo")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        watch?.cancel()
        watch = null
        scope = null
        (application as TuxApp).server.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
