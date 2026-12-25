package com.dnyr.ai.automation

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * User-authorized bridge for visible, on-device UI automation.
 * Do not add hidden monitoring or bypass Android security boundaries here.
 */
class DnyrAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Events are intentionally not persisted. Task-specific processing will be added
        // behind an explicit, visible execution session.
    }

    override fun onInterrupt() = Unit

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
}
