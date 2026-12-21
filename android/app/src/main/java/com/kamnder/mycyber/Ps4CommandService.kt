package com.kamnder.mycyber

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import com.kamnder.mycyber.ps4.Ps4LocalRuntime

/**
 * Owns the shop-side PS4 command listener independently of the Activity lifecycle.
 * The service starts only after the native Firebase app/shop configuration is present.
 */
class Ps4CommandService : Service() {
    inner class LocalBinder : Binder() {
        fun runtime(): Ps4LocalRuntime? = ps4Runtime
    }

    private val binder = LocalBinder()
    private var ps4Runtime: Ps4LocalRuntime? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        val shopId = intent?.getStringExtra(EXTRA_SHOP_ID)
            ?: BuildConfig.MY_CYBER_SHOP_ID
        if (BuildConfig.FIREBASE_ANDROID_APP_ID.isBlank() || shopId.isBlank()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        if (ps4Runtime == null) {
            ps4Runtime = runCatching {
                Ps4LocalRuntime(applicationContext, shopId)
            }.getOrElse {
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }

        ps4Runtime?.takeIf { it.hasAuthenticatedMember() }?.startCommandListener { error ->
            android.util.Log.e("MY_CYBER_PS4", "PS4 command listener failed", error)
            updateNotification("تعذر الاتصال بأوامر PS4. افتح التطبيق للتحقق من الحساب والاتصال.")
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Deliberately keep the started foreground service alive when the app task is swiped away.
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        ps4Runtime?.close()
        ps4Runtime = null
        super.onDestroy()
    }

    private fun updateNotification(message: String) {
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("MY CYBER")
            .setContentText(message)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun startAsForeground() {
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("MY CYBER")
            .setContentText("اتصال المحل واستقبال أوامر PS4")
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "MY CYBER - PS4",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "استقبال أوامر إدارة جلسات PS4 في المحل"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    companion object {
        const val EXTRA_SHOP_ID = "com.kamnder.mycyber.EXTRA_SHOP_ID"
        private const val CHANNEL_ID = "my_cyber_ps4_runtime"
        private const val NOTIFICATION_ID = 4107
    }
}
