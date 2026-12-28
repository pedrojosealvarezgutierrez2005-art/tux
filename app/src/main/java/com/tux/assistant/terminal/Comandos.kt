package com.tux.assistant.terminal

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.StatFs
import android.os.VibrationEffect
import android.os.Vibrator
import android.widget.Toast
import com.tux.assistant.tools.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What a command gives back: text for the screen, or an order to clean it. */
sealed interface Salida {
    data class Texto(val texto: String) : Salida
    data object Limpiar : Salida
}

/**
 * The shell of Tux. It brings its own commands, so the phone needs no Termux,
 * no Termux:API and no proot: everything runs inside the APK. When a command is
 * not built in, it falls back to a real shell (root, Shizuku or the app one).
 */
class TerminalEnv(private val ctx: Context) {

    /** The folder in use. It is saved, so the next time the terminal opens in it. */
    var dir: File = carpetaGuardada(ctx) ?: casa()
        private set

    private fun casa(): File = File(ctx.filesDir, "home").apply { mkdirs() }

    private fun prefs() = ctx.getSharedPreferences("tux_terminal", Context.MODE_PRIVATE)

    private fun guardarCarpeta(carpeta: File) {
        prefs().edit().putString("carpeta", carpeta.absolutePath).apply()
    }

    suspend fun ejecutar(linea: String): Salida = withContext(Dispatchers.IO) {
        val trozos = partir(linea)
        if (trozos.isEmpty()) return@withContext Salida.Texto("")
        val cmd = trozos.first().lowercase(Locale.getDefault())
        val args = trozos.drop(1)
        val salida: String = try {
            cuando(cmd, args, linea)
        } catch (t: Throwable) {
            "error: " + (t.message ?: "fallo sin detalle")
        }
        if (salida == LIMPIAR) Salida.Limpiar else Salida.Texto(salida.ifBlank { "(sin salida)" })
    }

    private suspend fun cuando(cmd: String, args: List<String>, linea: String): String = when (cmd) {
        "help", "ayuda" -> AYUDA
        "clear", "cls", "limpiar" -> LIMPIAR
        "pwd" -> dir.absolutePath
        "cd" -> cd(args.firstOrNull())
        "ls", "dir" -> ls(args)
        "cat" -> args.joinToString(" ") { cat(ruta(it)) }
        "mkdir" -> args.joinToString(" ") { nombre ->
            val f = ruta(nombre)
            if (f.mkdirs() || f.isDirectory) "creado $nombre" else "error: no pude crear $nombre"
        }
        "rm", "del" -> rm(args)
        "cp" -> copiar(args, mover = false)
        "mv" -> copiar(args, mover = true)
        "touch" -> args.joinToString(" ") { nombre ->
            val f = ruta(nombre)
            runCatching { f.createNewFile(); "tocado $nombre" }.getOrElse { "error: ${it.message}" }
        }
        "echo" -> echo(args)
        "date", "fecha" -> SimpleDateFormat("EEE d MMM yyyy HH:mm:ss z", Locale.forLanguageTag("es-ES")).format(Date())
        "uname" -> if (args.any { it == "-a" }) {
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) ${Build.MODEL} " +
                "${Build.MANUFACTURER} · núcleo ${System.getProperty("os.version")} · ${System.getProperty("os.arch")}"
        } else {
            "Android"
        }
        "whoami" -> "u0_a${android.os.Process.myUid() % 100000}"
        "id" -> "uid=${android.os.Process.myUid()} app=${ctx.packageName}"
        "df" -> df(args)
        "free", "mem" -> free()
        "getprop" -> args.firstOrNull()?.let { getprop(it) } ?: getpropTodos()
        "pm" -> pm(args)
        "am" -> am(args)
        "open", "abrir" -> abrir(args.firstOrNull())
        "settings" -> Shell.run(linea)
        "termux-battery-status" -> bateria()
        "termux-clipboard-get" -> portapapeles() ?: "(vacío)"
        "termux-clipboard-set" -> {
            portapapeles(args.joinToString(" "))
            "copiado al portapapeles"
        }
        "termux-toast" -> {
            val texto = args.joinToString(" ")
            Toast.makeText(ctx, texto.ifBlank { "Tux" }, Toast.LENGTH_SHORT).show()
            "aviso mostrado"
        }
        "termux-vibrate" -> vibrar(args.firstOrNull()?.toLongOrNull() ?: 200L)
        "termux-notification" -> "usa Ajustes de Tux para las notificaciones del servicio"
        else -> Shell.run(linea)
    }

    private fun partir(linea: String): List<String> {
        val out = mutableListOf<String>()
        val actual = StringBuilder()
        var quote: Char? = null
        for (c in linea.trim()) {
            when {
                quote != null && c == quote -> quote = null
                quote != null -> actual.append(c)
                c == '"' || c == '\'' -> quote = c
                c.isWhitespace() -> if (actual.isNotEmpty()) {
                    out.add(actual.toString()); actual.clear()
                }
                else -> actual.append(c)
            }
        }
        if (actual.isNotEmpty()) out.add(actual.toString())
        return out
    }

    private fun ruta(nombre: String): File =
        File(if (nombre.startsWith("/")) nombre else "${dir.absolutePath}/$nombre").canonicalFile

    private fun cd(nombre: String?): String {
        if (nombre == null || nombre == "~") {
            dir = casa()
            guardarCarpeta(dir)
            return dir.absolutePath
        }
        val destino = ruta(nombre)
        if (!destino.isDirectory) return "error: $nombre no es una carpeta"
        dir = destino
        guardarCarpeta(destino)
        return destino.absolutePath
    }

    private fun ls(args: List<String>): String {
        val largo = args.any { it == "-l" || it == "-la" }
        val objetivo = args.lastOrNull { !it.startsWith("-") }?.let { ruta(it) }
        if (objetivo != null && !objetivo.isDirectory) return describir(objetivo, largo)
        val carpeta = objetivo ?: dir
        val hijos = carpeta.listFiles()?.sortedBy { it.name.lowercase(Locale.getDefault()) }
        if (hijos == null) return "error: no puedo leer ${carpeta.absolutePath}"
        if (hijos.isEmpty()) return "(carpeta vacía)"
        return hijos.joinToString("\n") { f -> if (largo) describir(f, true) else f.name }
    }

    private fun describir(f: File, largo: Boolean): String {
        val tipo = if (f.isDirectory) "d" else "-"
        val tam = if (f.isDirectory) "-" else "${f.length()} B"
        return if (largo) "$tipo ${f.canRead().let { if (it) "r" else "-" }} $tam  ${f.name}" else f.name
    }

    private fun cat(f: File): String {
        if (!f.isFile) return "error: ${f.name} no existe"
        if (f.length() > 300_000L) return "error: ${f.name} es muy grande para leerlo aquí"
        return runCatching { f.readText().take(6000) }.getOrElse { "error: ${it.message}" }
    }

    private fun rm(args: List<String>): String {
        val recursivo = args.any { it.startsWith("-") && it.contains("r") }
        val nombres = args.filter { !it.startsWith("-") }
        if (nombres.isEmpty()) return "uso: rm [-r] archivo…"
        return nombres.joinToString("\n") { nombre ->
            val f = ruta(nombre)
            when {
                f.isDirectory && !recursivo -> "error: $nombre es una carpeta (usa rm -r)"
                f.deleteRecursively() -> "borrado $nombre"
                else -> "error: no pude borrar $nombre"
            }
        }
    }

    private fun copiar(args: List<String>, mover: Boolean): String {
        val nombres = args.filter { !it.startsWith("-") }
        if (nombres.size < 2) return "uso: ${if (mover) "mv" else "cp"} origen destino"
        val origen = ruta(nombres[0])
        var destino = ruta(nombres[1])
        if (!origen.exists()) return "error: no existe ${nombres[0]}"
        if (destino.isDirectory) destino = File(destino, origen.name)
        return runCatching {
            if (mover) {
                origen.renameTo(destino) || origen.copyTo(destino, overwrite = true).let { origen.delete(); true }
            } else if (origen.isDirectory) {
                origen.copyRecursively(destino, overwrite = true)
            } else {
                origen.copyTo(destino, overwrite = true)
            }
            "${if (mover) "movido" else "copiado"} ${origen.name} → ${destino.absolutePath}"
        }.getOrElse { "error: ${it.message}" }
    }

    /**
     * `echo texto > archivo`. It uses the words that [partir] already separated, so a `>`
     * inside quotes is text: `echo "hola > mundo" > a.txt` writes `hola > mundo`.
     */
    private fun echo(args: List<String>): String {
        val corte = args.indexOfFirst { it == ">" || (it.startsWith(">") && it.length > 1) }
        if (corte < 0) return args.joinToString(" ")
        val texto = args.take(corte).joinToString(" ")
        val token = args[corte]
        val archivo = if (token.length > 1) token.removePrefix(">") else args.getOrNull(corte + 1).orEmpty()
        if (archivo.isBlank()) return "uso: echo texto > archivo"
        return runCatching {
            ruta(archivo).writeText(texto.trim())
            "escrito en $archivo"
        }.getOrElse { "error: ${it.message}" }
    }

    private fun df(args: List<String>): String {
        val puntos = args.filter { it.startsWith("/") }.ifEmpty { listOf(ctx.filesDir.absolutePath, "/data", "/") }
        val humanos = args.any { it == "-h" }
        return puntos.distinct().joinToString("\n") { punto ->
            runCatching {
                val fs = StatFs(punto)
                val total = fs.blockCountLong * fs.blockSizeLong
                val libre = fs.availableBlocksLong * fs.blockSizeLong
                val usado = total - libre
                if (humanos) {
                    "%-16s %s usado de %s (%s libre)".format(
                        punto,
                        humano(usado),
                        humano(total),
                        humano(libre),
                    )
                } else {
                    "%-16s total=$total usado=$usado libre=$libre".format(punto)
                }
            }.getOrElse { "$punto: sin acceso" }
        }
    }

    private fun humano(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1024.0 * 1024 * 1024))
        bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1024.0 * 1024))
        else -> "%.0f KB".format(bytes / 1024.0)
    }

    private fun free(): String {
        val info = ActivityManager.MemoryInfo()
        (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        val total = info.totalMem
        val libre = info.availMem
        return "            total        usado        libre\n" +
            "Mem:    ${humano(total).padStart(10)} ${humano(total - libre).padStart(12)} ${humano(libre).padStart(12)}"
    }

    private suspend fun getprop(clave: String): String = when (clave) {
        "ro.product.model" -> Build.MODEL
        "ro.product.brand" -> Build.BRAND
        "ro.product.manufacturer" -> Build.MANUFACTURER
        "ro.build.version.release" -> Build.VERSION.RELEASE
        "ro.build.version.sdk" -> Build.VERSION.SDK_INT.toString()
        "ro.product.cpu.abi" -> Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        "ro.build.fingerprint" -> Build.FINGERPRINT
        else -> Shell.run("getprop $clave")
    }

    private fun getpropTodos(): String = listOf(
        "ro.product.model" to Build.MODEL,
        "ro.product.brand" to Build.BRAND,
        "ro.product.manufacturer" to Build.MANUFACTURER,
        "ro.build.version.release" to Build.VERSION.RELEASE,
        "ro.build.version.sdk" to Build.VERSION.SDK_INT.toString(),
        "ro.product.cpu.abi" to Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
        "ro.build.fingerprint" to Build.FINGERPRINT,
    ).joinToString("\n") { (clave, valor) -> "[$clave]: [$valor]" }

    private suspend fun pm(args: List<String>): String {
        val sub = args.firstOrNull()?.lowercase(Locale.getDefault())
        val pm = ctx.packageManager
        return when (sub) {
            "list" -> {
                val filtro = args.getOrNull(1)?.removePrefix("-") ?: "packages"
                val apps = pm.getInstalledApplications(0)
                val conSistema = !args.contains("-3")
                apps.filter { conSistema || (it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0 }
                    .map { app ->
                        if (filtro == "packages") "package:${app.packageName}"
                        else "package:${app.packageName} ${pm.getApplicationLabel(app)}"
                    }
                    .sorted()
                    .joinToString("\n")
            }
            "path" -> args.getOrNull(1)?.let { "package:${it}=${runCatching { pm.getApplicationInfo(it, 0).sourceDir }.getOrNull() ?: "?"}" }
                ?: "uso: pm path paquete"
            else -> Shell.run("pm ${args.joinToString(" ")}")
        }
    }

    private suspend fun am(args: List<String>): String {
        val n = args.indexOf("-n").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
        if (n != null) {
            val paquete = n.substringBefore('/')
            val clase = n.substringAfter('/', "").let {
                when {
                    it.isBlank() -> null
                    it.startsWith(".") -> paquete + it
                    else -> it
                }
            }
            val intent = Intent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).setPackage(paquete)
            if (clase != null) intent.setClassName(paquete, clase)
            return runCatching {
                ctx.startActivity(if (clase == null) ctx.packageManager.getLaunchIntentForPackage(paquete) ?: intent else intent)
                "abierto $n"
            }.getOrElse { "error: ${it.message}" }
        }
        val d = args.indexOf("-d").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }
        if (d != null) {
            return runCatching {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(d)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "abierto $d"
            }.getOrElse { "error: ${it.message}" }
        }
        return Shell.run("am ${args.joinToString(" ")}")
    }

    private fun abrir(nombre: String?): String {
        if (nombre == null) return "uso: open paquete"
        val intent = ctx.packageManager.getLaunchIntentForPackage(nombre) ?: return "error: $nombre no está instalada"
        return runCatching {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "abierto $nombre"
        }.getOrElse { "error: ${it.message}" }
    }

    private fun bateria(): String {
        val manager = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val nivel = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val cargando = manager.isCharging
        val json = JSONObject()
            .put("percentage", nivel)
            .put("plugged", if (cargando) "PLUGGED_USB" else "UNPLUGGED")
            .put("health", "HEALTH_GOOD")
            .put("temperature", 0)
        return json.toString(2)
    }

    private fun portapapeles(texto: String? = null): String? {
        val manager = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        if (texto != null) {
            manager.setPrimaryClip(ClipData.newPlainText("Tux", texto))
            return null
        }
        return manager.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()
    }

    private fun vibrar(ms: Long): String {
        val vibrador = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ctx.getSystemService(android.os.VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrador.vibrate(VibrationEffect.createOneShot(ms.coerceIn(20, 3000), VibrationEffect.DEFAULT_AMPLITUDE))
        return "vibrando ${ms.coerceIn(20, 3000)} ms"
    }

    companion object {
        private const val LIMPIAR = "\u0000limpiar"

        /** The folder saved by the last cd, or null if it is gone. */
        private fun carpetaGuardada(ctx: Context): File? {
            val ruta = ctx.getSharedPreferences("tux_terminal", Context.MODE_PRIVATE)
                .getString("carpeta", null) ?: return null
            return File(ruta).takeIf { it.isDirectory }
        }

        val AYUDA = """
            Comandos de Tux (vienen dentro de la app, no hace falta Termux):
              ls [-l] · cd · pwd · cat · mkdir · rm [-r] · cp · mv · touch · echo texto > archivo
              df [-h] · free · date · uname -a · whoami · id · getprop [clave]
              pm list packages · am start -n paquete/.Clase · am start -d url · open paquete
              termux-battery-status · termux-clipboard-get · termux-clipboard-set texto
              termux-toast texto · termux-vibrate [ms]
              clear · help
            Lo demás va a un shell real: root, Shizuku o el de la app (solo su carpeta).
        """.trimIndent()
    }
}
