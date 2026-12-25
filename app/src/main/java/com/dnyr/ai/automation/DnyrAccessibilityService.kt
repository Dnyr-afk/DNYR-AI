package com.dnyr.ai.automation

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

/**
 * User-enabled, on-device accessibility bridge.
 * Screen text is inspected only on explicit user request and is never uploaded or persisted.
 */
class DnyrAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        activeService = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Events are intentionally not collected or retained.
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

    private fun allNodes(root: AccessibilityNodeInfo?, visit: (AccessibilityNodeInfo) -> Boolean): Boolean {
        if (root == null) return false
        if (visit(root)) return true
        for (i in 0 until root.childCount) {
            if (allNodes(root.getChild(i), visit)) return true
        }
        return false
    }

    private fun nodeLabel(node: AccessibilityNodeInfo): String =
        listOfNotNull(node.text?.toString(), node.contentDescription?.toString())
            .joinToString(" ").trim()

    private fun clickText(query: String): Boolean {
        val needle = query.trim().lowercase(Locale.ROOT)
        if (needle.isBlank()) return false
        var clicked = false
        allNodes(rootInActiveWindow) { node ->
            val label = nodeLabel(node).lowercase(Locale.ROOT)
            if (label.contains(needle) && (node.isClickable || node.parent?.isClickable == true)) {
                val target = if (node.isClickable) node else node.parent
                clicked = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                clicked
            } else false
        }
        return clicked
    }

    private fun visibleText(): String {
        val lines = linkedSetOf<String>()
        allNodes(rootInActiveWindow) { node ->
            val label = nodeLabel(node)
            if (label.isNotBlank()) lines.add(label)
            false
        }
        return lines.take(80).joinToString("\n").take(6000)
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (activeService === this) activeService = null
        return super.onUnbind(intent)
    }

    companion object {
        @Volatile private var activeService: DnyrAccessibilityService? = null

        fun perform(action: String): Boolean =
            activeService?.performNamedAction(action) ?: false

        fun clickVisibleText(text: String): Boolean =
            activeService?.clickText(text) ?: false

        fun readVisibleScreen(): String =
            activeService?.visibleText() ?: "خدمة التحكم غير مفعّلة."
    }
}
