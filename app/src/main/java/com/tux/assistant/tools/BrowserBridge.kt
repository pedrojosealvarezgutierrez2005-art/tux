package com.tux.assistant.tools

import android.content.Context
import android.content.Intent
import android.webkit.WebView
import com.tux.assistant.browser.BrowserActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

/**
 * Tux's own browser. The model opens a page and then clicks and types in it, the
 * same way a person would.
 */
object BrowserBridge {

    @Volatile
    private var web: WebView? = null

    fun attach(view: WebView) {
        web = view
    }

    fun detach(view: WebView) {
        if (web === view) web = null
    }

    fun open(ctx: Context, url: String): String {
        val clean = if (url.startsWith("http")) url else "https://$url"
        val intent = Intent(ctx, BrowserActivity::class.java)
            .putExtra(BrowserActivity.EXTRA_URL, clean)
            .putExtra(BrowserActivity.EXTRA_INTERNO, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(intent)
            "Abrí $clean en el navegador de Tux. Usa browser_read para leer el texto."
        } catch (t: Throwable) {
            "No pude abrir el navegador: ${t.message}"
        }
    }

    suspend fun read(): String {
        val view = web ?: return "El navegador de Tux no está abierto. Usa browser_open primero."
        val text = js(view, "document.body ? document.body.innerText : ''")
        return if (text.isBlank()) "La página no tiene texto visible todavía." else text.take(2000)
    }

    suspend fun click(label: String): String {
        val view = web ?: return "El navegador de Tux no está abierto."
        val needle = JSONObject.quote(label.lowercase())
        val script = """
            (function(){
              var t = $needle;
              var els = document.querySelectorAll('a,button,[role=button],input[type=submit],summary,li');
              for (var i = 0; i < els.length; i++) {
                var e = els[i];
                var s = ((e.innerText || e.value || e.getAttribute('aria-label') || '') + '').toLowerCase();
                if (s.indexOf(t) >= 0) { e.scrollIntoView({block:'center'}); e.click(); return 'ok: ' + s.slice(0,60); }
              }
              return 'no encontrado';
            })()
        """.trimIndent()
        val result = js(view, script)
        return when {
            result.startsWith("ok") -> "Pulsé \"$label\"."
            else -> "No encontré \"$label\" en la página. Usa browser_read para ver el texto."
        }
    }

    suspend fun type(text: String): String {
        val view = web ?: return "El navegador de Tux no está abierto."
        val value = JSONObject.quote(text)
        val script = """
            (function(){
              var el = document.activeElement;
              if (!el || !(el.tagName === 'INPUT' || el.tagName === 'TEXTAREA')) {
                el = document.querySelector('input[type=search], input[type=text], textarea, input');
              }
              if (!el) return 'sin campo';
              el.focus();
              el.value = $value;
              el.dispatchEvent(new Event('input', {bubbles:true}));
              el.dispatchEvent(new Event('change', {bubbles:true}));
              return 'ok';
            })()
        """.trimIndent()
        val result = js(view, script)
        return if (result == "ok") "Escribí el texto en la página." else "No hay un campo de texto en la página."
    }

    private suspend fun js(view: WebView, code: String): String = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            try {
                view.evaluateJavascript(code) { raw ->
                    continuation.resume(unquote(raw))
                }
            } catch (t: Throwable) {
                continuation.resume("")
            }
        }
    }

    private fun unquote(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        return try {
            JSONArray("[$raw]").getString(0)
        } catch (t: Throwable) {
            raw
        }
    }
}
