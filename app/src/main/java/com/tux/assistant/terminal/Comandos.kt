package com.tux.assistant.terminal

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.widget.Toast
import com.tux.assistant.tools.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.NetworkInterface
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

    private suspend fun cuando(original: String, args: List<String>, linea: String): String {
        frase(linea)?.let { return it }
        val cmd = cuandoAlias(original)
        return when (cmd) {
        "help", "ayuda" -> AYUDA
        "comandos", "todos" -> TODOS
        "diagnostico", "diag", "revisar" -> diagnostico()
        "inicio", "pantalla-inicio" -> pantallaInicio()
        "ping", "prueba-red" -> pruebaRed()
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
        "portapapeles" -> {
            if (args.isEmpty()) {
                portapapeles() ?: "(vacío)"
            } else {
                portapapeles(args.joinToString(" "))
                "copiado al portapapeles"
            }
        }
        "termux-vibrate" -> vibrar(args.firstOrNull()?.toLongOrNull() ?: 200L)
        "termux-notification" -> "usa Ajustes de Tux para las notificaciones del servicio"
        "grep" -> grep(args)
        "find" -> encontrar(args)
        "du" -> du(args)
        "head" -> lineas(args, desdeElFinal = false)
        "tail" -> lineas(args, desdeElFinal = true)
        "wc" -> contar(args)
        "ps" -> procesos()
        "ip" -> red()
        "apps" -> aplicaciones()
        "say" -> decir(args.joinToString(" "))
        "torch" -> linterna(args.firstOrNull())
        "volume" -> volumen(args.firstOrNull())
        "history" -> historial()
        else -> Shell.run(linea)
        }
    }

    /** Spanish and short names, all pointing to the same command. */
    private fun cuandoAlias(nombre: String): String = when (nombre) {
        "ayuda" -> "help"
        "limpiar" -> "clear"
        "listar" -> "ls"
        "ver", "leer" -> "cat"
        "crear", "carpeta" -> "mkdir"
        "borrar", "eliminar" -> "rm"
        "copiar" -> "cp"
        "mover", "renombrar" -> "mv"
        "tocar", "nuevo" -> "touch"
        "fecha", "hora" -> "date"
        "abrir" -> "open"
        "bateria" -> "termux-battery-status"
        "vibrar" -> "termux-vibrate"
        "avisar" -> "termux-toast"
        "portapapeles" -> "portapapeles"
        "memoria" -> "free"
        "discos", "espacio" -> "df"
        "buscar", "buscar-texto" -> "grep"
        "encontrar", "localizar" -> "find"
        "procesos" -> "ps"
        "red" -> "ip"
        "aplicaciones", "apps" -> "apps"
        "decir", "hablar" -> "say"
        "linterna" -> "torch"
        "volumen" -> "volume"
        "historial" -> "history"
        "comandos", "todos" -> "comandos"
        "comprobar", "revisar" -> "diagnostico"
        "ping" -> "ping"
        else -> nombre
    }

    /**
     * Natural Spanish phrases, like `apaga los datos moviles` or `wifi`. They run before
     * the shell, so the user gets an answer and not `sh: datos: not found`.
     */
    private suspend fun frase(linea: String): String? {
        val texto = sinTildes(linea.lowercase(Locale.getDefault())).trim()
        val palabras = texto.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (palabras.isEmpty() || palabras.size > 6) return null
        val arranques = setOf(
            "apaga", "apagar", "desactiva", "desactivar", "quita", "quitar", "off",
            "enciende", "encender", "activa", "activar", "prende", "prender", "pon", "on",
            "datos", "wifi", "internet", "red", "estado", "conexion",
        )
        if (palabras.first() !in arranques) return null
        val apagar = palabras.any { it in setOf("apaga", "apagar", "desactiva", "desactivar", "quita", "quitar", "off") }
        val encender = palabras.any { it in setOf("enciende", "encender", "activa", "activar", "prende", "prender", "pon", "on") }
        val orden = when {
            apagar -> false
            encender -> true
            else -> null
        }
        val esWifi = palabras.any { it == "wifi" || it == "wi" || it == "inalambrica" || it == "inalambrico" }
        val esDatos = palabras.any { it == "datos" || it == "movil" || it == "moviles" || it == "internet" }
        if (orden == null && texto in setOf("red", "estado", "conexion", "internet", "datos")) return conexion()
        return when {
            esWifi -> wifi(orden)
            esDatos -> datosMoviles(orden)
            else -> null
        }
    }

    private fun sinTildes(texto: String): String = texto
        .replace("á", "a").replace("é", "e").replace("í", "i")
        .replace("ó", "o").replace("ú", "u").replace("ü", "u")

    /** Wi-Fi and mobile data, with their address, for `red` or `estado`. */
    private fun conexion(): String = buildString {
        append("wifi: ").append(wifiActivo()?.let { if (it) "activado" else "apagado" } ?: "sin dato").append('\n')
        append("datos móviles: ").append(movilActivo()?.let { if (it) "activados" else "apagados" } ?: "sin dato")
        append('\n').append(red())
    }

    /**
     * Mobile data. Android does not let a normal app change it: root or Shizuku run
     * `svc`. Without them the app opens the internet panel, where the user taps it.
     */
    private suspend fun datosMoviles(encender: Boolean?): String {
        val activo = movilActivo()
        if (encender == null) {
            return when (activo) {
                null -> "datos móviles: Android no me deja leerlo sin root. Abre Ajustes → Redes móviles."
                true -> "datos móviles: encendidos."
                false -> "datos móviles: apagados."
            }
        }
        if (activo == encender) return "los datos móviles ya están ${if (encender) "encendidos" else "apagados"}."
        if (conPrivilegios("svc data ${if (encender) "enable" else "disable"}")) {
            return "datos móviles ${if (encender) "encendidos" else "apagados"}."
        }
        return sinPermiso(
            que = "los datos móviles",
            panel = abrirPanelInternet(),
            aMano = "Ajustes → Redes móviles",
        )
    }

    /** Wi-Fi, the same way: `svc` with root or Shizuku, or the internet panel. */
    private suspend fun wifi(encender: Boolean?): String {
        val activo = wifiActivo()
        if (encender == null) {
            return when (activo) {
                null -> "wifi: sin dato (falta el permiso de Wi-Fi)."
                true -> "wifi: activado."
                false -> "wifi: apagado."
            }
        }
        if (activo == encender) return "el wifi ya está ${if (encender) "activado" else "apagado"}."
        if (conPrivilegios("svc wifi ${if (encender) "enable" else "disable"}")) {
            return "wifi ${if (encender) "activado" else "apagado"}."
        }
        return sinPermiso(
            que = "el wifi",
            panel = abrirPanelInternet(),
            aMano = "Ajustes → Wi-Fi",
        )
    }

    private fun sinPermiso(que: String, panel: Boolean, aMano: String): String = buildString {
        append("Android no deja a una app sin root cambiar ").append(que).append(".\n")
        if (panel) append("Abrí el panel de internet: toca su interruptor.")
        else append("Ábrelo a mano: ").append(aMano).append('.')
        append("\nCon root o Shizuku este comando lo hace solo.")
    }

    private fun movilActivo(): Boolean? {
        for (clave in listOf("mobile_data", "data_enabled")) {
            val valor = runCatching {
                Settings.Global.getString(ctx.contentResolver, clave)
            }.getOrNull()
            if (valor == "1") return true
            if (valor == "0") return false
        }
        return null
    }

    private fun wifiActivo(): Boolean? = runCatching {
        (ctx.getSystemService(Context.WIFI_SERVICE) as WifiManager).isWifiEnabled
    }.getOrNull()

    /** Runs a command with root or Shizuku only. True when it did not fail. */
    private suspend fun conPrivilegios(comando: String): Boolean {
        val salida = Shell.run(comando).lowercase(Locale.getDefault())
        val privilegiado = salida.startsWith("root:") || salida.startsWith("shizuku:")
        val fallo = listOf(
            "not found", "inaccessible", "denied", "permiso", "exception",
            "unknown", "uso:", "usage:", "código 1", "código 2",
        ).any { salida.contains(it) }
        return privilegiado && !fallo
    }

    private fun abrirPanelInternet(): Boolean {
        val acciones = listOf(
            "android.settings.panel.action.INTERNET_CONNECTIVITY",
            Settings.ACTION_WIRELESS_SETTINGS,
            Settings.ACTION_DATA_USAGE_SETTINGS,
        )
        for (accion in acciones) {
            val abierto = runCatching {
                ctx.startActivity(Intent(accion).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            if (abierto) return true
        }
        return false
    }

    /**
     * `diagnostico`: the four things that stop Tux from hearing, obeying, touching
     * the phone and reaching the internet. It says each one and how to fix it.
     */
    private suspend fun diagnostico(): String = buildString {
        val micro = ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        val motor = runCatching { android.speech.SpeechRecognizer.isRecognitionAvailable(ctx) }
            .getOrDefault(false)
        append("micrófono: ").append(
            when {
                !micro -> "falta el permiso. Ajustes de Android → Apps → Tux → Permisos → Micrófono."
                !motor -> "el permiso está, pero no hay motor de voz. Ajustes → Voz → Reconocimiento de voz."
                else -> "listo (permiso y motor de voz). Di «Hey Tux» o pulsa el micrófono."
            },
        ).append('\n')
        append("accesibilidad: ").append(
            if (com.tux.assistant.tools.AccessibilityBridge.isReady()) {
                "activa. Puedo leer y pulsar la pantalla."
            } else {
                "apagada. Ajustes → Accesibilidad → Tux → Control del teléfono."
            },
        ).append('\n')
        val shizuku = com.tux.assistant.tools.ShizukuBridge.isAvailable()
        val root = Shell.run("id").startsWith("root:")
        append("control: ").append(
            when {
                root -> "root disponible."
                shizuku -> "Shizuku disponible."
                else -> "solo la app. Sin root ni Shizuku no cambio wifi ni datos; abro el panel."
            },
        ).append('\n')
        append("internet: ").append(pruebaRed()).append('\n')
        append("pantalla de inicio: ").append(
            if (com.tux.assistant.launcher.PantallaInicio.esTux(ctx)) {
                "Tux es tu pantalla de inicio."
            } else {
                "Tux no es la pantalla de inicio. Abre Tux → el aviso morado → Poner."
            },
        ).append('\n')
        val modelo = com.tux.assistant.core.ModelStore.actual(ctx)
        append("modelo: ").append(
            modelo?.let { "${it.name} (${it.length() / (1024 * 1024)} MB)" }
                ?: "ninguno. Ajustes → Modelo local.",
        )
    }

    /** `ping`: a real request, to know if the phone reaches the internet. */
    /** `inicio`: says if Tux is the home screen of the phone. */
    private fun pantallaInicio(): String = buildString {
        val tux = com.tux.assistant.launcher.PantallaInicio.esTux(ctx)
        append("pantalla de inicio: ").append(if (tux) "Tux." else "no es Tux.").append('\n')
        if (tux) return@buildString
        append("Abre Tux y pulsa el aviso «Tux no es tu pantalla de inicio» → Poner.\n")
        append("A mano: Ajustes → Apps → Apps predeterminadas → Inicio → Tux.\n")
        append("En MIUI apaga la optimización de batería para Tux; si no, MIUI lo devuelve a su inicio.")
    }

    private fun pruebaRed(): String = runCatching {
        val inicio = System.currentTimeMillis()
        val conexion = (java.net.URL("https://www.google.com/generate_204")
            .openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            requestMethod = "HEAD"
        }
        val codigo = conexion.responseCode
        conexion.disconnect()
        val ms = System.currentTimeMillis() - inicio
        if (codigo in 200..399) "conectado ($codigo en $ms ms)." else "sin respuesta buena (código $codigo)."
    }.getOrElse { "sin internet: ${it.message ?: "fallo de red"}. Revisa wifi o datos." }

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

    private fun grep(args: List<String>): String {
        if (args.size < 2) return "uso: grep texto archivo"
        val aguja = args[0]
        val f = ruta(args[1])
        if (!f.isFile) return "error: ${args[1]} no existe"
        if (f.length() > 500_000L) return "error: ${f.name} es muy grande para grep"
        val halladas = runCatching { f.readLines() }.getOrElse { return "error: ${it.message}" }
            .withIndex()
            .filter { it.value.contains(aguja, ignoreCase = true) }
            .take(200)
        return if (halladas.isEmpty()) "sin coincidencias"
        else halladas.joinToString("\n") { "${it.index + 1}: ${it.value}" }
    }

    private fun encontrar(args: List<String>): String {
        val patron = args.firstOrNull { !it.startsWith("/") } ?: return "uso: find nombre [carpeta]"
        val base = args.firstOrNull { it.startsWith("/") || it.startsWith("~") }?.let { ruta(it) } ?: dir
        if (!base.isDirectory) return "error: ${base.absolutePath} no es una carpeta"
        val salida = mutableListOf<String>()
        runCatching {
            base.walkTopDown().maxDepth(8).forEach { f ->
                if (salida.size < 200 && f.name.contains(patron, ignoreCase = true)) {
                    salida.add(f.absolutePath)
                }
            }
        }
        return if (salida.isEmpty()) "sin coincidencias" else salida.joinToString("\n")
    }

    private fun du(args: List<String>): String {
        val base = args.lastOrNull { !it.startsWith("-") }?.let { ruta(it) } ?: dir
        if (!base.exists()) return "error: $base no existe"
        val total = runCatching {
            base.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
        return "${humano(total)}  ${base.absolutePath}"
    }

    private fun lineas(args: List<String>, desdeElFinal: Boolean): String {
        val n = args.firstOrNull { it.toIntOrNull() != null }?.toIntOrNull() ?: 10
        val f = args.firstOrNull { it.toIntOrNull() == null && !it.startsWith("-") }?.let { ruta(it) }
            ?: return "uso: ${if (desdeElFinal) "tail" else "head"} [-n] archivo"
        if (!f.isFile) return "error: ${f.name} no existe"
        if (f.length() > 500_000L) return "error: ${f.name} es muy grande"
        val todas = runCatching { f.readLines() }.getOrElse { return "error: ${it.message}" }
        val trozo = if (desdeElFinal) todas.takeLast(n.coerceIn(1, 500)) else todas.take(n.coerceIn(1, 500))
        return trozo.joinToString("\n")
    }

    private fun contar(args: List<String>): String {
        val f = args.firstOrNull { !it.startsWith("-") }?.let { ruta(it) }
            ?: return "uso: wc archivo"
        if (!f.isFile) return "error: ${f.name} no existe"
        val texto = runCatching { f.readText() }.getOrElse { return "error: ${it.message}" }
        val lineas = if (texto.isEmpty()) 0 else texto.lines().size
        val palabras = texto.split(Regex("\\s+")).count { it.isNotBlank() }
        return "$lineas líneas  $palabras palabras  ${texto.length} caracteres  ${f.name}"
    }

    private fun procesos(): String {
        val manager = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val lista = runCatching { manager.runningAppProcesses }.getOrNull().orEmpty()
        if (lista.isEmpty()) return "el sistema no deja ver los procesos de otras apps"
        return lista.sortedBy { it.processName }.joinToString("\n") { p ->
            "PID ${p.pid.toString().padEnd(7)} ${p.processName}"
        }
    }

    private fun red(): String {
        val salida = mutableListOf<String>()
        runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback }
                .forEach { tarjeta ->
                    tarjeta.inetAddresses.asSequence()
                        .filter { !it.isLoopbackAddress && it.address.size == 4 }
                        .forEach { ip -> salida.add("${tarjeta.name}: ${ip.hostAddress}") }
                }
        }
        return if (salida.isEmpty()) "sin red" else salida.joinToString("\n")
    }

    private fun aplicaciones(): String {
        val pm = ctx.packageManager
        return pm.getInstalledApplications(0)
            .map { "${pm.getApplicationLabel(it)}\t${it.packageName}" }
            .sorted()
            .take(300)
            .joinToString("\n")
    }

    private fun decir(texto: String): String {
        if (texto.isBlank()) return "uso: say texto"
        val motor = TextToSpeech(ctx) { estado ->
            if (estado == TextToSpeech.SUCCESS) {
                // Nothing to keep: the phone reads the text once and the engine closes.
            }
        }
        motor.language = Locale("es", "ES")
        motor.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                Handler(Looper.getMainLooper()).postDelayed({ runCatching { motor.shutdown() } }, 500)
            }

            @Deprecated("Motores antiguos")
            override fun onError(utteranceId: String?) = Unit
            override fun onError(utteranceId: String?, errorCode: Int) = Unit
        })
        motor.speak(texto.take(1_000), TextToSpeech.QUEUE_FLUSH, null, "tux_say")
        return "diciendo: ${texto.take(60)}"
    }

    private fun linterna(orden: String?): String {
        val camara = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = runCatching { camara.cameraIdList.firstOrNull { i ->
            camara.getCameraCharacteristics(i)
                .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } }.getOrNull() ?: return "este teléfono no tiene linterna"
        val encender = orden == null || orden == "on" || orden == "encender" || orden == "1"
        return runCatching {
            camara.setTorchMode(id, encender)
            if (encender) "linterna encendida" else "linterna apagada"
        }.getOrElse { "error: ${it.message}" }
    }

    private fun volumen(orden: String?): String {
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maximo = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val actual = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val nuevo = when {
            orden == null || orden == "ver" -> actual
            orden == "subir" -> (actual + 1).coerceAtMost(maximo)
            orden == "bajar" -> (actual - 1).coerceAtLeast(0)
            else -> orden.toIntOrNull()?.let { (it * maximo / 100).coerceIn(0, maximo) } ?: actual
        }
        if (nuevo != actual) audio.setStreamVolume(AudioManager.STREAM_MUSIC, nuevo, 0)
        return "volumen de música: ${nuevo * 100 / maximo}% ($nuevo/$maximo)"
    }

    private fun historial(): String {
        val guardado = ctx.getSharedPreferences("tux_terminal", Context.MODE_PRIVATE)
            .getString("historial", "").orEmpty()
        val lista = guardado.split("\n").filter { it.isNotBlank() }
        return if (lista.isEmpty()) "(sin historial)" else lista.takeLast(40).joinToString("\n")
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
            Comandos de Tux (vienen dentro de la app, no hace falta Termux).
            Archivos:
              ls [-l] · cd · pwd · cat · mkdir · rm [-r] · cp · mv · touch · echo texto > archivo
              grep texto archivo · find nombre [carpeta] · du [carpeta]
              head [-n] archivo · tail [-n] archivo · wc archivo
            Teléfono:
              df [-h] · free · date · uname -a · whoami · id · getprop [clave]
              ps · ip · apps · history · volume [0-100|subir|bajar] · torch [on|off]
              pm list packages · am start -n paquete/.Clase · am start -d url · open paquete
              termux-battery-status · termux-clipboard-get · termux-clipboard-set texto
              termux-toast texto · termux-vibrate [ms] · say texto
            También en español:
              ayuda · limpiar · listar · ver · crear · borrar · copiar · mover · tocar
              fecha · abrir · bateria · memoria · discos · procesos · red · aplicaciones
              decir · linterna · volumen · historial · portapapeles · vibrar · avisar
            Frases de red (también sin acentos):
              red · estado · datos · wifi · internet
              apaga los datos moviles · enciende los datos moviles
              apaga el wifi · enciende el wifi
              Sin root abren el panel de internet para que toques el interruptor.
              Con root o Shizuku lo cambian solas (svc data / svc wifi).
            Aviso y red:
              comandos (lista completa) · diagnostico · inicio · ping
            clear · help
            Lo demás va a un shell real: root, Shizuku o el de la app (solo su carpeta).
        """.trimIndent()

        /** `comandos`: every command the terminal knows, one per line. */
        val TODOS = """
            Comandos de Tux (todos). Escribe help para el resumen.

            ARCHIVOS
              ls [-l]            lista la carpeta
              cd [carpeta]       cambia de carpeta
              pwd                carpeta actual
              cat archivo        muestra el texto
              mkdir carpeta      crea una carpeta
              rm [-r] archivo    borra
              cp origen destino  copia
              mv origen destino  mueve o renombra
              touch archivo      crea un archivo vacío
              echo texto > archivo   escribe en un archivo
              grep texto archivo busca texto dentro
              find nombre [carpeta]  busca por nombre
              du [carpeta]       tamaño
              head [-n] archivo  primeras líneas
              tail [-n] archivo  últimas líneas
              wc archivo         líneas, palabras y letras

            TELÉFONO
              df [-h]            espacio de discos
              free               memoria RAM
              date               fecha y hora
              uname -a           versión de Android y modelo
              whoami             usuario
              id                 identificador
              getprop [clave]    datos del sistema
              ps                 procesos
              ip                 direcciones de red
              apps               aplicaciones instaladas
              history            órdenes anteriores
              volume [0-100|subir|bajar]
              torch [on|off]     linterna
              say texto          lo lee en voz alta
              pm list packages [-3]
              pm path paquete
              am start -n paquete/.Clase
              am start -d url    abre un enlace
              open paquete       abre una app
              settings ...       ajustes de Android (necesita root o Shizuku)

            TERMUX:API (dentro de la app)
              termux-battery-status
              termux-clipboard-get · termux-clipboard-set texto
              termux-toast texto · termux-vibrate [ms]
              termux-notification (usa Ajustes de Tux)

            RED
              datos moviles · wifi · red · estado · internet
              apaga los datos moviles · enciende los datos moviles
              apaga el wifi · enciende el wifi
              ping               prueba real de internet

            AYUDA Y ESTADO
              comandos           esta lista
              diagnostico        micrófono, accesibilidad, control, internet y modelo
              inicio             dice si Tux es la pantalla de inicio
              help · ayuda       resumen
              clear · limpiar    limpia la pantalla

            EN ESPAÑOL (lo mismo)
              listar · ver · leer · crear · carpeta · borrar · eliminar · copiar
              mover · renombrar · tocar · nuevo · fecha · hora · abrir
              bateria · memoria · discos · espacio · procesos · red · aplicaciones
              decir · hablar · linterna · volumen · historial · portapapeles
              vibrar · avisar · comprobar · revisar
        """.trimIndent()
    }
}
