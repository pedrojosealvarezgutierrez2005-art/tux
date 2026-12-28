package com.tux.assistant.lock

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat

/**
 * Keeps Tux in memory and shows the lock screen of Tux when the phone wakes.
 * It also asks Android to start it again every 15 minutes, so the phone makers
 * that kill apps cannot stop it for long.
 */
class GuardService : Service() {

    private val alDespertar = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_ON && Guardia.bloqueo(this@GuardService)) {
                abrirBloqueo()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        crearCanal()
        startForeground(ID, notificacion())
        runCatching {
            registerReceiver(alDespertar, IntentFilter(Intent.ACTION_SCREEN_ON))
        }
        programarReinicio()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Guardia.activo(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        programarReinicio()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        programarReinicio()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(alDespertar) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun abrirBloqueo() {
        // Android only lets the app open a screen from the back with this grant.
        if (!Settings.canDrawOverlays(this)) return
        runCatching {
            startActivity(
                Intent(this, LockActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        }
    }

    private fun programarReinicio() {
        val alarma = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(this, GuardService::class.java)
        val pendiente = PendingIntent.getService(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            alarma.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME,
                android.os.SystemClock.elapsedRealtime() + 15 * 60_000L,
                15 * 60_000L,
                pendiente,
            )
        }
    }

    private fun crearCanal() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val canal = NotificationChannel(
            CANAL,
            "Tux en marcha",
            NotificationManager.IMPORTANCE_LOW,
        ).apply { description = "Mantiene el asistente despierto." }
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(canal)
    }

    private fun notificacion(): Notification {
        val abrir = PendingIntent.getActivity(
            this,
            1,
            Intent(this, com.tux.assistant.MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(com.tux.assistant.R.drawable.ic_tux)
            .setContentTitle("Tux está en marcha")
            .setContentText(if (Guardia.bloqueo(this)) "Pantalla de bloqueo activa" else "Asistente listo")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(abrir)
            .build()
    }

    companion object {
        private const val CANAL = "tux_guardia"
        private const val ID = 7
    }
}
