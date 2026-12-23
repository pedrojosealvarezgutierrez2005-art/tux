package com.tux.assistant.core

import android.content.Context
import com.suhel.llamabro.conversation.Conversation
import com.tux.assistant.tools.AccessibilityBridge
import com.tux.assistant.tools.AppControl
import com.tux.assistant.tools.BrowserBridge
import com.tux.assistant.tools.DeviceTools
import com.tux.assistant.tools.Notes
import com.tux.assistant.tools.Shell
import com.tux.assistant.tools.WebTools

/**
 * Every capability of Tux, written once and offered to the model as a tool with
 * a JSON Schema. A tool returns text: the model reads it and decides the next step.
 */
class ToolRegistry(private val ctx: Context) {

    fun register(b: Conversation.Builder) {

        b.tool(
            "web_search",
            "Busca en internet y devuelve los mejores resultados con su enlace. Úsalo para cualquier dato actual.",
            """{"type":"object","properties":{"query":{"type":"string","description":"lo que se busca"}},"required":["query"]}""",
        ) { args -> WebTools.search(args.string("query")) }

        b.tool(
            "open_url",
            "Descarga una página web y devuelve su texto, para leerla sin abrirla.",
            """{"type":"object","properties":{"url":{"type":"string"}},"required":["url"]}""",
        ) { args -> WebTools.readPage(args.string("url")) }

        b.tool(
            "browser_open",
            "Abre el navegador propio de Tux en una dirección. Después puedes leer y pulsar dentro de la página.",
            """{"type":"object","properties":{"url":{"type":"string"}},"required":["url"]}""",
        ) { args -> BrowserBridge.open(ctx, args.string("url")) }

        b.tool(
            "browser_read",
            "Devuelve el texto visible de la página abierta en el navegador de Tux.",
            """{"type":"object","properties":{}}""",
        ) { BrowserBridge.read() }

        b.tool(
            "browser_click",
            "Pulsa un enlace o botón de la página abierta en el navegador de Tux, por su texto visible.",
            """{"type":"object","properties":{"text":{"type":"string"}},"required":["text"]}""",
        ) { args -> BrowserBridge.click(args.string("text")) }

        b.tool(
            "browser_type",
            "Escribe en el campo de texto activo de la página abierta en el navegador de Tux.",
            """{"type":"object","properties":{"text":{"type":"string"}},"required":["text"]}""",
        ) { args -> BrowserBridge.type(args.string("text")) }

        b.tool(
            "open_app",
            "Abre una aplicación instalada por su nombre, por ejemplo WhatsApp o Ajustes.",
            """{"type":"object","properties":{"name":{"type":"string"}},"required":["name"]}""",
        ) { args -> AppControl.open(ctx, args.string("name")) }

        b.tool(
            "read_screen",
            "Lee la pantalla actual: textos, botones y campos, con sus posiciones.",
            """{"type":"object","properties":{}}""",
        ) { AccessibilityBridge.readScreen() }

        b.tool(
            "tap_text",
            "Pulsa el elemento de la pantalla que contiene ese texto.",
            """{"type":"object","properties":{"text":{"type":"string"}},"required":["text"]}""",
        ) { args -> AccessibilityBridge.tapText(args.string("text")) }

        b.tool(
            "tap_xy",
            "Pulsa un punto exacto de la pantalla, en píxeles.",
            """{"type":"object","properties":{"x":{"type":"integer"},"y":{"type":"integer"}},"required":["x","y"]}""",
        ) { args -> AccessibilityBridge.tap(args.int("x"), args.int("y")) }

        b.tool(
            "type_text",
            "Escribe texto en el campo que tiene el foco.",
            """{"type":"object","properties":{"text":{"type":"string"}},"required":["text"]}""",
        ) { args -> AccessibilityBridge.typeText(ctx, args.string("text")) }

        b.tool(
            "swipe",
            "Desliza la pantalla: arriba, abajo, izquierda o derecha.",
            """{"type":"object","properties":{"direction":{"type":"string","enum":["arriba","abajo","izquierda","derecha"]}},"required":["direction"]}""",
        ) { args -> AccessibilityBridge.swipe(args.string("direction")) }

        b.tool(
            "press",
            "Pulsa una tecla del sistema: atras, inicio, recientes o notificaciones.",
            """{"type":"object","properties":{"key":{"type":"string","enum":["atras","inicio","recientes","notificaciones"]}},"required":["key"]}""",
        ) { args -> AccessibilityBridge.press(args.string("key")) }

        b.tool(
            "volume",
            "Cambia el volumen del teléfono: subir, bajar o silenciar.",
            """{"type":"object","properties":{"action":{"type":"string","enum":["subir","bajar","silenciar"]}},"required":["action"]}""",
        ) { args -> DeviceTools.volume(ctx, args.string("action")) }

        b.tool(
            "torch",
            "Enciende o apaga la linterna.",
            """{"type":"object","properties":{"on":{"type":"boolean"}},"required":["on"]}""",
        ) { args -> DeviceTools.torch(ctx, args.boolean("on")) }

        b.tool(
            "set_alarm",
            "Pone una alarma a una hora concreta.",
            """{"type":"object","properties":{"hour":{"type":"integer"},"minute":{"type":"integer"},"label":{"type":"string"}},"required":["hour","minute"]}""",
        ) { args ->
            DeviceTools.setAlarm(
                ctx,
                args.int("hour"),
                args.int("minute"),
                if (args.has("label")) args.string("label") else "Tux",
            )
        }

        b.tool(
            "remember",
            "Guarda un dato del usuario para recordarlo en el futuro.",
            """{"type":"object","properties":{"fact":{"type":"string"}},"required":["fact"]}""",
        ) { args -> Notes.save(ctx, args.string("fact")) }

        b.tool(
            "recall",
            "Lee los datos que el usuario pidió recordar.",
            """{"type":"object","properties":{}}""",
        ) { Notes.read(ctx) }

        b.tool(
            "shell",
            "Ejecuta un comando de shell en el teléfono. Necesita root o Shizuku.",
            """{"type":"object","properties":{"command":{"type":"string"}},"required":["command"]}""",
        ) { args -> Shell.run(args.string("command")) }
    }
}
