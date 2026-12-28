package com.tux.assistant.core

import android.content.Context
import com.tux.assistant.terminal.Salida
import com.tux.assistant.terminal.TerminalEnv
import com.tux.assistant.tools.AccessibilityBridge
import com.tux.assistant.tools.AppControl
import com.tux.assistant.tools.BrowserBridge
import com.tux.assistant.tools.DeviceTools
import com.tux.assistant.tools.Notes
import com.tux.assistant.tools.WebTools
import java.util.Locale

/**
 * Orders in Spanish that Tux obeys without the model. A 0.5B model does not know
 * how to call tools, so these sentences run here first: open an app, search, read
 * the screen, tap, change the volume or the network. Null means "no order here",
 * and then the model answers.
 */
class Ordenes(private val ctx: Context) {

    private val terminal by lazy { TerminalEnv(ctx) }

    @Suppress("ReturnCount")
    suspend fun responder(texto: String): String? {
        val t = plano(texto)
        if (t.isEmpty()) return null

        // Cerrar o no tocar nada: son preguntas, no órdenes.
        if (t.startsWith("como ") || t.startsWith("que es ") || t.startsWith("por que ")) return null

        red(t)?.let { return it }
        alarma(t)?.let { return it }
        linterna(t)?.let { return it }
        volumen(t)?.let { return it }

        if (t.startsWith("lee la pantalla") || t == "que hay en la pantalla" || t == "mira la pantalla") {
            return AccessibilityBridge.readScreen()
        }
        if (t.startsWith("pulsa ") || t.startsWith("toca ")) {
            val que = t.removePrefix("pulsa ").removePrefix("toca ").trim()
            if (que.isNotBlank()) return AccessibilityBridge.tapText(que)
        }
        if (t.startsWith("escribe ")) {
            val que = texto.substringAfter("escribe ", "").trim()
            if (que.isNotBlank()) return AccessibilityBridge.typeText(ctx, que)
        }
        if (t.startsWith("desliza")) {
            val hacia = listOf("arriba", "abajo", "izquierda", "derecha").firstOrNull { t.contains(it) }
            if (hacia != null) return AccessibilityBridge.swipe(hacia)
        }
        tecla(t)?.let { return it }
        if (t.startsWith("recuerda ") || t.startsWith("apunta ")) {
            val dato = texto.substringAfter(' ', "").trim()
            if (dato.isNotBlank()) return Notes.save(ctx, dato)
        }
        if (t == "que recuerdas" || t == "mis notas" || t == "recuerdos") return Notes.read(ctx)
        if (t.startsWith("bateria") || t == "cuanta bateria") return texto(terminal.ejecutar("bateria"))

        buscar(t, texto)?.let { return it }
        abrir(t, texto)?.let { return it }
        return null
    }

    /** "busca ...", "búscame ...", "investiga ...". */
    private suspend fun buscar(t: String, original: String): String? {
        val prefijo = listOf("busca ", "buscame ", "buscar ", "investiga ", "googlea ")
            .firstOrNull { t.startsWith(it) } ?: return null
        val consulta = original.trim().substringAfter(' ', "").trim()
        if (consulta.isBlank()) return null
        return "Buscando «$consulta»…\n" + WebTools.search(consulta)
    }

    /** "abre X": a web address goes to the browser, anything else is an app. */
    private fun abrir(t: String, original: String): String? {
        val resto = listOf("abre ", "abrir ", "lanza ", "entra en ")
            .firstOrNull { t.startsWith(it) }?.let { t.removePrefix(it).trim() } ?: return null
        if (resto.isBlank()) return null
        val nombre = original.trim().takeLast(resto.length).trim()
        val url = Regex("""(https?://\S+|www\.\S+|\S+\.(com|es|org|net|io|gov)(/\S*)?)""")
            .find(resto)?.value
        return if (url != null) BrowserBridge.open(ctx, url) else AppControl.open(ctx, nombre)
    }

    /** Wi-Fi and mobile data: the terminal already knows how to do it. */
    private suspend fun red(t: String): String? {
        val claves = listOf("wifi", "datos", "internet")
        if (claves.none { t.contains(it) }) return null
        if (t.startsWith("que ") || t.contains("cuanto")) return null
        val orden = when {
            t.contains("apaga") || t.contains("desactiva") || t.contains("quita") -> "apaga"
            t.contains("enciende") || t.contains("activa") || t.contains("prende") -> "enciende"
            else -> return texto(terminal.ejecutar("estado"))
        }
        val que = if (t.contains("wifi")) "el wifi" else "los datos moviles"
        return texto(terminal.ejecutar("$orden $que"))
    }

    private fun alarma(t: String): String? {
        if (!t.contains("alarma")) return null
        val m = Regex("""(\d{1,2})[:.h ]\s*(\d{2})?""").find(t) ?: return null
        val hora = m.groupValues[1].toIntOrNull() ?: return null
        val minuto = m.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        if (hora !in 0..23 || minuto !in 0..59) return null
        return DeviceTools.setAlarm(ctx, hora, minuto, "Tux")
    }

    private fun linterna(t: String): String? {
        if (!t.contains("linterna") && !t.contains("flash")) return null
        val on = !(t.contains("apaga") || t.contains("quita") || t.contains("desactiva"))
        return DeviceTools.torch(ctx, on)
    }

    private suspend fun volumen(t: String): String? {
        if (!t.contains("volumen")) return null
        val accion = when {
            t.contains("sube") || t.contains("subir") || t.contains("mas alto") -> "subir"
            t.contains("baja") || t.contains("bajar") || t.contains("mas bajo") -> "bajar"
            t.contains("silencio") || t.contains("silencia") || t.contains("mute") -> "silenciar"
            else -> return texto(terminal.ejecutar("volumen"))
        }
        return DeviceTools.volume(ctx, accion)
    }

    private fun tecla(t: String): String? = when {
        t == "atras" || t == "vuelve atras" || t == "boton atras" -> AccessibilityBridge.press("atras")
        t == "inicio" || t == "ve al inicio" || t == "boton inicio" -> AccessibilityBridge.press("inicio")
        t.contains("recientes") || t.contains("apps abiertas") -> AccessibilityBridge.press("recientes")
        t.contains("notificaciones") -> AccessibilityBridge.press("notificaciones")
        else -> null
    }

    private suspend fun texto(salida: Salida): String =
        when (salida) {
            is Salida.Texto -> salida.texto
            Salida.Limpiar -> "hecho"
        }

    private fun plano(texto: String): String = texto
        .lowercase(Locale.getDefault())
        .replace("á", "a").replace("é", "e").replace("í", "i")
        .replace("ó", "o").replace("ú", "u").replace("ü", "u")
        .trim()
        .trim('¿', '¡', '?', '!', '.', ',')
        .trim()
}
