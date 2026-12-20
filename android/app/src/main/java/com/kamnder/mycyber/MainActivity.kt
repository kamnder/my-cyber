package com.kamnder.mycyber

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.kamnder.mycyber.ps4.Ps4LocalRuntime

/** First-party MY CYBER host. Firebase credentials stay in the native login flow. */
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

        initializePs4Host()
    }

    private fun initializePs4Host() {
        if (BuildConfig.FIREBASE_ANDROID_APP_ID.isBlank()) {
            Toast.makeText(
                this,
                "ربط PS4 السحابي ينتظر تسجيل تطبيق Android داخل Firebase.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        if (BuildConfig.MY_CYBER_SHOP_ID.isBlank()) {
            Toast.makeText(
                this,
                "يلزم ضبط معرّف المحل لتشغيل استقبال أوامر PS4.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val runtime = runCatching {
            Ps4LocalRuntime(applicationContext, BuildConfig.MY_CYBER_SHOP_ID)
        }.getOrElse {
            Toast.makeText(this, "تعذر تهيئة اتصال المحل.", Toast.LENGTH_LONG).show()
            return
        }
        ps4Runtime = runtime

        if (runtime.hasAuthenticatedMember()) {
            runtime.startCommandListener {
                runOnUiThread {
                    Toast.makeText(this, "تعذر استقبال أوامر PS4.", Toast.LENGTH_LONG).show()
                }
            }
        } else {
            showAgentSignIn(runtime)
        }
    }

    private fun showAgentSignIn(runtime: Ps4LocalRuntime) {
        val email = EditText(this).apply {
            hint = "البريد الإلكتروني لحساب عضو المحل"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        val password = EditText(this).apply {
            hint = "كلمة المرور"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 12, 48, 0)
            addView(email)
            addView(password)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("تسجيل دخول جهاز المحل")
            .setMessage("استخدم حساب عضو مخوّل في هذا المحل. كلمة المرور لا تُحفظ في التطبيق.")
            .setView(layout)
            .setNegativeButton("لاحقاً", null)
            .setPositiveButton("تسجيل الدخول", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val mail = email.text.toString().trim()
                val pass = password.text.toString()
                if (mail.isBlank() || pass.isEmpty()) {
                    Toast.makeText(this, "أدخل البريد وكلمة المرور.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                runtime.signIn(mail, pass) { error ->
                    runOnUiThread {
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                        if (error == null) {
                            password.text?.clear()
                            dialog.dismiss()
                            Toast.makeText(this, "تم تسجيل دخول جهاز المحل.", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(this, "تعذر تسجيل الدخول أو تشغيل استقبال الأوامر.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    override fun onPause() {
        ps4Runtime?.releaseControlsOnBackground()
        super.onPause()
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
