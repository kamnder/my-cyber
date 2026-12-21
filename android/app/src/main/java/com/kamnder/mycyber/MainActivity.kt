package com.kamnder.mycyber

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import org.json.JSONObject

/** MY CYBER phone host: all screen registration and controls live in the web system UI. */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val configuredUrl = BuildConfig.MY_CYBER_URL.trim()
        val uri = runCatching { Uri.parse(configuredUrl) }.getOrNull()
        if (uri?.scheme != "https" || uri.host.isNullOrBlank()) {
            showMessage("MY CYBER\n\nعنوان لوحة HTTPS غير مضبوط في إعداد البناء.")
            return
        }
        val webView = WebView(this)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        webView.addJavascriptInterface(LocalTvJavascriptBridge(), "MyCyberTV")
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val target = request.url
                return target.scheme != "https" || target.host != uri.host
            }
        }
        setContentView(webView)
        webView.loadUrl(configuredUrl)
    }

    private inner class LocalTvJavascriptBridge {
        @JavascriptInterface
        fun pairScreen(host: String, pin: String, deviceName: String): String = try {
            val tv = TvLocalClient.pair(host.trim(), pin.trim(), deviceName.trim())
            TvLocalClient.save(this@MainActivity, tv)
            JSONObject().put("ok", true).put("deviceName", tv.deviceName).toString()
        } catch (error: Exception) {
            JSONObject().put("ok", false).put("error", error.message ?: "PAIRING_FAILED").toString()
        }

        @JavascriptInterface
        fun controlScreen(deviceName: String, action: String): String = try {
            require(action == "SET_ACTIVE" || action == "SET_BLACK" || action == "GET_STATE")
            val tv = TvLocalClient.findByDeviceName(this@MainActivity, deviceName)
                ?: throw IllegalStateException("الشاشة غير مقترنة بهذا الهاتف.")
            val state = TvLocalClient.command(tv, action)
            JSONObject().put("ok", true).put("state", state).toString()
        } catch (error: Exception) {
            JSONObject().put("ok", false).put("error", error.message ?: "COMMAND_FAILED").toString()
        }

        @JavascriptInterface
        fun setScreenState(deviceName: String, active: Boolean): Boolean = try {
            val tv = TvLocalClient.findByDeviceName(this@MainActivity, deviceName) ?: return false
            TvLocalClient.command(tv, if (active) "SET_ACTIVE" else "SET_BLACK")
            true
        } catch (_: Exception) { false }
    }

    private fun showMessage(message: String) {
        setContentView(TextView(this).apply {
            text = message
            textSize = 18f
            gravity = android.view.Gravity.CENTER
            setPadding(32, 32, 32, 32)
        })
    }
}
