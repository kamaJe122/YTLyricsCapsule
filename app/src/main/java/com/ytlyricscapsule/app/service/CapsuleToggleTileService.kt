package com.ytlyricscapsule.app.service

import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.ytlyricscapsule.app.R
import com.ytlyricscapsule.app.data.SettingsRepository

/**
 * Quick Settings tile ("歌詞膠囊") in the pull-down notification shade that turns the whole
 * lyrics capsule (status bar capsule + Live Update notification) on or off with one tap.
 */
class CapsuleToggleTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        SettingsRepository.init(applicationContext)
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        SettingsRepository.init(applicationContext)
        LyricsCoordinator.init(applicationContext)
        SettingsRepository.update { it.copy(enabled = !it.enabled) }
        LyricsCoordinator.requestImmediateSync(applicationContext)
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val enabled = SettingsRepository.settings.value.enabled
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        tile.subtitle = getString(if (enabled) R.string.tile_on else R.string.tile_off)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_lyrics_note)
        tile.updateTile()
    }

    companion object {
        /** Ask the system to refresh the tile after the setting changed elsewhere (app or notification). */
        fun requestRefresh(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, CapsuleToggleTileService::class.java)
                )
            }
        }
    }
}
