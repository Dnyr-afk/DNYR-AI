package com.dnyr.ai.automation

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import java.util.Locale

/**
 * User-enabled, on-device accessibility bridge.
 * Screen text is inspected only on explicit user request and is never uploaded or persisted.
 */
class DnyrAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = serviceInfo.apply {
            flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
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

    private fun normalize(value: String) = value.lowercase(Locale.ROOT)
        .replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
        .replace('ة', 'ه').replace('ى', 'ي').trim()

    private fun clickText(query: String): Boolean {
        val needle = normalize(query)
        if (needle.isBlank()) return false
        var clicked = false
        allNodes(rootInActiveWindow) { node ->
            val label = normalize(nodeLabel(node))
            if (label.contains(needle) && (node.isClickable || node.parent?.isClickable == true)) {
                val target = if (node.isClickable) node else node.parent
                clicked = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
                clicked
            } else false
        }
        return clicked
    }

    private fun tapAt(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 90))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun swipeBetween(x1: Float, y1: Float, x2: Float, y2: Float, duration: Long = 420): Boolean {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration.coerceIn(120, 1800)))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun scrollScreen(direction: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val action = if (direction == "down") AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        var target: AccessibilityNodeInfo? = null
        allNodes(root) { node ->
            if (node.isScrollable) { target = AccessibilityNodeInfo.obtain(node); true } else false
        }
        val ok = target?.performAction(action) == true
        target?.recycle()
        return ok || swipeBetween(
            resources.displayMetrics.widthPixels * .5f,
            resources.displayMetrics.heightPixels * if (direction == "down") .78f else .28f,
            resources.displayMetrics.widthPixels * .5f,
            resources.displayMetrics.heightPixels * if (direction == "down") .28f else .78f
        )
    }

    private fun enterText(value: String): Boolean {
        val root = rootInActiveWindow ?: return false
        var target: AccessibilityNodeInfo? = null
        allNodes(root) { node ->
            if (node.isFocused && node.isEditable) { target = AccessibilityNodeInfo.obtain(node); true } else false
        }
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
        val ok = target?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) == true
        target?.recycle()
        return ok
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

    /**
     * Opens the first visible conversation row in WhatsApp's chat list.
     * This is intentionally limited to WhatsApp and chooses a visible, labelled
     * clickable row below the app toolbar; it does not send or modify messages.
     */
    private fun clickFirstWhatsAppConversation(): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() !in setOf("com.whatsapp", "com.whatsapp.w4b")) return false

        val rootBounds = android.graphics.Rect().also(root::getBoundsInScreen)
        val candidates = mutableListOf<Pair<Int, AccessibilityNodeInfo>>()

        fun collect(node: AccessibilityNodeInfo?) {
            if (node == null) return
            val bounds = android.graphics.Rect().also(node::getBoundsInScreen)
            val label = nodeLabel(node)
            val hasTextDescendant = label.isNotBlank() || (0 until node.childCount).any { index ->
                val child = node.getChild(index)
                val found = child?.let { nodeLabel(it).isNotBlank() } == true
                child?.recycle()
                found
            }
            val excluded = label.lowercase(Locale.ROOT).let {
                it.contains("بحث") || it.contains("search") || it.contains("الكاميرا") ||
                    it.contains("camera") || it.contains("المزيد") || it.contains("more options") ||
                    it.contains("المجتمعات") || it.contains("communities") ||
                    it.contains("الحالة") || it.contains("status") || it.contains("المكالمات") ||
                    it.contains("calls") || it.contains("محادثة جديدة") || it.contains("new chat")
            }
            val belowToolbar = bounds.top > rootBounds.top + (rootBounds.height() * 0.12f).toInt()
            val inListArea = bounds.bottom < rootBounds.bottom - (rootBounds.height() * 0.08f).toInt()
            if (node.isClickable && hasTextDescendant && !excluded && belowToolbar && inListArea &&
                bounds.width() > rootBounds.width() * 0.45f && bounds.height() > 24) {
                candidates.add(bounds.top to AccessibilityNodeInfo.obtain(node))
            }
            for (i in 0 until node.childCount) collect(node.getChild(i))
        }

        collect(root)
        val target = candidates.minByOrNull { it.first }?.second
        candidates.forEach { it.second.recycle() }
        return target?.let {
            try { it.performAction(AccessibilityNodeInfo.ACTION_CLICK) } finally { it.recycle() }
        } ?: false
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

        fun clickFirstWhatsAppConversation(): Boolean =
            activeService?.clickFirstWhatsAppConversation() ?: false

        fun readVisibleScreen(): String =
            activeService?.visibleText() ?: "خدمة التحكم غير مفعّلة."

        fun tap(x: Float, y: Float): Boolean = activeService?.tapAt(x, y) ?: false
        fun swipe(x1: Float, y1: Float, x2: Float, y2: Float): Boolean =
            activeService?.swipeBetween(x1, y1, x2, y2) ?: false
        fun scroll(direction: String): Boolean = activeService?.scrollScreen(direction) ?: false
        fun typeText(value: String): Boolean = activeService?.enterText(value) ?: false
    }
}
