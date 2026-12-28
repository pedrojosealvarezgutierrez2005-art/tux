package com.tux.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runs a command. Order of preference: root (su), Shizuku (if its binder is
 * alive), then the app's own sandbox shell, which can only see app storage.
 */
object Shell {

    suspend fun run(command: String): String = withContext(Dispatchers.IO) {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return@withContext "Comando vacío."

        if (ShizukuBridge.isAvailable()) {
            ShizukuBridge.run(trimmed)?.let { return@withContext it }
        }
        runProcess(arrayOf("su", "-c", trimmed))?.let { return@withContext "root: $it" }
        runProcess(arrayOf("sh", "-c", trimmed))?.let {
            val nombre = trimmed.substringBefore(' ')
            if (it.contains("inaccessible or not found") || it.contains("(código 127)")) {
                return@withContext "No conozco «$nombre». Escribe help para ver los comandos de Tux."
            }
            return@withContext "sandbox de la app (sin root): $it"
        }
        "No pude ejecutar el comando. Para control total activa Shizuku o root."
    }

    private fun runProcess(cmd: Array<String>): String? = try {
        val process = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        val finished = process.waitFor()
        val code = if (finished == 0) 0 else process.exitValue()
        if (output.isBlank() && code != 0) null else output.trim().take(2000) + "\n(código $code)"
    } catch (t: Throwable) {
        null
    }
}

/**
 * Shizuku, reached by reflection so the app builds without its SDK. When the
 * Shizuku app is running and gave Tux permission, `newProcess` runs a real shell
 * with ADB rights.
 */
object ShizukuBridge {

    private val shizukuClass: Class<*>? by lazy {
        runCatching { Class.forName("rikka.shizuku.Shizuku") }.getOrNull()
    }

    fun isAvailable(): Boolean {
        val clazz = shizukuClass ?: return false
        return runCatching {
            val ping = clazz.getMethod("pingBinder").invoke(null) as Boolean
            val permission = clazz.getMethod("checkSelfPermission", String::class.java)
                .invoke(null, "rikka.shizuku.permission.API_V23") as Int
            ping && permission == 0
        }.getOrDefault(false)
    }

    fun run(command: String): String? = runCatching {
        val clazz = shizukuClass ?: return null
        val method = clazz.getMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        )
        val process = method.invoke(
            null,
            arrayOf("sh", "-c", command),
            null,
            null,
        ) as? Process ?: return null
        val output = process.inputStream.bufferedReader().use { it.readText() }
        process.waitFor()
        "shizuku: ${output.trim().take(2000)}"
    }.getOrNull()
}
