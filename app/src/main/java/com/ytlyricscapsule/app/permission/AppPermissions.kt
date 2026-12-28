package com.ytlyricscapsule.app.permission

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.pm.PackageInfoCompat
import com.ytlyricscapsule.app.data.SettingsRepository
import com.ytlyricscapsule.app.model.CapsuleMode
import com.ytlyricscapsule.app.util.PermissionHelper

/**
 * 需要手機允許的全部項目。每次更新後第一次打開 App 時檢查一次，缺的一次列出來（[PermissionActivity]）。
 * 只列有在用的功能；以後新功能要用手機權限，一定要在 [all] 加一項。
 */
object AppPermissions {
    data class Item(
        val key: String,
        /** 和系統設定頁上的名稱接近，才找得到 */
        val title: String,
        val why: String,
        val on: Boolean,
        /** 手機會跳視窗問的；空的 = 只能到設定頁打開開關 */
        val ask: List<String>,
        val settings: Intent,
        /** 使用者說不需要，不用再提醒 */
        val ignored: Boolean,
    )

    fun all(context: Context): List<Item> {
        val prefs = prefs(context)
        val pkg = Uri.parse("package:${context.packageName}")
        SettingsRepository.init(context)
        val mode = SettingsRepository.settings.value.capsuleMode
        val now = PermissionHelper.checkAll(context)
        return buildList {
            fun item(
                key: String, title: String, why: String, on: Boolean, ask: List<String> = emptyList(),
                page: Intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg),
            ) = add(Item(key, title, why, on, ask, page, prefs.getBoolean("ignored_$key", false)))

            item("listener", "通知存取權", "知道正在播哪一首、唱到哪裡。如果顯示「受限制的設定」：設定 → 應用程式 → YT 歌詞小膠囊 → 右上角 ⋮ → 允許受限制的設定",
                now.notificationListenerGranted, page = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            if (mode != CapsuleMode.NATIVE_LIVE_UPDATE_ONLY) {
                item("accessibility", "無障礙", "讓歌詞膠囊放在狀態列的左邊或右邊，不會讀取螢幕內容",
                    now.accessibilityOverlayGranted, page = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                // 只是備用：無障礙開著就用不到
                if (!now.accessibilityOverlayGranted) {
                    item("overlay", "顯示在其他應用程式上層", "備用：不想開無障礙時，膠囊會改放在狀態列下方",
                        now.systemOverlayGranted, page = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg))
                }
            }
            if (mode != CapsuleMode.CUSTOM_OVERLAY_ONLY) {
                item("notifications", "通知", "顯示即時歌詞卡", NotificationManagerCompat.from(context).areNotificationsEnabled(),
                    if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList(),
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                if (Build.VERSION.SDK_INT >= 36) {
                    item("live", "即時動態", "在狀態列顯示 Android 原生的歌詞膠囊", now.promotedLiveUpdatesAllowed,
                        page = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }
            }
            item("install", "安裝不明應用程式", "直接在 App 裡更新到新版", context.packageManager.canRequestPackageInstalls(),
                page = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkg))
        }
    }

    /** 沒開的，不含使用者說不需要的 */
    fun missing(context: Context) = all(context).filter { !it.on && !it.ignored }

    /** 這一版還沒看過的話，回傳缺幾個；看過了、或都開好了 = 0 */
    fun due(context: Context): Int {
        if (prefs(context).getLong("checkedVersion", 0) == version(context)) return 0
        return missing(context).size.also { if (it == 0) markSeen(context) }
    }

    fun markSeen(context: Context) = prefs(context).edit().putLong("checkedVersion", version(context)).apply()

    fun setIgnored(context: Context, key: String, ignored: Boolean) =
        prefs(context).edit().putBoolean("ignored_$key", ignored).apply()

    fun open(context: Context) = context.startActivity(Intent(context, PermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    private fun prefs(context: Context) = context.getSharedPreferences("app_permissions", Context.MODE_PRIVATE)

    private fun version(context: Context): Long =
        PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))
}
