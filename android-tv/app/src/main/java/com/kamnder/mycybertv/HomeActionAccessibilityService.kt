package com.kamnder.mycybertv

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Intent
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/** Executes the same global HOME action as the physical remote button. */
class HomeActionAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val foregroundPackage = event.packageName?.toString() ?: return
        sendBroadcast(
            Intent(LocalTvCommandService.ACTION_SETTINGS_WINDOW_FOREGROUND)
                .setPackage(packageName)
                .putExtra(LocalTvCommandService.EXTRA_FOREGROUND_PACKAGE, foregroundPackage)
        )
    }
    override fun onInterrupt() = Unit

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile private var instance: HomeActionAccessibilityService? = null

        fun requestHome(): Boolean = try {
            instance?.performGlobalAction(GLOBAL_ACTION_HOME) ?: false
        } catch (_: Exception) { false }

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val component = ComponentName(context, HomeActionAccessibilityService::class.java).flattenToString()
            return enabled.split(':').any { it.equals(component, ignoreCase = true) }
        }
    }
}
