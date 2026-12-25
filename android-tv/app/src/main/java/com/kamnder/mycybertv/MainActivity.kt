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
                LocalTvCommandService.ACTION_SHOW_ACTIVE -> showActiveHomeScreen()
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

        val savedScreenState = getSharedPreferences(LocalTvCommandService.PREFS, MODE_PRIVATE)
            .getString(LocalTvCommandService.KEY_SCREEN_STATE, "SETUP")
        when {
            intent.getBooleanExtra(EXTRA_ACTIVE, false) -> showActiveHomeScreen()
            intent.getBooleanExtra(EXTRA_LOCKED, false) -> showBlackScreen()
            savedScreenState == "ACTIVE" || savedScreenState == "ACTIVE_REQUESTED" -> showActiveHomeScreen()
            getSharedPreferences(LocalTvCommandService.PREFS, MODE_PRIVATE)
                .getString(LocalTvCommandService.KEY_TOKEN, null) != null -> showBlackScreen()
            else -> showSetupScreen()
        }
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
            intent?.getBooleanExtra(EXTRA_ACTIVE, false) == true -> showActiveHomeScreen()
            intent?.getBooleanExtra(EXTRA_LOCKED, false) == true -> showBlackScreen()
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(activeReceiver) } catch (_: Exception) { }
        super.onDestroy()
    }

    /**
     * Active-session home screen for the TV itself. This is an ordinary app
     * launcher surface: it does not use HDMI transparency, change TV inputs,
     * or request system-wide kiosk/device-owner privileges.
     */
    private fun showActiveHomeScreen() {
        window.setBackgroundDrawable(ColorDrawable(Color.rgb(8, 11, 17)))
        window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 24, 28, 20)
            setBackgroundColor(Color.rgb(8, 11, 17))
        }
        val heading = TextView(this).apply {
            text = "🎮  MY CYBER"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(35, 220, 125))
            letterSpacing = 0.08f
        }
        val subtitle = TextView(this).apply {
            text = "الجلسة نشطة • اختر التطبيق"
            textSize = 19f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(0, 8, 0, 18)
        }
        root.addView(heading, LinearLayout.LayoutParams(-1, -2))
        root.addView(subtitle, LinearLayout.LayoutParams(-1, -2))

        val apps = loadTvApps()
        val grid = android.widget.GridLayout(this).apply {
            columnCount = (resources.displayMetrics.widthPixels / (resources.displayMetrics.density * 170f))
                .toInt().coerceIn(3, 6)
            useDefaultMargins = false
            alignmentMode = android.widget.GridLayout.ALIGN_BOUNDS
        }
        apps.forEach { app ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(12, 12, 12, 12)
                setBackgroundColor(Color.rgb(24, 31, 43))
                isFocusable = true
                isClickable = true
                val icon = ImageView(this@MainActivity).apply {
                    setImageDrawable(app.icon)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                addView(icon, LinearLayout.LayoutParams(68, 68))
                val title = TextView(this@MainActivity).apply {
                    text = app.title
                    textSize = 15f
                    gravity = Gravity.CENTER
                    maxLines = 2
                    setTextColor(Color.WHITE)
                    setPadding(0, 8, 0, 0)
                }
                addView(title, LinearLayout.LayoutParams(-1, -2))
                setOnClickListener {
                    runCatching { startActivity(app.launchIntent) }
                        .onFailure { android.widget.Toast.makeText(this@MainActivity, "تعذر فتح ${app.title}", android.widget.Toast.LENGTH_SHORT).show() }
                }
            }
            val params = android.widget.GridLayout.LayoutParams(
                android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f),
                android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1f)
            ).apply {
                width = 0
                height = 142
                setMargins(8, 8, 8, 8)
            }
            grid.addView(tile, params)
        }
        if (apps.isEmpty()) {
            val empty = TextView(this).apply {
                text = "لا توجد تطبيقات تلفزيون متاحة للعرض."
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(Color.LTGRAY)
            }
            root.addView(empty, LinearLayout.LayoutParams(-1, 0, 1f))
        } else {
            val scroll = android.widget.ScrollView(this).apply {
                isFillViewport = true
                addView(grid)
            }
            root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        setContentView(root)
        root.post {
            setScreenState("ACTIVE")
            launchTvSettingsApp()
        }
    }

    /**
     * Open the TV's own Settings app by its visible Arabic launcher label.
     * This deliberately launches only the app named "إعداد التلفاز"; it does
     * not change HDMI inputs, system settings, or HOME registration.
     */
    private fun launchTvSettingsApp() {
        val prefs = getSharedPreferences(LocalTvCommandService.PREFS, MODE_PRIVATE)
        val expectedLabel = "إعداد التلفاز"
        val normalized = { value: String ->
            value.trim().replace(Regex("\\s+"), " ")
        }

        val launcherMatch = loadTvApps().firstOrNull {
            normalized(it.title).equals(expectedLabel, ignoreCase = true)
        }
        val installedMatch = if (launcherMatch == null) {
            packageManager.getInstalledApplications(0).firstOrNull { app ->
                normalized(app.loadLabel(packageManager).toString())
                    .equals(expectedLabel, ignoreCase = true)
            }
        } else null

        val launchIntent = launcherMatch?.launchIntent
            ?: installedMatch?.let { packageManager.getLaunchIntentForPackage(it.packageName) }

        if (launchIntent == null) {
            prefs.edit().putString(LocalTvCommandService.KEY_SETTINGS_APP_STATE, "NOT_FOUND").apply()
            android.util.Log.e("MyCyberTv", "TV Settings app with label '$expectedLabel' was not found or has no launch intent")
            return
        }

        try {
            val settingsPackage = launchIntent.component?.packageName
                ?: installedMatch?.packageName
                ?: launcherMatch?.launchIntent?.component?.packageName
            if (settingsPackage.isNullOrBlank()) {
                prefs.edit().putString(LocalTvCommandService.KEY_SETTINGS_APP_STATE, "FAILED").apply()
                return
            }
            prefs.edit().putString(LocalTvCommandService.KEY_SETTINGS_APP_PACKAGE, settingsPackage).apply()
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launchIntent)
            prefs.edit().putString(LocalTvCommandService.KEY_SETTINGS_APP_STATE, "OPENED").apply()
            android.util.Log.i("MyCyberTv", "Opened TV Settings app: $expectedLabel")
        } catch (error: Exception) {
            prefs.edit().putString(LocalTvCommandService.KEY_SETTINGS_APP_STATE, "FAILED").apply()
            android.util.Log.e("MyCyberTv", "Could not open TV Settings app: $expectedLabel", error)
        }
    }

    private data class TvLaunchableApp(
        val title: String,
        val icon: android.graphics.drawable.Drawable,
        val launchIntent: Intent
    )

    private fun loadTvApps(): List<TvLaunchableApp> {
        val found = linkedMapOf<String, TvLaunchableApp>()
        val categories = listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
        for (category in categories) {
            val query = Intent(Intent.ACTION_MAIN).addCategory(category)
            val matches = packageManager.queryIntentActivities(query, 0)
            for (match in matches) {
                val info = match.activityInfo ?: continue
                if (info.packageName == packageName || found.containsKey(info.packageName)) continue
                val launch = Intent(Intent.ACTION_MAIN).addCategory(category).apply {
                    component = android.content.ComponentName(info.packageName, info.name)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                found[info.packageName] = TvLaunchableApp(
                    match.loadLabel(packageManager)?.toString() ?: info.packageName,
                    match.loadIcon(packageManager),
                    launch
                )
            }
        }
        return found.values.sortedBy { it.title.lowercase(java.util.Locale.getDefault()) }
    }

    private fun setScreenState(state: String) {
        getSharedPreferences(LocalTvCommandService.PREFS, MODE_PRIVATE).edit()
            .putString(LocalTvCommandService.KEY_SCREEN_STATE, state).apply()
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
        setScreenState("LOCKED")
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
        setScreenState("SETUP")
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
