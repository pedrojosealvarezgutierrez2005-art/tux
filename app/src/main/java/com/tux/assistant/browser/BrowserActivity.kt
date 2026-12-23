package com.tux.assistant.browser

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import com.tux.assistant.tools.BrowserBridge

/** The browser that Tux drives. It is a normal WebView, so pages work as people expect. */
class BrowserActivity : ComponentActivity() {

    companion object {
        const val EXTRA_URL = "url"
    }

    private var webView: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val view = WebView(this)
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.userAgentString =
            "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0 Mobile Safari/537.36"
        view.webViewClient = WebViewClient()
        setContentView(view)
        webView = view
        BrowserBridge.attach(view)
        view.loadUrl(intent.getStringExtra(EXTRA_URL) ?: "https://duckduckgo.com")
    }

    override fun onDestroy() {
        webView?.let { BrowserBridge.detach(it) }
        webView?.destroy()
        webView = null
        super.onDestroy()
    }
}
