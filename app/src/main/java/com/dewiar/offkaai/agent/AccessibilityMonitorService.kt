package com.dewiar.offkaai.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityEvent

/**
 * Reads the accessibility tree of the active window (Stage 2 "eyes" of the agent).
 * The user enables it in Settings -> Accessibility -> Offka AI Screen Agent.
 */
class AccessibilityMonitorService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        serviceInfo = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.DEFAULT
            notificationTimeout = 200
        }
        AgentLog.i("accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val nodes: List<ScreenNode> = ScreenNodeParser.from(rootInActiveWindow)
        AgentLog.i("screen ${event.packageName} nodes=${nodes.size}")
    }

    override fun onInterrupt() {
        AgentLog.i("accessibility service interrupted")
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    companion object {
        /** null until the user switches the service on. */
        var instance: AccessibilityMonitorService? = null
    }
}
