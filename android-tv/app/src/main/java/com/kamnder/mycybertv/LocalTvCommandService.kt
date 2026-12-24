package com.kamnder.mycybertv

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.net.wifi.WifiManager
import android.util.Log
import java.net.InetSocketAddress
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.ServerSocket
import java.security.SecureRandom
import android.util.Base64
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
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
    private var sessionFrameView: FrameLayout? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, notification())
        ensurePin()
        acquireRuntimeLocks()
        ensureListener()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureListener()
        return START_STICKY
    }

    override fun onDestroy() {
        removeSessionFrame()
        try { server?.close() } catch (_: Exception) { }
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
                removeSessionFrame()
                sendBroadcast(Intent(ACTION_SHOW_BLACK).setPackage(packageName))
                showLockedScreen()
                JSONObject().put("ok", true).put("state", "BLACK")
            }
            "SET_ACTIVE" -> {
                // Draw the transparent session frame first. If Android overlay
                // permission is missing, report a real failure instead of a fake success.
                if (!showSessionFrame()) {
                    return JSONObject().put("ok", false).put("error", "OVERLAY_PERMISSION_REQUIRED")
                }
                // Preserve the known-good activity dismissal and local command flow.
                sendBroadcast(Intent(ACTION_SHOW_ACTIVE).setPackage(packageName))
                hideSetupScreen()
                JSONObject().put("ok", true).put("state", "ACTIVE")
            }
            "GET_STATE" -> JSONObject().put("ok", true).put("paired", true).put("state", "READY")
            else -> JSONObject().put("ok", false).put("error", "UNKNOWN_ACTION")
        }
    }


    /**
     * Adds a transparent, non-interactive rectangular frame over the Android TV
     * surface for the duration of a session. It does not change HDMI input or
     * draw over an external HDMI signal.
     */
    private fun showSessionFrame(): Boolean = onMainThread {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Log.e(TAG, "Cannot show session frame: overlay permission is not granted")
            return@onMainThread false
        }
        if (sessionFrameView != null) return@onMainThread true

        try {
            val frame = FrameLayout(this).apply {
                setBackgroundColor(Color.TRANSPARENT)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val border = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(2), Color.argb(220, 21, 148, 71))
                    cornerRadius = dp(2).toFloat()
                }
                isClickable = false
                isFocusable = false
            }
            frame.addView(border, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ).apply {
                setMargins(dp(12), dp(12), dp(12), dp(12))
            })

            val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                title = "MY CYBER TV session frame"
            }
            val manager = getSystemService(WINDOW_SERVICE) as WindowManager
            manager.addView(frame, params)
            sessionFrameView = frame
            Log.i(TAG, "Transparent session frame shown")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Could not show transparent session frame", e)
            false
        }
    }

    private fun removeSessionFrame(): Boolean = onMainThread {
        val frame = sessionFrameView ?: return@onMainThread true
        try {
            val manager = getSystemService(WINDOW_SERVICE) as WindowManager
            manager.removeView(frame)
            sessionFrameView = null
            Log.i(TAG, "Transparent session frame removed")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Could not remove transparent session frame", e)
            sessionFrameView = null
            false
        }
    }

    private fun onMainThread(action: () -> Boolean): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper()) return action()
        val result = AtomicBoolean(false)
        val latch = CountDownLatch(1)
        mainHandler.post {
            try { result.set(action()) }
            catch (e: Exception) { Log.e(TAG, "Main-thread overlay operation failed", e) }
            finally { latch.countDown() }
        }
        return try { latch.await(4, TimeUnit.SECONDS) && result.get() }
        catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt().coerceAtLeast(1)

    private fun hideSetupScreen() {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_ACTIVE, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    private fun showLockedScreen() {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_LOCKED, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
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
        private const val TAG = "MyCyberTvService"
        private const val CHANNEL_ID = "mycyber_tv_local"
        private const val NOTIFICATION_ID = 3888
    }
}
