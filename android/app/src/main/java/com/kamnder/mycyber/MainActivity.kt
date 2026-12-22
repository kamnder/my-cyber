package com.kamnder.mycyber

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import org.json.JSONObject

/** MY CYBER phone host. Native local storage/timer survives WebView recreation. */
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
        webView.addJavascriptInterface(LocalOperationsBridge(), "MyCyberLocal")
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val target = request.url
                return target.scheme != "https" || target.host != uri.host
            }
        }
        setContentView(webView)
        webView.loadUrl(configuredUrl)
        if (LocalStore.get(this).activeSessions().isNotEmpty()) SessionTimerService.start(this)
    }

    private inner class LocalOperationsBridge {
        @JavascriptInterface
        fun startSession(deviceName: String, durationMinutes: Int, hourlyRatePiasters: Long): String = try {
            val duration = durationMinutes.takeIf { it > 0 }
            val session = LocalStore.get(this@MainActivity)
                .startSession(deviceName.trim(), duration, hourlyRatePiasters)
            SessionTimerService.start(this@MainActivity)
            val tvResult = runCatching {
                TvLocalClient.findByDeviceName(this@MainActivity, deviceName.trim())?.let {
                    TvLocalClient.command(it, "SET_ACTIVE")
                }
            }.isSuccess
            JSONObject().put("ok", true).put("sessionId", session.id)
                .put("startedAt", session.startedAt).put("endsAt", session.endsAt ?: JSONObject.NULL)
                .put("screenCommandSent", tvResult).toString()
        } catch (error: Exception) {
            JSONObject().put("ok", false).put("error", error.message ?: "LOCAL_START_FAILED").toString()
        }

        @JavascriptInterface
        fun finishSession(sessionId: String): String = try {
            val finished = LocalStore.get(this@MainActivity).finishSession(sessionId)
                ?: throw IllegalStateException("الجلسة غير نشطة أو تم إنهاؤها بالفعل.")
            val screenResult = runCatching {
                TvLocalClient.findByDeviceName(this@MainActivity, finished.optString("deviceName"))?.let {
                    TvLocalClient.command(it, "SET_BLACK")
                }
            }.isSuccess
            JSONObject().put("ok", true).put("session", finished)
                .put("screenCommandSent", screenResult).toString()
        } catch (error: Exception) {
            JSONObject().put("ok", false).put("error", error.message ?: "LOCAL_FINISH_FAILED").toString()
        }

        @JavascriptInterface
        fun getSessions(): String = LocalStore.get(this@MainActivity).sessionsJson()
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
