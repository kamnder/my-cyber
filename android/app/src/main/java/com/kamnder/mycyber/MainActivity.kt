package com.kamnder.mycyber

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.FrameLayout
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
    private var serviceBound = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val local = binder as? Ps4CommandService.LocalBinder ?: return
            val runtime = local.runtime() ?: run {
                Toast.makeText(this@MainActivity, "تعذر تهيئة اتصال PS4 المحلي.", Toast.LENGTH_LONG).show()
                return
            }
            ps4Runtime = runtime
            if (!runtime.hasAuthenticatedMember()) {
                showAgentSignIn(runtime)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            ps4Runtime = null
            serviceBound = false
        }
    }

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
        val root = FrameLayout(this)
        root.addView(webView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        val pairButton = Button(this).apply {
            text = "إعداد PS4"
            textSize = 12f
            setOnClickListener {
                val runtime = ps4Runtime
                if (runtime == null || !runtime.hasAuthenticatedMember()) {
                    Toast.makeText(this@MainActivity, "سجّل دخول جهاز المحل أولاً.", Toast.LENGTH_SHORT).show()
                } else showPs4PairingSetup(runtime)
            }
        }
        val margin = (16 * resources.displayMetrics.density).toInt()
        root.addView(pairButton, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.END
        ).apply { setMargins(margin, margin, margin, margin) })
        setContentView(root)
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

        val serviceIntent = Intent(this, Ps4CommandService::class.java).apply {
            putExtra(Ps4CommandService.EXTRA_SHOP_ID, BuildConfig.MY_CYBER_SHOP_ID)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            serviceBound = bindService(serviceIntent, serviceConnection, Context.BIND_AUTO_CREATE)
        } catch (_: Exception) {
            Toast.makeText(this, "تعذر تشغيل خدمة اتصال PS4 في الخلفية.", Toast.LENGTH_LONG).show()
        }
    }

    private fun showPs4PairingSetup(runtime: Ps4LocalRuntime) {
        runtime.listPs4Devices { devices, error ->
            runOnUiThread {
                if (error != null) {
                    Toast.makeText(this, "تعذر تحميل أجهزة PS4 من المحل.", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                if (devices.isEmpty()) {
                    Toast.makeText(this, "أضف جهازاً من نوع PS4 في لوحة MY CYBER أولاً.", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                AlertDialog.Builder(this).setTitle("اختر جهاز PS4 في المحل")
                    .setItems(devices.map { it.second }.toTypedArray()) { _, index -> showPs4PairCredentials(runtime, devices[index]) }
                    .setNegativeButton("إلغاء", null).show()
            }
        }
    }

    private fun showPs4PairCredentials(runtime: Ps4LocalRuntime, device: Pair<String, String>) {
        val accountId = EditText(this).apply {
            hint = "PSN Account ID بصيغة 16 خانة Hex"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        val pin = EditText(this).apply { hint = "رمز الاقتران الظاهر على PS4"; inputType = InputType.TYPE_CLASS_NUMBER }
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 12, 48, 0); addView(accountId); addView(pin) }
        val dialog = AlertDialog.Builder(this).setTitle("اقتران " + device.second)
            .setMessage("افتح إعدادات Remote Play على PS4 واختر إضافة جهاز. أدخل معرّف حساب PSN بصيغة Hex ورمز الاقتران الظاهر على الشاشة. تحفظ بيانات الاقتران محلياً داخل Android Keystore.")
            .setView(layout).setNegativeButton("إلغاء", null).setPositiveButton("اكتشاف الجهاز", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val account = accountId.text.toString().trim()
                val code = pin.text.toString().trim()
                if (!account.matches(Regex("^[0-9a-fA-F]{16}$")) || !code.matches(Regex("^[0-9]{8}$"))) {
                    Toast.makeText(this, "تحقق من معرّف PSN ورمز الاقتران المكوّن من 8 أرقام.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                runtime.discoverConsoles { result ->
                    runOnUiThread {
                        val consoles = result.value.orEmpty()
                        if (result.state != com.kamnder.mycyber.ps4.Ps4OperationState.SUCCEEDED || consoles.isEmpty()) {
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                            Toast.makeText(this, "لم يتم العثور على PS4 على شبكة المحل.", Toast.LENGTH_LONG).show()
                            return@runOnUiThread
                        }
                        dialog.dismiss()
                        AlertDialog.Builder(this).setTitle("اختر جهاز PS4 المكتشف")
                            .setItems(consoles.map { it.name + " • " + it.host }.toTypedArray()) { _, index ->
                                val console = consoles[index]
                                Toast.makeText(this, "جارٍ اقتران " + device.second + "...", Toast.LENGTH_SHORT).show()
                                runtime.pairConsole(device.first, console, code, account) { paired ->
                                    runOnUiThread {
                                        if (paired.state == com.kamnder.mycyber.ps4.Ps4OperationState.SUCCEEDED) {
                                            Toast.makeText(this, "تم حفظ اقتران " + device.second + " محلياً.", Toast.LENGTH_LONG).show()
                                        } else {
                                            Toast.makeText(this, "فشل الاقتران: " + (paired.message ?: "تحقق من الرمز والاتصال."), Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            }.setNegativeButton("إلغاء", null).show()
                    }
                }
            }
        }
        dialog.show()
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
                        if (error == null) {
                            password.text?.clear()
                            dialog.dismiss()
                            Toast.makeText(this, "تم تسجيل دخول جهاز المحل.", Toast.LENGTH_SHORT).show()
                        } else {
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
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
        if (serviceBound) {
            unbindService(serviceConnection)
            serviceBound = false
        }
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
