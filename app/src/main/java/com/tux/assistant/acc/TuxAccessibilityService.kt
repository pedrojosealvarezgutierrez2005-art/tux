package com.tux.assistant.acc

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.tux.assistant.tools.AccessibilityBridge

class TuxAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityBridge.service = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Tux reads the screen on demand, not on every event: less battery, more privacy.
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        AccessibilityBridge.service = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        AccessibilityBridge.service = null
        super.onDestroy()
    }
}
