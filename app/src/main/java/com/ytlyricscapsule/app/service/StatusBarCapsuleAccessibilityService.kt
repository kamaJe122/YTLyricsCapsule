package com.ytlyricscapsule.app.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import com.ytlyricscapsule.app.data.SettingsRepository

/**
 * Minimal, zero-content-reading AccessibilityService used strictly to obtain a
 * `TYPE_ACCESSIBILITY_OVERLAY` window context capable of drawing in the top-left Status Bar area.
 */
class StatusBarCapsuleAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        SettingsRepository.init(applicationContext)
        LyricsCoordinator.init(applicationContext)
        StatusBarCapsuleOverlayManager.onAccessibilityServiceConnected(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally no-op: we never inspect window content or user interactions.
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        StatusBarCapsuleOverlayManager.onAccessibilityServiceDisconnected()
        super.onDestroy()
    }
}
