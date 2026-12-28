package com.tux.assistant.lock

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/**
 * The two switches of the watch service: keep Tux alive, and show the lock
 * screen of Tux over the screen of the phone. Both live in one preference file.
 */
object Guardia {

    private const val PREFS = "tux_guardia"
    private const val KEY_ACTIVO = "servicio"
    private const val KEY_BLOQUEO = "bloqueo"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun activo(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_ACTIVO, false)

    fun bloqueo(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_BLOQUEO, false)

    fun guardar(ctx: Context, activo: Boolean = activo(ctx), bloqueo: Boolean = bloqueo(ctx)) {
        prefs(ctx).edit().putBoolean(KEY_ACTIVO, activo).putBoolean(KEY_BLOQUEO, bloqueo).apply()
        val intent = Intent(ctx, GuardService::class.java)
        if (activo) ContextCompat.startForegroundService(ctx, intent) else ctx.stopService(intent)
    }
}
