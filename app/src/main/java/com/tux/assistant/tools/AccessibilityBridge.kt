package com.tux.assistant.tools

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.tux.assistant.acc.TuxAccessibilityService
import java.util.Locale

/**
 * The hands and eyes of Tux. Every call returns a short sentence that the model
 * reads, so it knows if the action worked.
 */
object AccessibilityBridge {

    @Volatile
    var service: TuxAccessibilityService? = null

    private const val NO_SERVICE =
        "La accesibilidad de Tux está apagada. Actívala en Ajustes > Accesibilidad > Tux > Control del teléfono."

    fun isReady(): Boolean = service != null

    fun readScreen(): String {
        val svc = service ?: return NO_SERVICE
        val root = svc.rootInActiveWindow ?: return "No puedo leer la pantalla ahora mismo."
        val out = StringBuilder()
        val counter = intArrayOf(0)
        walk(root, out, counter)
        return if (out.isBlank()) "La pantalla no tiene texto legible." else out.toString().take(4000)
    }

    private fun walk(node: AccessibilityNodeInfo, out: StringBuilder, counter: IntArray) {
        if (counter[0] > 220) return
        counter[0]++

        val text = node.text?.toString()?.trim()
        val desc = node.contentDescription?.toString()?.trim()
        val label = when {
            !text.isNullOrBlank() -> text
            !desc.isNullOrBlank() -> desc
            else -> null
        }
        val rect = Rect()
        node.getBoundsInScreen(rect)

        if (!label.isNullOrBlank() || node.isEditable) {
            out.append("- ")
            if (!label.isNullOrBlank()) out.append('"').append(label.take(120)).append('"')
            if (node.isEditable) out.append(" [campo de texto]")
            if (node.isClickable) out.append(" [pulsable]")
            if (node.isScrollable) out.append(" [lista]")
            out.append(" @").append(rect.centerX()).append(',').append(rect.centerY()).append('\n')
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            walk(child, out, counter)
        }
    }

    fun tapText(text: String): String {
        val svc = service ?: return NO_SERVICE
        val root = svc.rootInActiveWindow ?: return "No puedo ver la pantalla ahora."
        val target = findNode(root) { node ->
            val nodeText = node.text?.toString().orEmpty()
            val nodeDesc = node.contentDescription?.toString().orEmpty()
            (nodeText.contains(text, true) || nodeDesc.contains(text, true))
        } ?: return "No encontré \"$text\" en la pantalla. Usa read_screen para ver qué hay."

        var clickable: AccessibilityNodeInfo? = target
        var hops = 0
        while (clickable != null && !clickable.isClickable && hops < 6) {
            clickable = clickable.parent
            hops++
        }
        if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return "Pulsé \"$text\"."
        }
        val rect = Rect()
        target.getBoundsInScreen(rect)
        if (rect.width() > 0) {
            tap(rect.centerX(), rect.centerY())
            return "Pulsé \"$text\" por posición."
        }
        return "Encontré \"$text\" pero no pude pulsarlo."
    }

    fun tap(x: Int, y: Int): String {
        val svc = service ?: return NO_SERVICE
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        val done = svc.dispatchGesture(gesture, null, null)
        return if (done) "Toqué en $x,$y." else "No pude tocar en $x,$y."
    }

    fun typeText(ctx: Context, text: String): String {
        val svc = service ?: return NO_SERVICE
        val root = svc.rootInActiveWindow ?: return "No puedo ver la pantalla ahora."
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: findNode(root) { it.isEditable }

        if (field != null) {
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            if (field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                return "Escribí el texto."
            }
            val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("tux", text))
            field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            if (field.performAction(AccessibilityNodeInfo.ACTION_PASTE)) return "Pegué el texto."
        }
        return "No hay un campo de texto activo. Pulsa el campo primero con tap_text."
    }

    fun swipe(direction: String): String {
        val svc = service ?: return NO_SERVICE
        val metrics = svc.resources.displayMetrics
        val w = metrics.widthPixels.toFloat()
        val h = metrics.heightPixels.toFloat()
        val path = Path()
        when (direction.lowercase(Locale.ROOT)) {
            "arriba", "up" -> {
                path.moveTo(w / 2, h * 0.75f); path.lineTo(w / 2, h * 0.25f)
            }
            "abajo", "down" -> {
                path.moveTo(w / 2, h * 0.25f); path.lineTo(w / 2, h * 0.75f)
            }
            "izquierda", "left" -> {
                path.moveTo(w * 0.85f, h / 2); path.lineTo(w * 0.15f, h / 2)
            }
            else -> {
                path.moveTo(w * 0.15f, h / 2); path.lineTo(w * 0.85f, h / 2)
            }
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 280))
            .build()
        val done = svc.dispatchGesture(gesture, null, null)
        return if (done) "Deslicé hacia $direction." else "No pude deslizar."
    }

    fun press(key: String): String {
        val svc = service ?: return NO_SERVICE
        val action = when (key.lowercase(Locale.ROOT)) {
            "atras", "back" -> AccessibilityService.GLOBAL_ACTION_BACK
            "inicio", "home" -> AccessibilityService.GLOBAL_ACTION_HOME
            "recientes", "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
            "notificaciones", "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            else -> return "Tecla no válida: $key"
        }
        svc.performGlobalAction(action)
        return "Pulsé $key."
    }

    private fun findNode(
        root: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 500) {
            val node = queue.removeFirst()
            visited++
            if (predicate(node)) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
        }
        return null
    }
}
