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
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.PowerManager
import java.util.concurrent.Executors

/** Keeps timed sessions alive independently of the WebView/activity lifecycle. */
class SessionTimerService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val store by lazy { LocalStore.get(applicationContext) }
    private var cpuWakeLock: PowerManager.WakeLock? = null
    private val inFlightTvCommands = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val tick: Runnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            store.activeSessions().forEach { session ->
                val deadline = session.endsAt
                if (deadline != null && now >= deadline) {
                    val finished = store.finishSession(session.id, deadline)
                    if (finished != null) {
                        runCatching {
                            val alarm = ToneGenerator(AudioManager.STREAM_ALARM, 92)
                            alarm.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 2600)
                            handler.postDelayed({ runCatching { alarm.release() } }, 3000L)
                        }.onFailure { android.util.Log.w(TAG, "Expiry sound unavailable", it) }
                        android.util.Log.i(TAG, "Session expired locally; durable TV lock command queued: " + session.deviceName)
                        sendBroadcast(Intent(ACTION_SESSION_FINISHED).setPackage(packageName)
                            .putExtra("sessionId", session.id).putExtra("deviceName", session.deviceName))
                    }
                }
            }
            store.pendingTvLockCommands().forEach { command ->
                if (inFlightTvCommands.add(command.id)) {
                    io.execute {
                        var delivered = false
                        var error = "لم يتم العثور على شاشة مقترنة بهذا الاسم."
                        try {
                            val tv = TvLocalClient.findByDeviceName(this@SessionTimerService, command.deviceName)
                            if (tv == null) {
                                // A counter without a paired TV is valid: close its session locally
                                // and retire the optional screen command without retrying forever.
                                delivered = true
                                android.util.Log.i(TAG, "No TV paired to " + command.deviceName + "; blackout skipped.")
                            } else {
                                repeat(3) { attempt ->
                                    if (!delivered) {
                                        // A queued lock belongs to an older session. If this
                                        // counter has already started a new session, retire the
                                        // stale command instead of blacking out the active screen.
                                        val hasNewActiveSession = store.activeSessions().any {
                                            it.deviceName.trim().equals(command.deviceName.trim(), ignoreCase = true)
                                        }
                                        if (hasNewActiveSession) {
                                            delivered = true
                                            error = "SUPERSEDED_BY_ACTIVE_SESSION"
                                            android.util.Log.i(TAG, "Skipping stale TV blackout for " + command.deviceName + ": a new session is active.")
                                        } else {
                                            runCatching {
                                                TvLocalClient.command(tv, "SET_BLACK", command.sessionId)
                                                delivered = true
                                            }.onFailure { error = it.message ?: "فشل اتصال الشاشة." }
                                        }
                                        if (!delivered && attempt < 2) Thread.sleep(1500L)
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            error = e.message ?: "تعذر إرسال أمر الشاشة."
                        }
                        store.recordTvLockAttempt(command.id, delivered, error)
                        if (!delivered) android.util.Log.e(TAG, "TV blackout attempt failed for " + command.deviceName + ": " + error)
                        handler.post {
                            inFlightTvCommands.remove(command.id)
                            handler.removeCallbacks(tick)
                            handler.post(tick)
                        }
                    }
                }
            }
            val active = store.activeSessions()
            val queued = store.hasPendingTvLockCommands() || inFlightTvCommands.isNotEmpty()
            if (active.isEmpty() && !queued) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else {
                if (queued) {
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIFICATION_ID, notification("جارٍ تأكيد إظلام الشاشة تلقائياً..."))
                } else updateNotification(active.size)
                handler.postDelayed(this, 1500L)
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
        const val ACTION_SESSION_FINISHED = "com.kamnder.mycyber.SESSION_FINISHED"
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
