package com.tux.assistant.browser

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import com.tux.assistant.tools.BrowserBridge

/**
 * The browser of Tux. A normal page opens in Firefox when the phone has it, because
 * that is what people asked for. Pages that Tux drives with its tools use the
 * internal WebView, which is the only one the assistant can read and click.
 */
class BrowserActivity : ComponentActivity() {

    companion object {
        const val EXTRA_URL = "url"

        /** Set by the tools: the assistant needs its own WebView to read the page. */
        const val EXTRA_INTERNO = "interno"
        private const val FIREFOX = "org.mozilla.firefox"
    }

    private var webView: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(EXTRA_URL) ?: "https://duckduckgo.com"
        val interno = intent.getBooleanExtra(EXTRA_INTERNO, false)

        if (!interno && abrirEnFirefox(url)) {
            finish()
            return
        }

        val view = WebView(this)
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.userAgentString =
            "Mozilla/5.0 (Android 11; Mobile; rv:128.0) Gecko/128.0 Firefox/128.0"
        view.webViewClient = WebViewClient()
        setContentView(view)
        webView = view
        BrowserBridge.attach(view)
        view.loadUrl(url)
    }

    /** True when Firefox took the page. */
    private fun abrirEnFirefox(url: String): Boolean {
        val limpia = if (url.startsWith("http")) url else "https://$url"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(limpia)).setPackage(FIREFOX)
        val hay = packageManager.resolveActivity(intent, 0) != null
        if (!hay) return false
        return runCatching {
            startActivity(intent)
            true
        }.getOrDefault(false)
    }

    override fun onDestroy() {
        webView?.let { BrowserBridge.detach(it) }
        webView?.destroy()
        webView = null
        super.onDestroy()
    }
}
