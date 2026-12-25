package com.ytlyricscapsule.app.service

import android.content.ComponentName
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.ytlyricscapsule.app.data.SettingsRepository
import com.ytlyricscapsule.app.lyrics.TrackCleaner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Listens to active Android MediaSessions from YouTube Music, YT Music ReVanced,
 * and YouTube to extract track title, artist, duration, and authoritative millisecond playback position.
 */
class MediaNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaSessionManager: MediaSessionManager? = null
    private var boundController: MediaController? = null

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            evaluateControllers(controllers)
        }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            pushCurrentControllerState()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            pushCurrentControllerState()
        }

        override fun onSessionDestroyed() {
            rebindActiveSessions()
        }
    }

    override fun onCreate() {
        super.onCreate()
        SettingsRepository.init(applicationContext)
        LyricsCoordinator.init(applicationContext)
        mediaSessionManager = getSystemService(MediaSessionManager::class.java)

        serviceScope.launch {
            SettingsRepository.settings.collect {
                rebindActiveSessions()
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        registerSessionObserver()
        rebindActiveSessions()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        if (SettingsRepository.isPackageAllowed(pkg) && boundController == null) {
            rebindActiveSessions()
        }
    }

    override fun onListenerDisconnected() {
        unregisterSessionObserver()
        clearBoundController()
        LyricsCoordinator.onMediaSessionUpdate(
            context = applicationContext,
            track = null,
            isSessionActive = false,
            isAdvancing = false,
            reportedPositionMs = 0L,
            lastPositionUpdateElapsedMs = 0L,
            speed = 1f,
            livePositionProvider = null
        )
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        unregisterSessionObserver()
        clearBoundController()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun registerSessionObserver() {
        val msm = mediaSessionManager ?: return
        val component = ComponentName(this, MediaNotificationListenerService::class.java)
        runCatching {
            msm.removeOnActiveSessionsChangedListener(sessionsChangedListener)
            msm.addOnActiveSessionsChangedListener(sessionsChangedListener, component, mainHandler)
        }
    }

    private fun unregisterSessionObserver() {
        val msm = mediaSessionManager ?: return
        runCatching {
            msm.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        }
    }

    private fun rebindActiveSessions() {
        val msm = mediaSessionManager ?: return
        val component = ComponentName(this, MediaNotificationListenerService::class.java)
        val controllers = runCatching { msm.getActiveSessions(component) }.getOrNull()
        evaluateControllers(controllers)
    }

    private fun evaluateControllers(controllers: List<MediaController>?) {
        val allowed = controllers
            ?.filter { SettingsRepository.isPackageAllowed(it.packageName) }
            .orEmpty()

        // Prefer actively playing YouTube Music session first, then paused allowed session
        val best = allowed.firstOrNull { it.playbackState?.isSessionVisible() == true && isYtMusicPackage(it.packageName) }
            ?: allowed.firstOrNull { it.playbackState?.isSessionVisible() == true }
            ?: allowed.firstOrNull { isYtMusicPackage(it.packageName) }
            ?: allowed.firstOrNull()

        if (best?.sessionToken != boundController?.sessionToken) {
            clearBoundController()
            if (best != null) {
                boundController = best
                runCatching { best.registerCallback(controllerCallback, mainHandler) }
            }
        }

        pushCurrentControllerState()
    }

    private fun pushCurrentControllerState() {
        val controller = boundController
        if (controller == null || !SettingsRepository.isPackageAllowed(controller.packageName)) {
            LyricsCoordinator.onMediaSessionUpdate(
                context = applicationContext,
                track = null,
                isSessionActive = false,
                isAdvancing = false,
                reportedPositionMs = 0L,
                lastPositionUpdateElapsedMs = 0L,
                speed = 1f,
                livePositionProvider = null
            )
            return
        }

        val metadata = controller.metadata
        val playbackState = controller.playbackState

        val rawTitle = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: ""

        if (rawTitle.isBlank()) {
            LyricsCoordinator.onMediaSessionUpdate(
                context = applicationContext,
                track = null,
                isSessionActive = false,
                isAdvancing = false,
                reportedPositionMs = 0L,
                lastPositionUpdateElapsedMs = 0L,
                speed = 1f,
                livePositionProvider = null
            )
            return
        }

        val rawArtist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_AUTHOR)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""

        val album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty()
        val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L

        val track = TrackCleaner.buildTrackInfo(
            packageName = controller.packageName,
            rawTitle = rawTitle,
            rawArtist = rawArtist,
            album = album,
            durationMs = duration
        )

        val isSessionActive = playbackState?.isSessionVisible() == true
        val isPaused = playbackState?.state == PlaybackState.STATE_PAUSED
        val isAdvancing = playbackState?.state == PlaybackState.STATE_PLAYING
        val reportedPos = playbackState?.position?.takeIf { it >= 0L } ?: 0L
        val lastUpdateElapsed = playbackState?.lastPositionUpdateTime?.coerceAtLeast(0L) ?: 0L
        val speed = playbackState?.playbackSpeed?.takeIf { it > 0f } ?: 1f

        LyricsCoordinator.onMediaSessionUpdate(
            context = applicationContext,
            track = track,
            isSessionActive = isSessionActive,
            isPaused = isPaused,
            isAdvancing = isAdvancing,
            reportedPositionMs = reportedPos,
            lastPositionUpdateElapsedMs = lastUpdateElapsed,
            speed = speed,
            livePositionProvider = {
                computeAuthoritativePositionMs(boundController?.playbackState)
            }
        )
    }

    private fun clearBoundController() {
        boundController?.let { ctrl ->
            runCatching { ctrl.unregisterCallback(controllerCallback) }
        }
        boundController = null
    }

    private fun isYtMusicPackage(pkg: String): Boolean =
        pkg.contains("youtube.music", ignoreCase = true)

    private fun PlaybackState.isSessionVisible(): Boolean =
        state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING

    companion object {
        /**
         * Computes exact real-time playback position using Android's authoritative
         * [PlaybackState.getLastPositionUpdateTime] (`SystemClock.elapsedRealtime()` timebase).
         * Never resets or drifts when `onMetadataChanged` fires mid-song, and freezes cleanly during buffering.
         */
        fun computeAuthoritativePositionMs(ps: PlaybackState?): Long? {
            if (ps == null) return null
            val rawPos = ps.position
            if (rawPos < 0L) return null
            val lastUpdate = ps.lastPositionUpdateTime
            return if (ps.state == PlaybackState.STATE_PLAYING && lastUpdate > 0L) {
                val delta = (SystemClock.elapsedRealtime() - lastUpdate).coerceAtLeast(0L)
                val spd = ps.playbackSpeed.takeIf { it > 0f } ?: 1f
                (rawPos + (delta * spd).toLong()).coerceAtLeast(0L)
            } else {
                rawPos.coerceAtLeast(0L)
            }
        }
    }
}
