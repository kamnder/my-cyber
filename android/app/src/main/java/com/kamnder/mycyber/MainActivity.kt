package com.kamnder.mycyber

import android.app.Activity
import android.app.AlertDialog
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/** MY CYBER phone host: dashboard plus local Wi-Fi Smart TV pairing and controls. */
class MainActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()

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
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val target = request.url
                return target.scheme != "https" || target.host != uri.host
            }
        }

        val root = FrameLayout(this)
        root.addView(webView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(8, 8, 8, 8)
            setBackgroundColor(0xdd15191f.toInt())
        }
        controls.addView(Button(this).apply {
            text = "ربط شاشة"
            setOnClickListener { showPairDialog() }
        })
        controls.addView(Button(this).apply {
            text = "التحكم بالشاشات"
            setOnClickListener { showTvList() }
        })
        val margin = (12 * resources.displayMetrics.density).toInt()
        root.addView(controls, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.END
        ).apply { setMargins(margin, margin, margin, margin) })
        setContentView(root)
        webView.loadUrl(configuredUrl)
    }

    private fun showPairDialog() {
        val host = EditText(this).apply {
            hint = "عنوان IP الظاهر على شاشة التلفزيون"
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        val pin = EditText(this).apply {
            hint = "رمز الاقتران من الشاشة (6 أرقام)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 12, 40, 0)
            addView(host)
            addView(pin)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("ربط شاشة MY CYBER TV")
            .setMessage("تأكد أن الهاتف والشاشة متصلان بنقطة اتصال الهاتف نفسها. لا يلزم إنترنت أو بيانات موبايل.")
            .setView(layout)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("اقتران", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val address = host.text.toString().trim()
                val code = pin.text.toString().trim()
                if (address.isBlank() || !code.matches(Regex("^[0-9]{6}$"))) {
                    Toast.makeText(this, "أدخل IP ورمز الاقتران المكوّن من 6 أرقام.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                io.execute {
                    try {
                        val tv = TvLocalClient.pair(address, code)
                        TvLocalClient.save(this, tv)
                        runOnUiThread {
                            dialog.dismiss()
                            Toast.makeText(this, "تم الاقتران محلياً مع الشاشة $address.", Toast.LENGTH_LONG).show()
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                            Toast.makeText(this, "فشل الاقتران: ${error.message ?: "تحقق من الشبكة والرمز"}.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun showTvList() {
        val tvs = TvLocalClient.load(this)
        if (tvs.isEmpty()) {
            Toast.makeText(this, "لا توجد شاشات مقترنة بعد.", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("اختر الشاشة")
            .setItems(tvs.map { "${it.name} • ${it.host}" }.toTypedArray()) { _, index ->
                showTvActions(tvs[index])
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun showTvActions(tv: LocalTv) {
        val actions = arrayOf("إظهار الشاشة", "تحويل إلى شاشة سوداء", "فحص الاتصال")
        AlertDialog.Builder(this)
            .setTitle(tv.name)
            .setItems(actions) { _, index ->
                val command = when (index) {
                    0 -> "SET_ACTIVE"
                    1 -> "SET_BLACK"
                    else -> "GET_STATE"
                }
                io.execute {
                    try {
                        val state = TvLocalClient.command(tv, command)
                        runOnUiThread {
                            Toast.makeText(this, "وصل تأكيد من الشاشة: $state", Toast.LENGTH_LONG).show()
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            Toast.makeText(this, "تعذر الاتصال بالشاشة: ${error.message ?: "تحقق من Wi-Fi"}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    override fun onDestroy() {
        io.shutdownNow()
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
