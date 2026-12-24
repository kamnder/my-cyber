package com.kamnder.mycybertv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

/**
 * Starts the always-on local command listener and requests the lock Activity
 * after boot. MY CYBER TV is intentionally NOT registered as the HOME app:
 * finishing the lock Activity on SET_ACTIVE must return to the previous
 * TV/HDMI content instead of Android immediately relaunching this Activity.
 *
 * Some Android TV firmware blocks Activity launches from BOOT_COMPLETED.
 * On those devices the listener still starts, but automatic lock-screen
 * launch at boot may require a firmware-supported autostart permission.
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
            Log.e(TAG, "TV firmware blocked automatic lock-screen launch after boot", error)
        }
    }

    companion object {
        private const val TAG = "MyCyberTvBoot"
    }
}
