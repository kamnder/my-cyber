package com.kamnder.mycybertv

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.Handler
import android.os.Looper
import android.net.wifi.WifiManager
import android.graphics.PixelFormat
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.FrameLayout
import android.widget.TextView
import android.util.Log
import java.net.InetSocketAddress
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.ServerSocket
import java.security.SecureRandom
import android.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class LocalTvCommandService : Service() {
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var server: ServerSocket? = null
    private val listenerRunning = AtomicBoolean(false)
    private var cpuWakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lockOverlay: View? = null
    private var activeFrameOverlay: View? = null
    private lateinit var windowManager: WindowManager

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, notification())
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        ensurePin()
        acquireRuntimeLocks()
        ensureListener()
        mainHandler.post { showLockOverlay() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureListener()
        when (intent?.action) {
            ACTION_SERVICE_SHOW_BLACK -> mainHandler.post { showLockOverlay() }
            ACTION_SERVICE_HIDE_BLACK -> mainHandler.post { hideLockOverlay() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        try { server?.close() } catch (_: Exception) { }
        mainHandler.post { hideLockOverlay() }
        try { if (cpuWakeLock?.isHeld == true) cpuWakeLock?.release() } catch (_: Exception) { }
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
            prefs.edit().putString(KEY_TOKEN, token).remove(KEY_PIN)
                .remove(KEY_FAILED_ATTEMPTS).remove(KEY_LOCKED_UNTIL).apply()
            return JSONObject().put("ok", true).put("paired", true).put("token", token).put("port", PORT)
        }

        val saved = prefs.getString(KEY_TOKEN, null)
        if (saved.isNullOrBlank() || request.optString("token") != saved) {
            return JSONObject().put("ok", false).put("error", "UNAUTHORIZED")
        }

        return when (action) {
            "SET_BLACK" -> {
                val permission = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this)
                if (!permission) {
                    JSONObject().put("ok", false).put("error", "OVERLAY_PERMISSION_REQUIRED")
                        .put("overlayPermission", false).put("state", currentDisplayState())
                } else if (!runDisplayAction {
                    hideActiveFrameOverlay()
                    showLockOverlay()
                }) {
                    JSONObject().put("ok", false).put("error", "DISPLAY_ACTION_TIMEOUT")
                        .put("overlayPermission", true).put("state", currentDisplayState())
                } else {
                    val lockVisible = lockOverlay?.isAttachedToWindow == true
                    val frameVisible = activeFrameOverlay?.isAttachedToWindow == true
                    val applied = lockVisible && !frameVisible
                    if (applied) notifyActivity(LocalTvCommandService.ACTION_SHOW_BLACK)
                    JSONObject().put("ok", applied)
                        .put("state", currentDisplayState())
                        .put("overlayVisible", lockVisible)
                        .put("activeFrameVisible", frameVisible)
                        .put("overlayPermission", true)
                        .put("error", if (applied) JSONObject.NULL else "LOCK_DISPLAY_NOT_APPLIED")
                }
            }
            "SET_ACTIVE" -> {
                if (!runDisplayAction {
                    hideLockOverlay()
                    showActiveFrameOverlay()
                }) {
                    JSONObject().put("ok", false).put("error", "DISPLAY_ACTION_TIMEOUT")
                        .put("state", currentDisplayState())
                } else {
                    val lockHidden = lockOverlay == null || lockOverlay?.isAttachedToWindow != true
                    val frameVisible = activeFrameOverlay?.isAttachedToWindow == true
                    val applied = lockHidden && frameVisible
                    if (applied) notifyActivity(LocalTvCommandService.ACTION_SHOW_ACTIVE)
                    JSONObject().put("ok", applied)
                        .put("state", currentDisplayState())
                        .put("overlayVisible", !lockHidden)
                        .put("activeFrameVisible", frameVisible)
                        .put("error", if (applied) JSONObject.NULL else "ACTIVE_FRAME_NOT_APPLIED")
                }
            }
            "GET_STATE" -> JSONObject().put("ok", true).put("paired", true)
                .put("state", currentDisplayState())
                .put("overlayVisible", lockOverlay?.isAttachedToWindow == true)
                .put("activeFrameVisible", activeFrameOverlay?.isAttachedToWindow == true)
                .put("overlayPermission", Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this))
            else -> JSONObject().put("ok", false).put("error", "UNKNOWN_ACTION")
        }
    }

    /**
     * Display changes are completed on Android's main thread before replying
     * to the phone. This prevents a false "success" response while the
     * WindowManager operation is still queued.
     */
    private fun runDisplayAction(action: () -> Unit): Boolean {
        val completed = CountDownLatch(1)
        if (!mainHandler.post {
            try { action() }
            catch (error: Exception) { Log.e(TAG, "Display action failed", error) }
            finally { completed.countDown() }
        }) return false
        return try { completed.await(4, TimeUnit.SECONDS) }
        catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    /**
     * Notify the visible setup Activity only after WindowManager confirms
     * the requested display layer is attached. The Activity moves its task
     * behind the TV content; this service and its TCP listener stay alive.
     */
    private fun notifyActivity(action: String) {
        try {
            sendBroadcast(Intent(action).setPackage(packageName))
            Log.i(TAG, "Display state broadcast sent: $action")
        } catch (error: Exception) {
            Log.e(TAG, "Could not notify TV Activity: $action", error)
        }
    }

    private fun currentDisplayState(): String = when {
        lockOverlay?.isAttachedToWindow == true -> "BLACK"
        activeFrameOverlay?.isAttachedToWindow == true -> "ACTIVE_FRAME"
        else -> "NO_DISPLAY_LAYER"
    }

    /** A transparent full-screen layer with only a thin visible border. */
    private fun showActiveFrameOverlay() {
        if (activeFrameOverlay?.isAttachedToWindow == true) return
        if (activeFrameOverlay != null) activeFrameOverlay = null
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Overlay permission is missing; active frame cannot be displayed")
            return
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isClickable = false
            isFocusable = false
        }
        val border = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(dp(2), Color.rgb(35, 220, 125))
                cornerRadius = dp(8).toFloat()
            }
            isClickable = false
            isFocusable = false
        }
        val margins = dp(5)
        root.addView(border, FrameLayout.LayoutParams(-1, -1).apply {
            setMargins(margins, margins, margins, margins)
        })
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= 26)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        try {
            windowManager.addView(root, params)
            activeFrameOverlay = root
            Log.i(TAG, "Transparent active-session frame displayed")
        } catch (error: Exception) {
            Log.e(TAG, "Could not display active-session frame", error)
        }
    }

    private fun hideActiveFrameOverlay() {
        val view = activeFrameOverlay ?: return
        try {
            if (view.isAttachedToWindow) windowManager.removeView(view)
            if (!view.isAttachedToWindow) {
                activeFrameOverlay = null
                Log.i(TAG, "Active-session frame removed")
            } else {
                Log.e(TAG, "Active-session frame is still attached after removeView")
            }
        } catch (error: Exception) {
            Log.e(TAG, "Could not remove active-session frame", error)
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt().coerceAtLeast(1)


    /**
     * Lock UI is a system overlay owned by this foreground service.
     * Removing it never stops the local command listener.
     */
    private fun showLockOverlay() {
        // A stale detached View must not block a fresh overlay after the TV app
        // or window manager recreates the display surface.
        if (lockOverlay?.isAttachedToWindow == true) return
        if (lockOverlay != null) lockOverlay = null
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Overlay permission is missing")
            return
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 36, 48, 36)
            setBackgroundColor(android.graphics.Color.rgb(8, 11, 17))
            isClickable = true
            isFocusable = false
        }
        fun label(value: String, size: Float, color: Int, bottom: Int): TextView =
            TextView(this).apply {
                text = value
                textSize = size
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
                setTextColor(color)
                setPadding(12, 12, 12, bottom)
                isFocusable = false
            }
        root.addView(label("🎮", 76f, android.graphics.Color.WHITE, 12),
            LinearLayout.LayoutParams(-1, -2))
        root.addView(label("MY CYBER", 30f, android.graphics.Color.rgb(35, 220, 125), 24),
            LinearLayout.LayoutParams(-1, -2))
        root.addView(label("الوقت خلص، سلّم الدراعات وحاسب", 27f, android.graphics.Color.WHITE, 18),
            LinearLayout.LayoutParams(-1, -2))
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= 26)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE
        ).apply { gravity = Gravity.TOP or Gravity.START }
        try {
            windowManager.addView(root, params)
            lockOverlay = root
            Log.i(TAG, "Lock overlay displayed")
        } catch (error: Exception) {
            Log.e(TAG, "Could not display lock overlay", error)
        }
    }

    private fun hideLockOverlay() {
        val view = lockOverlay ?: return
        try {
            if (view.isAttachedToWindow) windowManager.removeView(view)
            // Clear the reference only after WindowManager confirms removal.
            if (!view.isAttachedToWindow) {
                lockOverlay = null
                Log.i(TAG, "Lock overlay removed; listener remains active")
            } else {
                Log.e(TAG, "Lock overlay is still attached after removeView")
            }
        } catch (error: Exception) {
            // Keep the reference so GET_STATE and the next command report the
            // real failure instead of claiming that the screen was unlocked.
            Log.e(TAG, "Could not remove lock overlay", error)
        }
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
        private const val KEY_FAILED_ATTEMPTS = "failed_pairing_attempts"
        private const val KEY_LOCKED_UNTIL = "pairing_locked_until"
        const val ACTION_SHOW_ACTIVE = "com.kamnder.mycybertv.SHOW_ACTIVE"
        const val ACTION_SHOW_BLACK = "com.kamnder.mycybertv.SHOW_BLACK"
        const val ACTION_SERVICE_SHOW_BLACK = "com.kamnder.mycybertv.SERVICE_SHOW_BLACK"
        const val ACTION_SERVICE_HIDE_BLACK = "com.kamnder.mycybertv.SERVICE_HIDE_BLACK"
        private const val TAG = "MyCyberTvService"
        private const val CHANNEL_ID = "mycyber_tv_local"
        private const val NOTIFICATION_ID = 3888
    }
}
