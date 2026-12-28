package com.tux.assistant.core

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A small log inside the app. Android does not let a normal app read the system log,
 * so Tux writes here what happens: when the model loads, when the memory is low and
 * the error that closed the app. Ajustes shows this text.
 */
object Registro {

    private const val NOMBRE = "errores.txt"

    /** The log never grows more than this. Old lines go first. */
    private const val MAXIMO = 120_000

    fun archivo(ctx: Context): File = File(ctx.filesDir, NOMBRE)

    @Synchronized
    fun anotar(ctx: Context, texto: String) {
        runCatching {
            val marca = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())
            val linea = "[$marca] $texto\n"
            val file = archivo(ctx)
            if (file.length() > MAXIMO) {
                val viejo = runCatching { file.readText() }.getOrDefault("")
                file.writeText(viejo.takeLast(MAXIMO / 2))
            }
            file.appendText(linea)
        }
    }

    /** Writes the whole error: type, message and the lines of code. */
    @Synchronized
    fun fallo(ctx: Context, t: Throwable) {
        val detalle = buildString {
            append("FALLO: ").append(t::class.java.name)
            append(": ").append(t.message ?: "sin mensaje")
            t.stackTrace.take(12).forEach { linea ->
                append("\n    en ").append(linea.className).append('.').append(linea.methodName)
                append(" (").append(linea.fileName ?: "?").append(':').append(linea.lineNumber).append(')')
            }
            t.cause?.let { causa ->
                append("\n  causa: ").append(causa::class.java.name).append(": ").append(causa.message ?: "")
            }
        }
        anotar(ctx, detalle)
    }

    fun leer(ctx: Context): String =
        runCatching { archivo(ctx).readText() }.getOrDefault("")

    fun borrar(ctx: Context) {
        runCatching { archivo(ctx).delete() }
    }
}
