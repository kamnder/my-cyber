package com.kamnder.mycybertv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

/**
 * Starts the local command listener and requests the lock screen after boot.
 * MY CYBER TV is intentionally not registered as the HOME launcher, so the
 * OEM TV/HDMI activity can remain underneath and become visible when our UI
 * is backgrounded for an active gaming session.
 */
class TvBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        try {
            val serviceIntent = Intent(context, LocalTvCommandService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        } catch (error: Exception) {
            Log.e(TAG, "Could not start local TV command service", error)
        }

        try {
            val screenIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_LOCKED, true)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            context.startActivity(screenIntent)
            Log.i(TAG, "MY CYBER TV lock screen launch requested for $action")
        } catch (error: Exception) {
            // Some TV firmwares block background activity starts from boot.
            // In that case the user may need to allow MY CYBER TV auto-start
            // in the TV's system settings; do not make it the HOME launcher.
            Log.e(TAG, "TV firmware blocked automatic activity launch; HOME launcher fallback is available", error)
        }
    }

    companion object {
        private const val TAG = "MyCyberTvBoot"
    }
}
