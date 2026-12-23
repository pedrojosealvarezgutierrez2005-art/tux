package com.tux.assistant.tools

import android.content.Context
import java.io.File

/** A plain text memory. Small, readable and easy to back up. */
object Notes {

    private fun file(ctx: Context) = File(ctx.filesDir, "memoria.txt")

    fun save(ctx: Context, fact: String): String {
        val clean = fact.trim().take(400)
        if (clean.isEmpty()) return "No hay nada que guardar."
        file(ctx).appendText("- $clean\n")
        return "Guardado: $clean"
    }

    fun read(ctx: Context): String {
        val f = file(ctx)
        if (!f.exists()) return "Todavía no guardé nada sobre ti."
        val text = f.readText().trim()
        return if (text.isEmpty()) "Todavía no guardé nada sobre ti." else text.take(4000)
    }
}
