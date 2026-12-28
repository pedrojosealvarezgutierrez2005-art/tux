package com.tux.assistant.lock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/** Starts the watch service again after a reboot, if the user turned it on. */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!Guardia.activo(context)) return
        runCatching {
            ContextCompat.startForegroundService(context, Intent(context, GuardService::class.java))
        }
    }
}
