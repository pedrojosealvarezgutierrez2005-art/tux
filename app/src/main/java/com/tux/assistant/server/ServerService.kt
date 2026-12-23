package com.tux.assistant.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.tux.assistant.TuxApp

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

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as TuxApp
        if (!app.server.start()) {
            stopSelf()
            return START_NOT_STICKY
        }
        val ip = TuxServer.localIp() ?: "tu red local"
        val publica = app.server.publica.value
        val notification: Notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("Tux está en línea")
            .setContentText(publica ?: "Abre http://$ip:8765 desde otro dispositivo")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setOngoing(true)
            .build()
        startForeground(ID, notification)
        return START_STICKY
    }

    override fun onDestroy() {
        (application as TuxApp).server.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
