package com.ytlyricscapsule.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Records when a user manually dismisses the Android 16 Live Update notification
 * so we do not spam-repost for the same song (preventing the OS/user from revoking promotion permission).
 */
class LiveUpdateDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == ACTION_LIVE_UPDATE_DISMISSED) {
            val trackKey = intent.getStringExtra(EXTRA_TRACK_KEY).orEmpty()
            LiveUpdateCapsuleManager.onUserDismissedTrack(trackKey)
        }
    }

    companion object {
        const val ACTION_LIVE_UPDATE_DISMISSED = "com.ytlyricscapsule.app.ACTION_LIVE_UPDATE_DISMISSED"
        const val EXTRA_TRACK_KEY = "extra_track_key"
    }
}
