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

    @Volatile private var lastForegroundApp: String? = null

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val foregroundPackage = event.packageName?.toString()?.takeIf { it.isNotBlank() } ?: return
        val prefs = getSharedPreferences(LocalTvCommandService.PREFS, Context.MODE_PRIVATE)
        val state = prefs.getString(LocalTvCommandService.KEY_SCREEN_STATE, "SETUP")
        val homePackage = runCatching {
            packageManager.resolveActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                0
            )?.activityInfo?.packageName
        }.getOrNull()

        // Remember the app the customer was using before HOME was pressed.
        if (foregroundPackage != packageName && foregroundPackage != homePackage) {
            lastForegroundApp = foregroundPackage
        }

        sendBroadcast(
            Intent(LocalTvCommandService.ACTION_SETTINGS_WINDOW_FOREGROUND)
                .setPackage(packageName)
                .putExtra(LocalTvCommandService.EXTRA_FOREGROUND_PACKAGE, foregroundPackage)
        )

        // Without Device Owner, Android cannot enforce a true kiosk. This is a
        // best-effort HOME recovery: when the configured launcher appears during
        // a paid session, return to the app that was in the foreground.
        if (foregroundPackage == homePackage && (state == "ACTIVE" || state == "ACTIVE_REQUESTED")) {
            val previous = lastForegroundApp
            val resumeIntent = previous?.takeIf { it != packageName }?.let {
                packageManager.getLaunchIntentForPackage(it)
            }
            try {
                if (resumeIntent != null) {
                    resumeIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    startActivity(resumeIntent)
                } else {
                    startActivity(Intent(this, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        putExtra(MainActivity.EXTRA_ACTIVE, true)
                    })
                }
            } catch (_: Exception) {
                // Leave the normal foreground flow untouched if the TV blocks relaunch.
            }
        } else if (foregroundPackage == homePackage && state == "LOCKED") {
            try {
                startActivity(Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(MainActivity.EXTRA_LOCKED, true)
                })
            } catch (_: Exception) { }
        }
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
