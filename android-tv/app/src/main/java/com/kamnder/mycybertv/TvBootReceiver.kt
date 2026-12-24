package com.kamnder.mycybertv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

/**
 * Restores the MY CYBER TV lock screen and local command service after the TV boots.
 * Android reconnects to previously saved Wi-Fi networks automatically.
 */
class TvBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return

        try {
            val serviceIntent = Intent(context, LocalTvCommandService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }

            val screenIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_LOCKED, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            context.startActivity(screenIntent)
            Log.i("MyCyberTvBoot", "MY CYBER TV startup requested")
        } catch (error: Exception) {
            Log.e("MyCyberTvBoot", "Could not restore MY CYBER TV after boot", error)
        }
    }
}
