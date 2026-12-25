package com.kamnder.mycybertv

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.net.wifi.WifiManager
import android.util.Log
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.net.InetSocketAddress
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.ServerSocket
import java.security.SecureRandom
import android.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class LocalTvCommandService : Service() {
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var server: ServerSocket? = null
    private val listenerRunning = AtomicBoolean(false)
    private var cpuWakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    @Volatile private var activeOverlay: View? = null
    private val foregroundWindowReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val foregroundPackage = intent?.getStringExtra(EXTRA_FOREGROUND_PACKAGE) ?: return
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val expectedPackage = prefs.getString(KEY_SETTINGS_APP_PACKAGE, null)
            if (prefs.getString(KEY_SCREEN_STATE, null) != "ACTIVE" || foregroundPackage != expectedPackage) return
            Log.i(TAG, "TV Settings became foreground; refreshing MY CYBER overlay")
            Handler(Looper.getMainLooper()).postDelayed({
                if (getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_SCREEN_STATE, null) == "ACTIVE") {
                    val shown = showActiveOverlay()
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putString(KEY_OVERLAY_STATE, if (shown) "VISIBLE" else "FAILED").apply()
                }
            }, 180L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, notification())
        ensurePin()
        val foregroundFilter = IntentFilter(ACTION_SETTINGS_WINDOW_FOREGROUND)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(foregroundWindowReceiver, foregroundFilter, RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(foregroundWindowReceiver, foregroundFilter)
        acquireRuntimeLocks()
        ensureListener()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureListener()
        return START_STICKY
    }

    override fun onDestroy() {
        try { unregisterReceiver(foregroundWindowReceiver) } catch (_: Exception) { }
        try { server?.close() } catch (_: Exception) { }
        try { if (cpuWakeLock?.isHeld == true) cpuWakeLock?.release() } catch (_: Exception) { }
        removeActiveOverlay()
        try { if (wifiLock?.isHeld == true) wifiLock?.release() } catch (_: Exception) { }
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun acquireRuntimeLocks() {
        runCatching {
            val power = getSystemService(POWER_SERVICE) as PowerManager
            cpuWakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MY_CYBER_TV:CommandService")
                .apply { setReferenceCounted(false); acquire() }
        }.onFailure { Log.w(TAG, "Could not acquire CPU wake lock", it) }
        runCatching {
            val wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
            // ATA Android 9 permits apps to re-enable Wi-Fi. Newer Android versions
            // manage this toggle themselves; saved networks reconnect automatically.
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P && !wifi.isWifiEnabled) {
                @Suppress("DEPRECATION")
                wifi.isWifiEnabled = true
            }
            @Suppress("DEPRECATION")
            wifiLock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL, "MY_CYBER_TV:WiFi")
                .apply { setReferenceCounted(false); acquire() }
        }.onFailure { Log.w(TAG, "Could not acquire Wi-Fi lock", it) }
    }

    private fun ensureListener() {
        if (worker.isShutdown || !listenerRunning.compareAndSet(false, true)) return
        worker.execute {
            try { listenLoop() }
            finally { listenerRunning.set(false) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensurePin() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (prefs.getString(KEY_TOKEN, null) == null && prefs.getString(KEY_PIN, null) == null) {
            val pin = (100000 + SecureRandom().nextInt(900000)).toString()
            prefs.edit().putString(KEY_PIN, pin).apply()
        }
    }

    private fun listenLoop() {
        var retryDelay = 1_000L
        while (!Thread.currentThread().isInterrupted) {
            try {
                ServerSocket().use { listener ->
                    listener.reuseAddress = true
                    listener.bind(InetSocketAddress(PORT))
                    server = listener
                    retryDelay = 1_000L
                    Log.i(TAG, "Local command listener active on port $PORT")
                    while (!Thread.currentThread().isInterrupted) {
                        val client = listener.accept()
                        try {
                            client.use { socket ->
                                socket.soTimeout = 5000
                                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                                val writer = PrintWriter(socket.getOutputStream(), true)
                                val line = reader.readLine() ?: return@use
                                if (line.length > MAX_MESSAGE) {
                                    writer.println(JSONObject().put("ok", false).put("error", "MESSAGE_TOO_LARGE"))
                                    return@use
                                }
                                val request = try { JSONObject(line) } catch (_: Exception) {
                                    writer.println(JSONObject().put("ok", false).put("error", "INVALID_JSON"))
                                    return@use
                                }
                                writer.println(handle(request))
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Client connection failed; listener will continue", e)
                        }
                    }
                }
            } catch (e: Exception) {
                if (Thread.currentThread().isInterrupted) break
                Log.e(TAG, "Local listener stopped; retrying in $retryDelay ms", e)
                try { Thread.sleep(retryDelay) } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
                retryDelay = (retryDelay * 2).coerceAtMost(30_000L)
            } finally {
                server = null
            }
        }
    }

    private fun handle(request: JSONObject): JSONObject {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val action = request.optString("action")
        if (action == "PAIR") {
            val now = System.currentTimeMillis()
            val lockedUntil = prefs.getLong(KEY_LOCKED_UNTIL, 0L)
            if (now < lockedUntil) {
                return JSONObject().put("ok", false).put("error", "PAIRING_TEMPORARILY_LOCKED")
            }
            val expected = prefs.getString(KEY_PIN, null)
            if (expected.isNullOrBlank() || request.optString("pin") != expected) {
                val attempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
                val edit = prefs.edit().putInt(KEY_FAILED_ATTEMPTS, attempts)
                if (attempts >= 5) edit.putLong(KEY_LOCKED_UNTIL, now + 60_000L).putInt(KEY_FAILED_ATTEMPTS, 0)
                edit.apply()
                return JSONObject().put("ok", false).put("error", "PAIRING_REJECTED")
            }
            val tokenBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val token = Base64.encodeToString(tokenBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            prefs.edit().putString(KEY_TOKEN, token).putString(KEY_SCREEN_STATE, "LOCK_REQUESTED")
                .remove(KEY_PIN).remove(KEY_FAILED_ATTEMPTS).remove(KEY_LOCKED_UNTIL).apply()
            removeActiveOverlay()
            sendBroadcast(Intent(ACTION_SHOW_BLACK).setPackage(packageName))
            showLockedScreen()
            val lockReady = awaitScreenState("LOCKED")
            return JSONObject().put("ok", true).put("paired", true).put("token", token)
                .put("port", PORT).put("screenReady", lockReady)
                .put("state", if (lockReady) "LOCKED" else "LOCK_REQUESTED")
        }

        val saved = prefs.getString(KEY_TOKEN, null)
        if (saved.isNullOrBlank() || request.optString("token") != saved) {
            return JSONObject().put("ok", false).put("error", "UNAUTHORIZED")
        }

        return when (action) {
            "SET_BLACK" -> {
                val requestedSessionId = request.optString("sessionId")
                val latestActiveSessionId = prefs.getString(KEY_ACTIVE_SESSION_ID, null)
                if (!requestedSessionId.isNullOrBlank() && !latestActiveSessionId.isNullOrBlank() &&
                    requestedSessionId != latestActiveSessionId) {
                    Log.w(TAG, "Ignoring stale SET_BLACK for session=$requestedSessionId; current=$latestActiveSessionId")
                    return JSONObject().put("ok", true).put("state", "ACTIVE")
                        .put("ignored", true).put("reason", "STALE_SESSION_COMMAND")
                }
                // Remove the old transparent active-session frame before adding
                // the opaque lock layer. Retry after the vendor Settings window
                // has had a moment to settle; some TV firmwares reject the first
                // WindowManager addView immediately after an app transition.
                prefs.edit().putString(KEY_SCREEN_STATE, "LOCK_REQUESTED")
                    .putString(KEY_OVERLAY_STATE, "LOCK_REQUESTED").apply()
                removeActiveOverlay()
                var shown = false
                repeat(3) { attempt ->
                    if (!shown) {
                        shown = showLockedOverlay()
                        if (!shown && attempt < 2) {
                            try { Thread.sleep(350L * (attempt + 1)) }
                            catch (_: InterruptedException) {
                                Thread.currentThread().interrupt()
                            }
                        }
                    }
                }
                if (shown) {
                    prefs.edit().putString(KEY_SCREEN_STATE, "LOCKED")
                        .putString(KEY_OVERLAY_STATE, "VISIBLE").apply()
                    Log.i(TAG, "SET_BLACK completed: opaque lock overlay visible")
                    JSONObject().put("ok", true).put("state", "LOCKED")
                        .put("overlay", "VISIBLE")
                } else {
                    // Android 9 fallback: bring the native MY CYBER lock Activity
                    // forward if the TV firmware refuses application overlays.
                    val fallback = runCatching {
                        showLockedScreen()
                        true
                    }.getOrElse {
                        Log.e(TAG, "SET_BLACK Activity fallback was blocked", it)
                        false
                    }
                    val overlayState = prefs.getString(KEY_OVERLAY_STATE, "FAILED") ?: "FAILED"
                    Log.e(TAG, "SET_BLACK could not add overlay; activityFallback=$fallback state=$overlayState")
                    JSONObject().put("ok", false).put("state", "LOCK_REQUESTED")
                        .put("overlay", overlayState)
                        .put("activityFallbackRequested", fallback)
                        .put("error", if (overlayState == "PERMISSION_REQUIRED")
                            "OVERLAY_PERMISSION_REQUIRED" else "LOCK_OVERLAY_FAILED")
                }
            }
            "SET_ACTIVE" -> {
                val requestedSessionId = request.optString("sessionId")
                if (requestedSessionId.isBlank())
                    return JSONObject().put("ok", false).put("error", "SESSION_ID_REQUIRED")
                // Record the newest session before changing the visible screen. Any delayed
                // blackout carrying an older session id will now be rejected by this TV.
                prefs.edit().putString(KEY_ACTIVE_SESSION_ID, requestedSessionId).apply()
                // Show the active-session screen, then let MainActivity launch
                // the TV app whose visible Arabic name is "إعداد التلفاز".
                prefs.edit()
                    .putString(KEY_SCREEN_STATE, "ACTIVE_REQUESTED")
                    .putString(KEY_SETTINGS_APP_STATE, "PENDING")
                    .apply()
                sendBroadcast(Intent(ACTION_SHOW_ACTIVE).setPackage(packageName))
                showActiveScreen()
                val shown = awaitScreenState("ACTIVE")
                if (!shown) {
                    JSONObject().put("ok", false)
                        .put("state", "ACTIVE_REQUESTED")
                        .put("error", "SCREEN_NOT_UPDATED")
                } else {
                    val settingsState = awaitSettingsAppLaunch()
                    if (settingsState == "OPENED") {
                        val overlayShown = showActiveOverlayAfterSettingsLaunch()
                        if (overlayShown) {
                            prefs.edit().putString(KEY_OVERLAY_STATE, "VISIBLE").apply()
                            JSONObject().put("ok", true).put("state", "ACTIVE")
                                .put("settingsApp", "OPENED").put("overlay", "VISIBLE")
                        } else {
                            val overlayState = prefs.getString(KEY_OVERLAY_STATE, "FAILED")
                            JSONObject().put("ok", false).put("state", "ACTIVE")
                                .put("settingsApp", "OPENED").put("overlay", overlayState)
                                .put("error", if (overlayState == "PERMISSION_REQUIRED")
                                    "OVERLAY_PERMISSION_REQUIRED" else "ACTIVE_OVERLAY_FAILED")
                        }
                    } else {
                        JSONObject().put("ok", false).put("state", "ACTIVE")
                            .put("settingsApp", settingsState)
                            .put("error", if (settingsState == "NOT_FOUND")
                                "TV_SETTINGS_APP_NOT_FOUND" else "TV_SETTINGS_APP_LAUNCH_FAILED")
                    }
                }
            }
            "GET_STATE" -> JSONObject().put("ok", true).put("paired", true)
                .put("state", prefs.getString(KEY_SCREEN_STATE, "SETUP"))
            else -> JSONObject().put("ok", false).put("error", "UNKNOWN_ACTION")
        }
    }


    private fun showLockedScreen() {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_LOCKED, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    private fun showActiveScreen() {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_ACTIVE, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    /**
     * The vendor TV Settings app can finish its first-launch window transition
     * after startActivity() returns. Re-add the passive overlay after that
     * transition so it is above the newly focused app without pressing HOME.
     */
    private fun showActiveOverlayAfterSettingsLaunch(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(KEY_OVERLAY_STATE, "PERMISSION_REQUIRED").apply()
            return false
        }
        try {
            Thread.sleep(900)
            repeat(4) { attempt ->
                if (showActiveOverlay()) {
                    Log.i(TAG, "Active overlay placed after settings launch, attempt ${attempt + 1}")
                    return true
                }
                Thread.sleep(450)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        return false
    }

    /**
     * Draw an opaque, non-interactive lock layer over the current TV app.
     * This avoids a background Activity launch when a session ends, which
     * some Android TV launchers defer until the user presses HOME.
     */
    private fun showLockedOverlay(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(KEY_OVERLAY_STATE, "PERMISSION_REQUIRED").apply()
            return false
        }

        val latch = CountDownLatch(1)
        var shown = false
        Handler(Looper.getMainLooper()).post {
            try {
                val manager = getSystemService(WINDOW_SERVICE) as WindowManager
                activeOverlay?.let { old -> runCatching { manager.removeView(old) } }
                val root = FrameLayout(this).apply {
                    setBackgroundColor(Color.rgb(8, 11, 17))
                    isClickable = false
                    isFocusable = false
                }
                val content = android.widget.LinearLayout(this).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(32), dp(24), dp(32), dp(24))
                }
                val logo = TextView(this).apply {
                    text = "🎮"
                    textSize = 76f
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                }
                val brand = TextView(this).apply {
                    text = "MY CYBER"
                    textSize = 30f
                    gravity = Gravity.CENTER
                    setTextColor(Color.rgb(35, 220, 125))
                    setPadding(0, dp(12), 0, dp(24))
                }
                val message = TextView(this).apply {
                    text = "الوقت خلص، سلّم الدراعات وحاسب"
                    textSize = 25f
                    gravity = Gravity.CENTER
                    textAlignment = View.TEXT_ALIGNMENT_CENTER
                    setTextColor(Color.WHITE)
                }
                content.addView(logo, android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT))
                content.addView(brand, android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT))
                content.addView(message, android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT))
                root.addView(content, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT))

                @Suppress("DEPRECATION")
                val legacyOverlayType = WindowManager.LayoutParams.TYPE_PHONE
                val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else legacyOverlayType
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.OPAQUE
                ).apply { gravity = Gravity.TOP or Gravity.START }

                manager.addView(root, params)
                activeOverlay = root
                shown = true
                Log.i(TAG, "Opaque MY CYBER lock overlay is visible above the TV app")
            } catch (error: Exception) {
                Log.e(TAG, "Could not show MY CYBER lock overlay", error)
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putString(KEY_OVERLAY_STATE, "FAILED").apply()
            } finally {
                latch.countDown()
            }
        }
        return try { latch.await(3, TimeUnit.SECONDS) && shown }
        catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    /**
     * Draw a passive transparent frame above the TV Settings/HD app.
     * It does not take focus or consume remote/touch input, so the app below
     * remains usable while the MY CYBER session indicator stays visible.
     */
    private fun showActiveOverlay(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(KEY_OVERLAY_STATE, "PERMISSION_REQUIRED").apply()
            return false
        }

        val latch = CountDownLatch(1)
        var shown = false
        Handler(Looper.getMainLooper()).post {
            try {
                val manager = getSystemService(WINDOW_SERVICE) as WindowManager
                activeOverlay?.let { old -> runCatching { manager.removeView(old) } }
                val root = FrameLayout(this).apply { setBackgroundColor(Color.TRANSPARENT) }
                val border = View(this).apply {
                    background = GradientDrawable().apply {
                        setColor(Color.TRANSPARENT)
                        setStroke(dp(3), Color.rgb(21, 148, 71))
                        cornerRadius = dp(18).toFloat()
                    }
                }
                root.addView(border, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                ).apply { setMargins(dp(16), dp(16), dp(16), dp(16)) })

                val label = TextView(this).apply {
                    text = "🎮 MY CYBER  •  الجلسة نشطة"
                    textSize = 16f
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    setPadding(dp(16), dp(8), dp(16), dp(8))
                    background = GradientDrawable().apply {
                        setColor(0xCC08110B.toInt())
                        cornerRadius = dp(12).toFloat()
                    }
                }
                root.addView(label, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL
                ).apply { topMargin = dp(28) })

                @Suppress("DEPRECATION")
                val legacyOverlayType = WindowManager.LayoutParams.TYPE_PHONE
                val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else legacyOverlayType

                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    overlayType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
                ).apply { gravity = Gravity.TOP or Gravity.START }

                manager.addView(root, params)
                activeOverlay = root
                shown = true
                Log.i(TAG, "Passive MY CYBER active-session overlay is visible")
            } catch (error: Exception) {
                Log.e(TAG, "Could not show active-session overlay", error)
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putString(KEY_OVERLAY_STATE, "FAILED").apply()
            } finally {
                latch.countDown()
            }
        }
        return try { latch.await(3, TimeUnit.SECONDS) && shown }
        catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    private fun removeActiveOverlay() {
        val remove = {
            val old = activeOverlay
            if (old != null) {
                runCatching { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(old) }
                activeOverlay = null
            }
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(KEY_OVERLAY_STATE, "HIDDEN").apply()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            remove()
        } else {
            val latch = CountDownLatch(1)
            Handler(Looper.getMainLooper()).post {
                try { remove() } finally { latch.countDown() }
            }
            try { latch.await(2, TimeUnit.SECONDS) }
            catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun awaitScreenState(expected: String): Boolean {
        val deadline = android.os.SystemClock.elapsedRealtime() + 2500L
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            if (getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_SCREEN_STATE, null) == expected) {
                return true
            }
            try { Thread.sleep(50L) } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return false
            }
        }
        return false
    }

    private fun awaitSettingsAppLaunch(): String {
        val deadline = android.os.SystemClock.elapsedRealtime() + 4000L
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            val state = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(KEY_SETTINGS_APP_STATE, "PENDING") ?: "PENDING"
            if (state != "PENDING") return state
            try { Thread.sleep(50L) } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return "INTERRUPTED"
            }
        }
        return "TIMEOUT"
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "MY CYBER TV control", NotificationManager.IMPORTANCE_LOW)
            )
        }
        return if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("MY CYBER TV")
                .setContentText("خدمة التحكم المحلي جاهزة")
                .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("MY CYBER TV")
                .setContentText("خدمة التحكم المحلي جاهزة")
                .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setOngoing(true)
                .build()
        }
    }

    companion object {
        const val PORT = 38888
        const val MAX_MESSAGE = 4096
        const val PREFS = "mycyber_tv_local"
        const val KEY_PIN = "pairing_pin"
        const val KEY_TOKEN = "pairing_token"
        const val KEY_SCREEN_STATE = "screen_state"
        const val KEY_ACTIVE_SESSION_ID = "active_session_id"
        const val KEY_SETTINGS_APP_STATE = "settings_app_state"
        const val KEY_OVERLAY_STATE = "active_overlay_state"
        const val KEY_SETTINGS_APP_PACKAGE = "settings_app_package"
        private const val KEY_FAILED_ATTEMPTS = "failed_pairing_attempts"
        private const val KEY_LOCKED_UNTIL = "pairing_locked_until"
        const val ACTION_SHOW_ACTIVE = "com.kamnder.mycybertv.SHOW_ACTIVE"
        const val ACTION_SHOW_BLACK = "com.kamnder.mycybertv.SHOW_BLACK"
        const val ACTION_SETTINGS_WINDOW_FOREGROUND = "com.kamnder.mycybertv.SETTINGS_WINDOW_FOREGROUND"
        const val EXTRA_FOREGROUND_PACKAGE = "foreground_package"
        private const val TAG = "MyCyberTvService"
        private const val CHANNEL_ID = "mycyber_tv_local"
        private const val NOTIFICATION_ID = 3888
    }
}
