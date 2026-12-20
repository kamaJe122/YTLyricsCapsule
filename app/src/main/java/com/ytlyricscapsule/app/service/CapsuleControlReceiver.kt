package com.ytlyricscapsule.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ytlyricscapsule.app.data.SettingsRepository

/**
 * Handles the action buttons on the lyrics notification:
 * nudge the lyric timing by ±0.5s, or turn the lyrics capsule off.
 */
class CapsuleControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val appContext = context.applicationContext
        SettingsRepository.init(appContext)
        LyricsCoordinator.init(appContext)
        when (intent?.action) {
            ACTION_TURN_OFF -> SettingsRepository.update { it.copy(enabled = false) }
            ACTION_LYRICS_EARLIER -> SettingsRepository.update {
                it.copy(lyricOffsetMs = (it.lyricOffsetMs + OFFSET_STEP_MS).coerceIn(-10_000, 10_000))
            }
            ACTION_LYRICS_LATER -> SettingsRepository.update {
                it.copy(lyricOffsetMs = (it.lyricOffsetMs - OFFSET_STEP_MS).coerceIn(-10_000, 10_000))
            }
            else -> return
        }
        LiveUpdateCapsuleManager.forceRepost()
        LyricsCoordinator.requestImmediateSync(appContext)
        CapsuleToggleTileService.requestRefresh(appContext)
    }

    companion object {
        const val ACTION_TURN_OFF = "com.ytlyricscapsule.app.ACTION_CAPSULE_TURN_OFF"
        const val ACTION_LYRICS_EARLIER = "com.ytlyricscapsule.app.ACTION_LYRICS_EARLIER"
        const val ACTION_LYRICS_LATER = "com.ytlyricscapsule.app.ACTION_LYRICS_LATER"
        private const val OFFSET_STEP_MS = 500
    }
}
