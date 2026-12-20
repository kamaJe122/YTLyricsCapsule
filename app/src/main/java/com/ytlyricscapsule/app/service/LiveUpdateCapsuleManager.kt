package com.ytlyricscapsule.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.ytlyricscapsule.app.MainActivity
import com.ytlyricscapsule.app.R
import com.ytlyricscapsule.app.model.CapsuleHorizontalAnchor
import com.ytlyricscapsule.app.model.CapsuleMode
import com.ytlyricscapsule.app.model.CapsuleSettings
import com.ytlyricscapsule.app.model.CapsuleUiState

/**
 * Android 16+ (API 36+) Native Live Updates (Promoted Ongoing Notification & Status Bar Chip) manager.
 */
object LiveUpdateCapsuleManager {

    private const val CHANNEL_ID = "yt_lyrics_live_update_channel"
    private const val NOTIFICATION_ID = 1601
    private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    private const val MIN_UPDATE_INTERVAL_MS = 380L

    private var channelCreated = false
    private var dismissedTrackKey: String? = null
    private var lastPostedChipText: String = ""
    private var lastPostedLineText: String = ""
    private var lastPromotedChipState: Boolean = false
    private var lastPostElapsedMs: Long = 0L
    private var isCurrentlyPosted = false

    fun onUserDismissedTrack(trackKey: String) {
        if (trackKey.isNotEmpty()) {
            dismissedTrackKey = trackKey
            isCurrentlyPosted = false
        }
    }

    /** Make the next sync re-post immediately (e.g. after a notification button changed a setting). */
    fun forceRepost() {
        lastPostElapsedMs = 0L
        lastPostedLineText = ""
    }

    fun resetDismissal() {
        dismissedTrackKey = null
    }

    fun canPostPromoted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 36) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return false
            return nm.canPostPromotedNotifications()
        }
        return false
    }

    fun sync(context: Context, state: CapsuleUiState, settings: CapsuleSettings) {
        val shouldPostNative = settings.enabled &&
            state.isPlaying &&
            state.track != null &&
            (settings.capsuleMode == CapsuleMode.NATIVE_LIVE_UPDATE_ONLY ||
                settings.capsuleMode == CapsuleMode.DUAL_SMART)

        if (!shouldPostNative) {
            cancel(context)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val track = state.track ?: return
        if (dismissedTrackKey == track.identityKey) {
            return
        } else if (dismissedTrackKey != null && dismissedTrackKey != track.identityKey) {
            dismissedTrackKey = null
        }

        val chipText = state.nativeChipShortText.ifBlank { "♪" }
        val lineText = state.currentLineText.ifBlank { "${track.cleanTitle} - ${track.cleanArtist}" }
        val now = SystemClock.elapsedRealtime()

        // When user places the custom capsule on the RIGHT or CENTER in DUAL_SMART mode and the
        // custom overlay is visible, suppress the left-side native status chip so two capsules don't appear at once,
        // while keeping the rich progress notification card in the shade/lockscreen!
        val customOverlayActiveElsewhere = settings.capsuleMode == CapsuleMode.DUAL_SMART &&
            StatusBarCapsuleOverlayManager.isOverlayActivelyDisplayed() &&
            settings.horizontalAnchor != CapsuleHorizontalAnchor.LEFT
        val shouldRequestStatusBarChipPromotion = !customOverlayActiveElsewhere

        if (isCurrentlyPosted &&
            chipText == lastPostedChipText &&
            lineText == lastPostedLineText &&
            shouldRequestStatusBarChipPromotion == lastPromotedChipState &&
            now - lastPostElapsedMs < 2500L
        ) {
            return
        }
        if (isCurrentlyPosted &&
            now - lastPostElapsedMs < MIN_UPDATE_INTERVAL_MS &&
            lineText == lastPostedLineText &&
            shouldRequestStatusBarChipPromotion == lastPromotedChipState
        ) {
            return
        }

        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val contentIntent = buildTapIntent(context, track.packageName)
        val deleteIntent = PendingIntent.getBroadcast(
            context,
            NOTIFICATION_ID,
            Intent(context, LiveUpdateDismissReceiver::class.java).apply {
                action = LiveUpdateDismissReceiver.ACTION_LIVE_UPDATE_DISMISSED
                putExtra(LiveUpdateDismissReceiver.EXTRA_TRACK_KEY, track.identityKey)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val subtitle = buildString {
            append(track.cleanTitle)
            if (track.cleanArtist.isNotBlank()) {
                append(" • ")
                append(track.cleanArtist)
            }
            if (state.nextLineText.isNotBlank()) {
                append("\n下一句：")
                append(state.nextLineText)
            }
        }

        val offsetLabel = when {
            settings.lyricOffsetMs == 0 -> ""
            settings.lyricOffsetMs > 0 -> " · 歌詞提前 %.1f 秒".format(settings.lyricOffsetMs / 1000f)
            else -> " · 歌詞延後 %.1f 秒".format(-settings.lyricOffsetMs / 1000f)
        }

        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_lyrics_note)
            .setContentTitle(lineText)
            .setContentText("${track.cleanTitle} • ${track.cleanArtist}$offsetLabel")
            .addAction(buildControlAction(context, CapsuleControlReceiver.ACTION_LYRICS_LATER, "⏪ 歌詞慢 0.5s", 201))
            .addAction(buildControlAction(context, CapsuleControlReceiver.ACTION_LYRICS_EARLIER, "歌詞快 0.5s ⏩", 202))
            .addAction(buildControlAction(context, CapsuleControlReceiver.ACTION_TURN_OFF, "✕ 關閉膠囊", 203))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setColorized(false)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(contentIntent)
            .setDeleteIntent(deleteIntent)

        if (Build.VERSION.SDK_INT >= 36) {
            if (shouldRequestStatusBarChipPromotion) {
                builder.addExtras(Bundle().apply {
                    putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
                })
                builder.setShortCriticalText(chipText)
            }

            val progressPermille = (state.songProgress.coerceIn(0f, 1f) * 1000f).toInt()
            val progressStyle = Notification.ProgressStyle()
                .setStyledByProgress(false)
                .addProgressSegment(
                    Notification.ProgressStyle.Segment(1000)
                        .setColor(0xFFFF0033.toInt())
                )
                .setProgress(progressPermille)
            builder.setStyle(progressStyle)
            builder.setSubText(state.nextLineText.takeIf { it.isNotBlank() })
        } else {
            builder.setStyle(Notification.BigTextStyle().bigText(subtitle))
        }

        nm.notify(NOTIFICATION_ID, builder.build())
        lastPostedChipText = chipText
        lastPostedLineText = lineText
        lastPromotedChipState = shouldRequestStatusBarChipPromotion
        lastPostElapsedMs = now
        isCurrentlyPosted = true
    }

    fun cancel(context: Context) {
        if (!isCurrentlyPosted) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm?.cancel(NOTIFICATION_ID)
        isCurrentlyPosted = false
        lastPostedChipText = ""
        lastPostedLineText = ""
    }

    private fun ensureChannel(context: Context) {
        if (channelCreated) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "即時動態歌詞膠囊 (Live Updates)",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "於 Android 16+ 狀態列膠囊與鎖定畫面顯示即時同步歌詞"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
        channelCreated = true
    }

    private fun buildControlAction(
        context: Context,
        action: String,
        title: String,
        requestCode: Int
    ): Notification.Action {
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, CapsuleControlReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(
            Icon.createWithResource(context, R.drawable.ic_lyrics_note),
            title,
            pi
        ).build()
    }

    private fun buildTapIntent(context: Context, sourcePackage: String): PendingIntent {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(sourcePackage)
            ?: Intent(context, MainActivity::class.java)
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            context,
            100,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
