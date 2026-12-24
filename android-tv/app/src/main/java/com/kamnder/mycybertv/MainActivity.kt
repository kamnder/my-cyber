package com.kamnder.mycybertv

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.provider.Settings
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.widget.FrameLayout
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private val activeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                LocalTvCommandService.ACTION_SHOW_ACTIVE -> showTransparentPassThrough()
                LocalTvCommandService.ACTION_SHOW_BLACK -> showBlackScreen()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        startLocalService()
        val filter = IntentFilter().apply {
            addAction(LocalTvCommandService.ACTION_SHOW_ACTIVE)
            addAction(LocalTvCommandService.ACTION_SHOW_BLACK)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(activeReceiver, filter, RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(activeReceiver, filter)

        if (intent.getBooleanExtra(EXTRA_ACTIVE, false)) {
            showTransparentPassThrough()
            return
        }
        if (intent.getBooleanExtra(EXTRA_LOCKED, false)) showBlackScreen() else showSetupScreen()
    }

    private fun startLocalService() {
        val serviceIntent = Intent(this, LocalTvCommandService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
        else startService(serviceIntent)
    }

    override fun onResume() {
        super.onResume()
        refreshOverlayStatus()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        when {
            intent?.getBooleanExtra(EXTRA_ACTIVE, false) == true -> showTransparentPassThrough()
            intent?.getBooleanExtra(EXTRA_LOCKED, false) == true -> showBlackScreen()
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(activeReceiver) } catch (_: Exception) { }
        super.onDestroy()
    }

    /**
     * Keep the HOME Activity and command service alive while making only its
     * Activity window transparent. This tests whether the TV compositor can
     * reveal the HDMI/video layer behind the app; it does not switch inputs.
     */
    private fun showTransparentPassThrough() {
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        val params = window.attributes
        params.dimAmount = 0f
        window.attributes = params
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        window.decorView.setBackgroundColor(Color.TRANSPARENT)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        )
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
        })
    }

    private fun restoreActivityWindow() {
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
    }

    /**
     * Show the actual approved lock-screen artwork shipped with the TV app.
     * Previously this method drew a plain dark layout and never loaded lock_screen.jpg.
     */
    private fun showBlackScreen() {
        restoreActivityWindow()
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Native MY CYBER lock screen: no poster/image asset.
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 36, 48, 36)
            setBackgroundColor(android.graphics.Color.rgb(8, 11, 17))
        }
        val logo = TextView(this).apply {
            text = "🎮"
            textSize = 76f
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.WHITE)
        }
        val brand = TextView(this).apply {
            text = "MY CYBER"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.rgb(35, 220, 125))
            setPadding(0, 12, 0, 24)
            letterSpacing = 0.12f
        }
        val message = TextView(this).apply {
            text = "الوقت خلص، سلّم الدراعات وحاسب"
            textSize = 27f
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setTextColor(android.graphics.Color.WHITE)
            setPadding(12, 18, 12, 18)
        }
        root.addView(logo, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        root.addView(brand, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        root.addView(message, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        setContentView(root)
    }

    private fun showSetupScreen() {
        restoreActivityWindow()
        val prefs = getSharedPreferences(LocalTvCommandService.PREFS, MODE_PRIVATE)
        val paired = prefs.getString(LocalTvCommandService.KEY_TOKEN, null) != null
        val pin = prefs.getString(LocalTvCommandService.KEY_PIN, "------") ?: "------"
        val ip = localWifiIp()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 32, 48, 32)
            setBackgroundColor(android.graphics.Color.rgb(18, 22, 28))
        }
        fun line(value: String, size: Float): TextView = TextView(this).apply {
            text = value
            textSize = size
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.WHITE)
            setPadding(0, 10, 0, 10)
        }
        root.addView(line("MY CYBER TV", 30f))
        root.addView(line(if (paired) "الشاشة مقترنة وتنتظر أوامر الهاتف" else "اربط الشاشة بنفس شبكة Wi-Fi الخاصة بهاتف المحل", 18f))
        root.addView(line("عنوان الشاشة: $ip", 20f))
        root.addView(line("المنفذ المحلي: ${LocalTvCommandService.PORT}", 16f))
        if (!paired) root.addView(line("رمز الاقتران: $pin", 28f))
        val overlayStatus = line("", 16f)
        overlayStatus.tag = "overlay_status"
        root.addView(overlayStatus)
        root.addView(Button(this).apply {
            text = "تفعيل خدمة تنفيذ زر HOME"
            setOnClickListener { openAccessibilitySettings() }
        })
        val homeStatus = line("", 16f)
        homeStatus.tag = "home_accessibility_status"
        root.addView(homeStatus)
        root.addView(Button(this).apply {
            text = "تفعيل الظهور فوق التطبيقات الأخرى"
            setOnClickListener { openOverlaySettings() }
        })
        root.addView(line("اترك هذا التطبيق مفتوحاً أثناء تشغيل المحل.", 15f))
        root.addView(Button(this).apply {
            text = "إخفاء لوحة الشاشة"
            setOnClickListener { finish() }
        })
        setContentView(root)
    }

    private fun refreshOverlayStatus() {
        val status = findViewById<View>(android.R.id.content)?.let { root ->
            fun search(view: View): TextView? {
                if (view is TextView && view.tag == "overlay_status") return view
                if (view is android.view.ViewGroup) for (i in 0 until view.childCount) search(view.getChildAt(i))?.let { return it }
                return null
            }
            search(root)
        }
        status?.text = if (Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this))
            "صلاحية الظهور فوق التطبيقات: مفعّلة"
        else "صلاحية الظهور فوق التطبيقات: غير مفعّلة"
        val homeStatus = findViewById<View>(android.R.id.content)?.let { root ->
            fun search(view: View): TextView? {
                if (view is TextView && view.tag == "home_accessibility_status") return view
                if (view is android.view.ViewGroup) for (i in 0 until view.childCount) search(view.getChildAt(i))?.let { return it }
                return null
            }
            search(root)
        }
        homeStatus?.text = if (HomeActionAccessibilityService.isEnabled(this))
            "خدمة HOME: مفعّلة" else "خدمة HOME: غير مفعّلة"
    }

    private fun openAccessibilitySettings() {
        try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (_: Exception) { }
    }

    private fun openOverlaySettings() {
        if (Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)) {
            refreshOverlayStatus()
            return
        }
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } catch (_: Exception) {
            try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
            catch (_: Exception) { refreshOverlayStatus() }
        }
    }

    private fun localWifiIp(): String = try {
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val raw = wifi.connectionInfo.ipAddress
        if (raw == 0) "غير متصل بشبكة Wi-Fi"
        else listOf(0, 8, 16, 24).joinToString(".") { ((raw shr it) and 0xff).toString() }
    } catch (_: Exception) { "غير متاح" }

    companion object {
        const val EXTRA_LOCKED = "mycyber.locked"
        const val EXTRA_ACTIVE = "mycyber.active"
    }
}
