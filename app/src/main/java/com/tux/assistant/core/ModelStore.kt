package com.tux.assistant.core

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The GGUF that the user brings. Tux ships with the engine only: the model is
 * copied here once from any file the user picks in Ajustes.
 */
object ModelStore {

    /** A real GGUF is bigger than this. Below it, the file is not a model. */
    private const val MINIMO = 50L * 1024 * 1024

    fun dir(ctx: Context): File = File(ctx.filesDir, "modelo").apply { mkdirs() }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("tux_modelo", Context.MODE_PRIVATE)

    /** The model in use: the one the user chose, or else the newest GGUF. */
    fun actual(ctx: Context): File? {
        val todos = modelos(ctx)
        val elegido = prefs(ctx).getString("elegido", null)
        return todos.firstOrNull { it.name == elegido } ?: todos.maxByOrNull { it.lastModified() }
    }

    /** Picks one of the models already copied into the app, for the next load. */
    fun elegir(ctx: Context, file: File) {
        prefs(ctx).edit().putString("elegido", file.name).apply()
    }

    fun esElegido(ctx: Context, file: File): Boolean = actual(ctx)?.name == file.name

    fun modelos(ctx: Context): List<File> = dir(ctx).listFiles()
        ?.filter { it.isFile && it.name.endsWith(".gguf", ignoreCase = true) && it.length() > MINIMO }
        ?.sortedByDescending { it.lastModified() }
        .orEmpty()

    /**
     * Copies a GGUF picked from storage into app storage, so llama.cpp can read
     * it as a normal file and keep it after a reboot.
     */
    suspend fun importar(ctx: Context, uri: Uri, nombre: String?): File = withContext(Dispatchers.IO) {
        val limpio = (nombre ?: "modelo.gguf")
            .substringAfterLast('/')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "modelo.gguf" }
            .let { if (it.endsWith(".gguf", ignoreCase = true)) it else "$it.gguf" }
        val destino = File(dir(ctx), limpio)
        val temporal = File(dir(ctx), "$limpio.part")
        temporal.delete()

        ctx.contentResolver.openInputStream(uri)?.use { entrada ->
            temporal.outputStream().use { salida -> entrada.copyTo(salida, 1 shl 20) }
        } ?: throw IllegalStateException("No pude leer el archivo elegido.")

        if (temporal.length() <= MINIMO) {
            temporal.delete()
            throw IllegalStateException("Ese archivo no es un modelo GGUF: pesa menos de 50 MB.")
        }
        destino.delete()
        if (!temporal.renameTo(destino)) {
            temporal.copyTo(destino, overwrite = true)
            temporal.delete()
        }
        destino
    }

    suspend fun borrar(ctx: Context, file: File) = withContext(Dispatchers.IO) {
        file.delete()
        if (prefs(ctx).getString("elegido", null) == file.name) {
            prefs(ctx).edit().remove("elegido").apply()
        }
        modelos(ctx)
    }

    /** Removes a model and gives back the list that is left. */
    fun borrarAhora(ctx: Context, file: File): List<File> {
        file.delete()
        if (prefs(ctx).getString("elegido", null) == file.name) {
            prefs(ctx).edit().remove("elegido").apply()
        }
        return modelos(ctx)
    }

    /** Name and size, to show in Ajustes. */
    fun describe(file: File): String =
        "${file.name} · ${"%.0f".format(file.length() / (1024.0 * 1024.0))} MB"
}
