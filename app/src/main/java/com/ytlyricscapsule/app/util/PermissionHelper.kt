package com.ytlyricscapsule.app.util

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.ytlyricscapsule.app.service.LiveUpdateCapsuleManager
import com.ytlyricscapsule.app.service.MediaNotificationListenerService
import com.ytlyricscapsule.app.service.StatusBarCapsuleAccessibilityService
import com.ytlyricscapsule.app.service.StatusBarCapsuleOverlayManager

data class PermissionSnapshot(
    val notificationListenerGranted: Boolean = false,
    val accessibilityOverlayGranted: Boolean = false,
    val systemOverlayGranted: Boolean = false,
    val postNotificationsGranted: Boolean = false,
    val promotedLiveUpdatesAllowed: Boolean = false,
    val isAndroid16OrAbove: Boolean = Build.VERSION.SDK_INT >= 36
)

object PermissionHelper {

    fun checkAll(context: Context): PermissionSnapshot {
        return PermissionSnapshot(
            notificationListenerGranted = isNotificationListenerEnabled(context),
            accessibilityOverlayGranted = isAccessibilityServiceEnabled(context) ||
                StatusBarCapsuleOverlayManager.isAccessibilityConnected(),
            systemOverlayGranted = Settings.canDrawOverlays(context),
            postNotificationsGranted = isPostNotificationsGranted(context),
            promotedLiveUpdatesAllowed = LiveUpdateCapsuleManager.canPostPromoted(context),
            isAndroid16OrAbove = Build.VERSION.SDK_INT >= 36
        )
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        val cn = ComponentName(context, MediaNotificationListenerService::class.java)
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?: return false
        return flat.split(":").any { ComponentName.unflattenFromString(it) == cn }
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expected = ComponentName(context, StatusBarCapsuleAccessibilityService::class.java)
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabledServices.split(":").any { ComponentName.unflattenFromString(it) == expected }
    }

    fun isPostNotificationsGranted(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun openNotificationListenerSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openSystemOverlaySettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openPromotedNotificationsSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= 36) {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
        openAppDetailsSettings(context)
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
