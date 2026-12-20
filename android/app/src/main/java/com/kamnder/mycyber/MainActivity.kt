package com.kamnder.mycyber

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import com.kamnder.mycyber.ps4.Ps4LocalRuntime

/** First-party MY CYBER host. PS4 actions stay unavailable until the UI and host relay are wired. */
class MainActivity : Activity() {
    private var ps4Runtime: Ps4LocalRuntime? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val configuredUrl = BuildConfig.MY_CYBER_URL.trim()
        if (configuredUrl.isBlank()) {
            showMessage("MY CYBER\\n\\nعنوان لوحة MY CYBER لم يُضبط في إعداد البناء بعد.")
            return
        }
        val uri = runCatching { android.net.Uri.parse(configuredUrl) }.getOrNull()
        if (uri?.scheme != "https" || uri.host.isNullOrBlank()) {
            showMessage("MY CYBER\\n\\nعنوان HTTPS غير صالح.")
            return
        }

        // Own the local PS4 services for the lifetime of the on-site Android host.
        // No PSN secrets are passed to JavaScript or Firebase by this composition root.
        ps4Runtime = runCatching { Ps4LocalRuntime(applicationContext) }.getOrNull()

        val webView = WebView(this)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val target = request.url
                return target.scheme != "https" || target.host != uri.host
            }
        }
        setContentView(webView)
        webView.loadUrl(configuredUrl)
    }

    override fun onDestroy() {
        ps4Runtime?.close()
        ps4Runtime = null
        super.onDestroy()
    }

    private fun showMessage(message: String) {
        val view = TextView(this).apply {
            text = message
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }
        setContentView(view)
    }
}
