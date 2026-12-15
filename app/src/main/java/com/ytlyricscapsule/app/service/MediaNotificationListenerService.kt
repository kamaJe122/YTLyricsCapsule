package com.ytlyricscapsule.app.service

import android.content.ComponentName
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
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
 * and YouTube to extract track title, artist, duration, and millisecond playback position.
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
            isPlaying = false,
            positionMs = 0L,
            speed = 1f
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
        val best = allowed.firstOrNull { it.playbackState?.isActivelyPlaying() == true && isYtMusicPackage(it.packageName) }
            ?: allowed.firstOrNull { it.playbackState?.isActivelyPlaying() == true }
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
                isPlaying = false,
                positionMs = 0L,
                speed = 1f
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
                isPlaying = false,
                positionMs = 0L,
                speed = 1f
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

        val isPlaying = playbackState?.isActivelyPlaying() == true
        val pos = playbackState?.position?.coerceAtLeast(0L) ?: 0L
        val speed = playbackState?.playbackSpeed?.takeIf { it > 0f } ?: 1f

        LyricsCoordinator.onMediaSessionUpdate(
            context = applicationContext,
            track = track,
            isPlaying = isPlaying,
            positionMs = pos,
            speed = speed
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

    private fun PlaybackState.isActivelyPlaying(): Boolean =
        state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
}
