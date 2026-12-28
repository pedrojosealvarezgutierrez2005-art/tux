package com.tux.assistant.launcher

import android.content.Context
import java.util.Calendar

/**
 * The mood of Tux. It follows the clock and the last time you talked to it.
 * No service, no battery cost: the launcher asks for the mood and shows it.
 */
object TuxMood {

    enum class Estado(val texto: String) {
        FELIZ("feliz de verte"),
        ABURRIDO("aburrido, háblame"),
        TRABAJANDO("trabajando"),
        DORMIDO("dormido"),
    }

    private const val PREFS = "tux_mood"
    private const val KEY_LAST = "ultimo_uso"
    private const val ABURRIDO_MS = 6 * 60 * 60 * 1000L

    fun estado(ctx: Context, trabajando: Boolean = false): Estado {
        if (trabajando) return Estado.TRABAJANDO
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour >= 23 || hour < 7) return Estado.DORMIDO
        val last = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_LAST, 0L)
        val since = System.currentTimeMillis() - last
        return if (last == 0L || since > ABURRIDO_MS) Estado.ABURRIDO else Estado.FELIZ
    }

    /** Call it when you speak with Tux. */
    fun marcarUso(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST, System.currentTimeMillis())
            .apply()
    }
}
