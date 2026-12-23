package com.kamnder.mycyber

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.util.concurrent.Executors

/** Keeps timed sessions alive independently of the WebView/activity lifecycle. */
class SessionTimerService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val store by lazy { LocalStore.get(applicationContext) }
    private var cpuWakeLock: PowerManager.WakeLock? = null
    @Volatile private var pendingTvCommands = 0
    private val tick: Runnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            store.activeSessions().forEach { session ->
                val deadline = session.endsAt
                if (deadline != null && now >= deadline) {
                    val finished = store.finishSession(session.id, deadline)
                    if (finished != null) {
                        pendingTvCommands++
                        io.execute {
                            try {
                                val tv = TvLocalClient.findByDeviceName(this@SessionTimerService, session.deviceName)
                                if (tv != null) {
                                    var delivered = false
                                    repeat(10) { attempt ->
                                        if (!delivered) {
                                            delivered = runCatching {
                                                TvLocalClient.command(tv, "SET_BLACK")
                                                true
                                            }.getOrDefault(false)
                                            if (!delivered && attempt < 9) Thread.sleep(2000L)
                                        }
                                    }
                                    if (!delivered) android.util.Log.e(TAG, "TV blackout command failed after retries: " + session.deviceName)
                                } else {
                                    android.util.Log.w(TAG, "No paired MY CYBER TV matches device: " + session.deviceName)
                                }
                            } finally {
                                handler.post {
                                    pendingTvCommands = (pendingTvCommands - 1).coerceAtLeast(0)
                                    handler.removeCallbacks(tick)
                                    handler.post(tick)
                                }
                            }
                        }
                    }
                }
            }
            val active = store.activeSessions()
            if (active.isEmpty() && pendingTvCommands == 0) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else {
                if (pendingTvCommands > 0) {
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIFICATION_ID, notification("جارٍ إرسال أمر الشاشة السوداء..."))
                } else {
                    updateNotification(active.size)
                }
                handler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        // WakeLock is an optimization only. Never let a permission/device policy
        // failure crash the timer service or close the whole application.
        runCatching {
            val power = getSystemService(POWER_SERVICE) as PowerManager
            cpuWakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MY_CYBER:SessionTimer").apply {
                setReferenceCounted(false)
                acquire(6 * 60 * 60 * 1000L)
            }
        }.onFailure {
            cpuWakeLock = null
            android.util.Log.e(TAG, "WakeLock unavailable; continuing timer without it", it)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        io.shutdown()
        cpuWakeLock?.let { if (it.isHeld) it.release() }
        cpuWakeLock = null
        super.onDestroy()
    }

    private fun startAsForeground() {
        val notification = notification("مراقبة جلسات المحل")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else startForeground(NOTIFICATION_ID, notification)
    }

    private fun updateNotification(count: Int) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, notification("متابعة $count جلسة نشطة محلياً"))
    }

    private fun notification(message: String): Notification =
        Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("MY CYBER")
            .setContentText(message)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(PendingIntent.getActivity(this, 0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .build()

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "MY CYBER - المؤقّت",
                    NotificationManager.IMPORTANCE_LOW).apply {
                    description = "تشغيل مؤقّت جلسات المحل والتحكم بالشاشات"
                    setShowBadge(false)
                })
        }
    }

    companion object {
        const val ACTION_START = "com.kamnder.mycyber.START_SESSION_MONITOR"
        private const val TAG = "MY_CYBER_TIMER"
        private const val CHANNEL_ID = "my_cyber_session_timer"
        private const val NOTIFICATION_ID = 4108

        fun start(context: android.content.Context) {
            val intent = Intent(context, SessionTimerService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                context.startForegroundService(intent)
            else context.startService(intent)
        }
    }
}
