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
import java.util.concurrent.Executors

/** Keeps timed sessions alive independently of the WebView/activity lifecycle. */
class SessionTimerService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val store by lazy { LocalStore.get(applicationContext) }
    private val tick = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            store.activeSessions().forEach { session ->
                val deadline = session.endsAt
                if (deadline != null && now >= deadline) {
                    val finished = store.finishSession(session.id, deadline)
                    if (finished != null) {
                        io.execute {
                            runCatching {
                                TvLocalClient.findByDeviceName(this@SessionTimerService, session.deviceName)
                                    ?.let { TvLocalClient.command(it, "SET_BLACK") }
                            }.onFailure { android.util.Log.e(TAG, "Could not black out paired TV", it) }
                        }
                    }
                }
            }
            val active = store.activeSessions()
            if (active.isEmpty()) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else {
                updateNotification(active.size)
                handler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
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
