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

    /** The model in use: the newest GGUF that the user put in the app. */
    fun actual(ctx: Context): File? = modelos(ctx).maxByOrNull { it.lastModified() }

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
        modelos(ctx)
    }

    /** Name and size, to show in Ajustes. */
    fun describe(file: File): String =
        "${file.name} · ${"%.0f".format(file.length() / (1024.0 * 1024.0))} MB"
}
