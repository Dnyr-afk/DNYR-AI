package com.dnyr.ai.automation

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Explicit navigation bridge. It performs only the named Android global actions.
 * It does not inspect screen contents, monitor other apps, click, or type.
 */
class DnyrAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        activeService = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No event content is collected or retained.
    }

    override fun onInterrupt() = Unit

    private fun performNamedAction(action: String): Boolean {
        val globalAction = when (action) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            "recents" -> GLOBAL_ACTION_RECENTS
            else -> return false
        }
        return performGlobalAction(globalAction)
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (activeService === this) activeService = null
        return super.onUnbind(intent)
    }

    companion object {
        @Volatile private var activeService: DnyrAccessibilityService? = null

        fun perform(action: String): Boolean =
            activeService?.performNamedAction(action) ?: false
    }
}
