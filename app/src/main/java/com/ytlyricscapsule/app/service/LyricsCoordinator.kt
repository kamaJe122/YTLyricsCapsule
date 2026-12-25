package com.ytlyricscapsule.app.service

import android.content.Context
import android.os.SystemClock
import com.ytlyricscapsule.app.data.SettingsRepository
import com.ytlyricscapsule.app.lyrics.LrcParser
import com.ytlyricscapsule.app.lyrics.LyricsRepository
import com.ytlyricscapsule.app.lyrics.LyricsTextCleaner
import com.ytlyricscapsule.app.model.CapsuleUiState
import com.ytlyricscapsule.app.model.PAUSED_CAPSULE_TIMEOUT_MS
import com.ytlyricscapsule.app.model.LyricLine
import com.ytlyricscapsule.app.model.LyricsLoadStatus
import com.ytlyricscapsule.app.model.TrackInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

/**
 * Central reactive engine coordinating media playback state, LRC timestamp matching,
 * Android 16 Native Live Updates, and the Custom Status Bar Capsule Overlay.
 */
object LyricsCoordinator {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var appContext: Context? = null
    private var lyricsRepository: LyricsRepository? = null

    private val _uiState = MutableStateFlow(CapsuleUiState())
    val uiState: StateFlow<CapsuleUiState> = _uiState.asStateFlow()

    private var fetchJob: Job? = null
    private var tickerJob: Job? = null
    private var settingsWatchJob: Job? = null

    // Real media session state
    private var activeTrack: TrackInfo? = null
    private var isSessionActive: Boolean = false
    private var isPaused: Boolean = false
    private var pauseTimeoutJob: Job? = null
    /** Song whose paused capsule already timed out: stays hidden until playback resumes. */
    private var pauseExpiredTrackKey: String? = null
    private var lastConvertSetting: Boolean? = null
    private var isAdvancing: Boolean = false
    private var basePositionMs: Long = 0L
    private var baseUpdateElapsedMs: Long = 0L
    private var playbackSpeed: Float = 1.0f
    private var livePositionReader: (() -> Long?)? = null

    /** Song-time (ms) until the displayed lyric changes next; used to schedule a precise tick. */
    private var nextLineChangeInMs: Long? = null
    private const val TICK_INTERVAL_MS = 100L

    // Built-in Demo mode state for instant Pixel status bar calibration
    private var isDemoRunning: Boolean = false
    private var demoStartElapsedMs: Long = 0L

    private val demoTrack = TrackInfo(
        packageName = "com.google.android.apps.youtube.music",
        rawTitle = "狀態列歌詞小膠囊測試曲",
        rawArtist = "YT Music Capsule Demo",
        album = "Pixel Android 16/17",
        durationMs = 32_000L,
        cleanTitle = "狀態列歌詞小膠囊測試曲",
        cleanArtist = "YT Music Demo"
    )

    private val demoLines = listOf(
        LyricLine(0L, "♪ 正在測試上方狀態列歌詞小膠囊"),
        LyricLine(3600L, "現在可自由放到狀態列左邊或右邊！"),
        LyricLine(7200L, "時間軸已直接對齊系統毫秒級進度"),
        LyricLine(11200L, "支援長句自動平滑捲動與進度條顯示"),
        LyricLine(15500L, "Syncing live lyrics right on your Pixel status bar"),
        LyricLine(20000L, "可點下方「右上預設」直接移到狀態列右半邊"),
        LyricLine(24500L, "暫停音樂時，小膠囊會自動隱藏 ✨"),
        LyricLine(28500L, "♪ 測試循環播放中...")
    )

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        SettingsRepository.init(ctx)
        if (lyricsRepository == null) {
            lyricsRepository = LyricsRepository(ctx)
        }
        if (settingsWatchJob == null) {
            settingsWatchJob = scope.launch {
                SettingsRepository.settings.collect { settings ->
                    // Re-apply the Simplified→Traditional choice to the current song (cache hit, fast).
                    val previous = lastConvertSetting
                    lastConvertSetting = settings.convertToTraditional
                    if (previous != null && previous != settings.convertToTraditional && !isDemoRunning) {
                        activeTrack?.let { triggerLyricsFetch(it) }
                    }
                    recomputeTickAndDispatch(settings.lyricOffsetMs)
                }
            }
        }
    }

    fun requestImmediateSync(context: Context) {
        init(context)
        val settings = SettingsRepository.settings.value
        val state = _uiState.value
        StatusBarCapsuleOverlayManager.sync(context.applicationContext, state, settings)
        LiveUpdateCapsuleManager.sync(context.applicationContext, state, settings)
    }

    fun toggleDemoMode(context: Context) {
        init(context)
        if (isDemoRunning) {
            stopDemoMode()
        } else {
            isDemoRunning = true
            demoStartElapsedMs = SystemClock.elapsedRealtime()
            LiveUpdateCapsuleManager.resetDismissal()
            _uiState.value = CapsuleUiState(
                isPlaying = true,
                isDemoMode = true,
                track = demoTrack,
                durationMs = demoTrack.durationMs,
                lyricsStatus = LyricsLoadStatus.Loaded(
                    track = demoTrack,
                    lines = demoLines,
                    isSynced = true,
                    source = "內建即時預覽測試"
                )
            )
            ensureTickerRunning()
            recomputeTickAndDispatch(SettingsRepository.settings.value.lyricOffsetMs)
        }
    }

    fun stopDemoMode() {
        if (!isDemoRunning) return
        isDemoRunning = false
        if (isSessionActive && activeTrack != null) {
            onMediaSessionUpdate(
                context = appContext ?: return,
                track = activeTrack,
                isSessionActive = isSessionActive,
                isAdvancing = isAdvancing,
                reportedPositionMs = basePositionMs,
                lastPositionUpdateElapsedMs = baseUpdateElapsedMs,
                speed = playbackSpeed,
                livePositionProvider = livePositionReader,
                forceRefetch = true
            )
        } else {
            tickerJob?.cancel()
            _uiState.value = CapsuleUiState()
            dispatchOutputs()
        }
    }

    fun retryFetchLyrics(context: Context) {
        init(context)
        val track = activeTrack ?: _uiState.value.track ?: return
        if (isDemoRunning) return
        lyricsRepository?.evictTrackCache(track)
        triggerLyricsFetch(track)
    }

    fun clearLyricsCache(context: Context): Int {
        init(context)
        val count = lyricsRepository?.clearCache() ?: 0
        val track = activeTrack
        if (!isDemoRunning && track != null) {
            triggerLyricsFetch(track)
        }
        return count
    }

    fun onMediaSessionUpdate(
        context: Context,
        track: TrackInfo?,
        isSessionActive: Boolean,
        isAdvancing: Boolean,
        reportedPositionMs: Long,
        lastPositionUpdateElapsedMs: Long,
        speed: Float,
        livePositionProvider: (() -> Long?)?,
        forceRefetch: Boolean = false,
        isPaused: Boolean = false
    ) {
        init(context)

        // Real YT Music playback automatically takes over demo mode
        if (track != null && isSessionActive && isDemoRunning) {
            isDemoRunning = false
        }

        val previousTrack = activeTrack
        val sameIdentity = previousTrack != null && track != null && previousTrack.identityKey == track.identityKey

        // Anchor position to PlaybackState.lastPositionUpdateTime whenever provided by Android MediaSession.
        // If a player omitted lastPositionUpdateTime (0L), avoid resetting elapsed anchor on metadata-only callbacks!
        val effectiveAnchorElapsed = when {
            lastPositionUpdateElapsedMs > 0L -> lastPositionUpdateElapsedMs
            !sameIdentity || reportedPositionMs != basePositionMs -> SystemClock.elapsedRealtime()
            baseUpdateElapsedMs > 0L -> baseUpdateElapsedMs
            else -> SystemClock.elapsedRealtime()
        }

        activeTrack = track
        this.isSessionActive = isSessionActive
        val wasPaused = this.isPaused
        if (isSessionActive) pauseExpiredTrackKey = null
        this.isPaused = isPaused && track != null && !isSessionActive &&
            pauseExpiredTrackKey != track.identityKey
        if (!this.isPaused) {
            pauseTimeoutJob?.cancel()
        } else if (!wasPaused) {
            // Keep the frozen capsule for a while, then hide it so it doesn't sit there all day.
            pauseTimeoutJob?.cancel()
            pauseTimeoutJob = scope.launch {
                delay(PAUSED_CAPSULE_TIMEOUT_MS)
                this@LyricsCoordinator.isPaused = false
                pauseExpiredTrackKey = activeTrack?.identityKey
                recomputeTickAndDispatch(SettingsRepository.settings.value.lyricOffsetMs)
            }
        }
        this.isAdvancing = isAdvancing
        basePositionMs = max(0L, reportedPositionMs)
        baseUpdateElapsedMs = effectiveAnchorElapsed
        playbackSpeed = if (speed > 0f) speed else 1f
        livePositionReader = livePositionProvider

        if (isDemoRunning) {
            return
        }

        if (track == null) {
            fetchJob?.cancel()
            tickerJob?.cancel()
            _uiState.value = CapsuleUiState()
            dispatchOutputs()
            return
        }

        // Refetch lyrics if song changed OR if YT Music just populated stream duration after initial 0ms metadata
        val durationJustArrived = sameIdentity &&
            previousTrack != null &&
            previousTrack.durationMs <= 0L &&
            track.durationMs > 5_000L
        val durationChangedSignificantly = sameIdentity &&
            previousTrack != null &&
            previousTrack.durationMs > 0L &&
            track.durationMs > 0L &&
            abs(previousTrack.durationMs - track.durationMs) > 4_000L

        if (!sameIdentity || durationJustArrived || durationChangedSignificantly || forceRefetch) {
            if (!sameIdentity) {
                LiveUpdateCapsuleManager.resetDismissal()
            }
            triggerLyricsFetch(track)
        } else {
            // Keep updated duration on current UI state
            _uiState.value = _uiState.value.copy(track = track, durationMs = max(track.durationMs, _uiState.value.durationMs))
        }

        if (isSessionActive) {
            ensureTickerRunning()
        } else {
            tickerJob?.cancel()
        }

        recomputeTickAndDispatch(SettingsRepository.settings.value.lyricOffsetMs)
    }

    private fun triggerLyricsFetch(track: TrackInfo) {
        fetchJob?.cancel()
        _uiState.value = _uiState.value.copy(
            track = track,
            durationMs = track.durationMs,
            currentLineText = "♪ ${track.cleanTitle}",
            nextLineText = track.cleanArtist,
            nativeChipShortText = LrcParser.computeNativeStatusChipSegment(track.cleanTitle, 0f),
            lyricsStatus = LyricsLoadStatus.Loading(track)
        )
        dispatchOutputs()

        val repo = lyricsRepository ?: return
        fetchJob = scope.launch {
            val status = repo.fetchLyrics(track).let { s ->
                if (s is LyricsLoadStatus.Loaded) {
                    s.copy(lines = LyricsTextCleaner.clean(s.lines, track, SettingsRepository.settings.value.convertToTraditional))
                } else {
                    s
                }
            }
            if (!isDemoRunning && activeTrack?.identityKey == track.identityKey) {
                _uiState.value = _uiState.value.copy(lyricsStatus = status)
                recomputeTickAndDispatch(SettingsRepository.settings.value.lyricOffsetMs)
            }
        }
    }

    private fun ensureTickerRunning() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                val shouldRun = isDemoRunning || (isSessionActive && activeTrack != null)
                if (!shouldRun) break
                recomputeTickAndDispatch(SettingsRepository.settings.value.lyricOffsetMs)
                // Wake up exactly when the next lyric line starts (instead of up to 100ms late).
                val untilNext = nextLineChangeInMs
                val wait = if (untilNext != null && untilNext in 1L until TICK_INTERVAL_MS) {
                    (untilNext / playbackSpeed.coerceAtLeast(0.25f)).toLong().coerceAtLeast(8L)
                } else {
                    TICK_INTERVAL_MS
                }
                delay(wait)
            }
        }
    }

    private fun currentExtrapolatedRealPosition(): Long {
        // 1. Prefer live direct read from MediaController.playbackState
        livePositionReader?.invoke()?.let { livePos ->
            return livePos
        }
        // 2. Fallback to last reported PlaybackState anchor
        if (!isAdvancing) return basePositionMs
        val delta = (SystemClock.elapsedRealtime() - baseUpdateElapsedMs).coerceAtLeast(0L)
        return max(0L, basePositionMs + (delta * playbackSpeed).toLong())
    }

    private fun recomputeTickAndDispatch(lyricOffsetMs: Int) {
        if (isDemoRunning) {
            val rawDemoPos = (SystemClock.elapsedRealtime() - demoStartElapsedMs) % demoTrack.durationMs
            val effectivePos = max(0L, rawDemoPos + lyricOffsetMs)
            val match = LrcParser.findActiveLine(demoLines, effectivePos, demoTrack.cleanTitle)
            val currentText = match?.currentText ?: demoTrack.cleanTitle
            val lineProg = match?.lineProgress ?: 0f
            nextLineChangeInMs = match?.nextChangeAtMs?.let { it - effectivePos }
            val songProg = (rawDemoPos.toFloat() / demoTrack.durationMs.toFloat()).coerceIn(0f, 1f)

            _uiState.value = _uiState.value.copy(
                isPlaying = true,
                isDemoMode = true,
                track = demoTrack,
                currentLineText = currentText,
                nextLineText = match?.nextText.orEmpty(),
                nativeChipShortText = LrcParser.computeNativeStatusChipSegment(currentText, lineProg),
                lineProgress = lineProg,
                currentLineDurationMs = match?.lineDurationMs ?: 0L,
                songProgress = songProg,
                positionMs = rawDemoPos,
                durationMs = demoTrack.durationMs
            )
            dispatchOutputs()
            return
        }

        val track = activeTrack
        if (track == null) {
            if (_uiState.value.track != null || _uiState.value.isPlaying) {
                _uiState.value = CapsuleUiState()
            }
            dispatchOutputs()
            return
        }

        val rawPos = currentExtrapolatedRealPosition()
        val effectivePos = max(0L, rawPos + lyricOffsetMs)
        val duration = max(track.durationMs, rawPos)
        val songProg = if (duration > 0L) (rawPos.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f

        val status = _uiState.value.lyricsStatus
        var lineDurationMs = 0L
        nextLineChangeInMs = null
        val (currentText, nextText, lineProg) = when (status) {
            is LyricsLoadStatus.Loaded -> {
                val match = LrcParser.findActiveLine(status.lines, effectivePos, track.cleanTitle)
                if (match != null) {
                    lineDurationMs = match.lineDurationMs
                    nextLineChangeInMs = match.nextChangeAtMs?.let { it - effectivePos }
                    Triple(match.currentText, match.nextText, match.lineProgress)
                } else {
                    Triple("♪ ${track.cleanTitle}", track.cleanArtist, 0f)
                }
            }
            is LyricsLoadStatus.Loading -> {
                Triple("♪ 歌詞搜尋中：${track.cleanTitle}", track.cleanArtist, 0.25f)
            }
            is LyricsLoadStatus.NotFound -> {
                val fallback = if (track.cleanArtist.isNotBlank()) {
                    "♪ ${track.cleanTitle} • ${track.cleanArtist}"
                } else {
                    "♪ ${track.cleanTitle}"
                }
                Triple(fallback, "未找到時間軸同步歌詞", songProg)
            }
            LyricsLoadStatus.Idle -> {
                Triple("♪ ${track.cleanTitle}", track.cleanArtist, 0f)
            }
        }

        val chipChunk = LrcParser.computeNativeStatusChipSegment(currentText, lineProg)

        _uiState.value = _uiState.value.copy(
            isPlaying = isSessionActive,
            isPaused = isPaused,
            isDemoMode = false,
            track = track,
            currentLineText = currentText,
            nextLineText = nextText,
            nativeChipShortText = chipChunk,
            lineProgress = lineProg,
            currentLineDurationMs = lineDurationMs,
            songProgress = songProg,
            positionMs = rawPos,
            durationMs = duration
        )
        dispatchOutputs()
    }

    private fun dispatchOutputs() {
        val ctx = appContext ?: return
        val settings = SettingsRepository.settings.value
        val state = _uiState.value
        StatusBarCapsuleOverlayManager.sync(ctx, state, settings)
        LiveUpdateCapsuleManager.sync(ctx, state, settings)
    }
}
