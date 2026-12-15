package com.ytlyricscapsule.app.service

import android.content.Context
import android.os.SystemClock
import com.ytlyricscapsule.app.data.SettingsRepository
import com.ytlyricscapsule.app.lyrics.LrcParser
import com.ytlyricscapsule.app.lyrics.LyricsRepository
import com.ytlyricscapsule.app.model.CapsuleUiState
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
import kotlin.math.max

/**
 * Central reactive engine coordinating media playback state, LRC timestamp matching,
 * Android 16 Native Live Updates, and the Custom Status Bar Top-Left Capsule Overlay.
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
    private var isRealPlaying: Boolean = false
    private var basePositionMs: Long = 0L
    private var baseElapsedRealtimeMs: Long = 0L
    private var playbackSpeed: Float = 1.0f

    // Built-in Demo mode state for instant Pixel status bar calibration
    private var isDemoRunning: Boolean = false
    private var demoStartElapsedMs: Long = 0L

    private val demoTrack = TrackInfo(
        packageName = "com.google.android.apps.youtube.music",
        rawTitle = "左上角歌詞小膠囊測試曲",
        rawArtist = "YT Music Capsule Demo",
        album = "Pixel Android 16/17",
        durationMs = 32_000L,
        cleanTitle = "左上角歌詞小膠囊測試曲",
        cleanArtist = "YT Music Demo"
    )

    private val demoLines = listOf(
        LyricLine(0L, "♪ 正在測試左上角狀態列歌詞小膠囊"),
        LyricLine(3600L, "當你播放 YouTube Music 音樂時"),
        LyricLine(7200L, "歌詞會即時同步跑在螢幕左上角！"),
        LyricLine(11200L, "支援長句自動平滑捲動與進度條顯示"),
        LyricLine(15500L, "Syncing live lyrics right on your Pixel status bar"),
        LyricLine(20000L, "可隨時拖曳下方滑桿微調 X / Y 位置與寬度"),
        LyricLine(24500L, "暫停音樂時，小膠囊會自動隱藏恢復時鐘 ✨"),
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
        if (isRealPlaying && activeTrack != null) {
            onMediaSessionUpdate(
                context = appContext ?: return,
                track = activeTrack,
                isPlaying = isRealPlaying,
                positionMs = currentExtrapolatedRealPosition(),
                speed = playbackSpeed,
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
        triggerLyricsFetch(track, forceClearCache = false)
    }

    fun clearLyricsCache(context: Context): Int {
        init(context)
        return lyricsRepository?.clearCache() ?: 0
    }

    fun onMediaSessionUpdate(
        context: Context,
        track: TrackInfo?,
        isPlaying: Boolean,
        positionMs: Long,
        speed: Float,
        forceRefetch: Boolean = false
    ) {
        init(context)

        // Real YT Music playback automatically takes over demo mode
        if (track != null && isPlaying && isDemoRunning) {
            isDemoRunning = false
        }
        if (isDemoRunning) {
            // Keep tracking real state in background variables while demo runs
            activeTrack = track
            isRealPlaying = isPlaying
            basePositionMs = max(0L, positionMs)
            baseElapsedRealtimeMs = SystemClock.elapsedRealtime()
            playbackSpeed = if (speed > 0f) speed else 1f
            return
        }

        val previousKey = activeTrack?.uniqueKey
        activeTrack = track
        isRealPlaying = isPlaying
        basePositionMs = max(0L, positionMs)
        baseElapsedRealtimeMs = SystemClock.elapsedRealtime()
        playbackSpeed = if (speed > 0f) speed else 1f

        if (track == null) {
            fetchJob?.cancel()
            tickerJob?.cancel()
            _uiState.value = CapsuleUiState()
            dispatchOutputs()
            return
        }

        val trackChanged = previousKey != track.uniqueKey || forceRefetch
        if (trackChanged) {
            LiveUpdateCapsuleManager.resetDismissal()
            triggerLyricsFetch(track, forceClearCache = false)
        }

        if (isPlaying) {
            ensureTickerRunning()
        } else {
            tickerJob?.cancel()
        }

        recomputeTickAndDispatch(SettingsRepository.settings.value.lyricOffsetMs)
    }

    private fun triggerLyricsFetch(track: TrackInfo, @Suppress("UNUSED_PARAMETER") forceClearCache: Boolean) {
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
            val status = repo.fetchLyrics(track)
            // Verify track hasn't changed while fetching
            if (!isDemoRunning && activeTrack?.uniqueKey == track.uniqueKey) {
                _uiState.value = _uiState.value.copy(lyricsStatus = status)
                recomputeTickAndDispatch(SettingsRepository.settings.value.lyricOffsetMs)
            }
        }
    }

    private fun ensureTickerRunning() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                val shouldRun = isDemoRunning || (isRealPlaying && activeTrack != null)
                if (!shouldRun) break
                recomputeTickAndDispatch(SettingsRepository.settings.value.lyricOffsetMs)
                delay(120L)
            }
        }
    }

    private fun currentExtrapolatedRealPosition(): Long {
        if (!isRealPlaying) return basePositionMs
        val delta = SystemClock.elapsedRealtime() - baseElapsedRealtimeMs
        return max(0L, basePositionMs + (delta * playbackSpeed).toLong())
    }

    private fun recomputeTickAndDispatch(lyricOffsetMs: Int) {
        if (isDemoRunning) {
            val rawDemoPos = (SystemClock.elapsedRealtime() - demoStartElapsedMs) % demoTrack.durationMs
            val effectivePos = max(0L, rawDemoPos + lyricOffsetMs)
            val match = LrcParser.findActiveLine(demoLines, effectivePos)
            val currentText = match?.currentText ?: demoTrack.cleanTitle
            val lineProg = match?.lineProgress ?: 0f
            val songProg = (rawDemoPos.toFloat() / demoTrack.durationMs.toFloat()).coerceIn(0f, 1f)

            _uiState.value = _uiState.value.copy(
                isPlaying = true,
                isDemoMode = true,
                track = demoTrack,
                currentLineText = currentText,
                nextLineText = match?.nextText.orEmpty(),
                nativeChipShortText = LrcParser.computeNativeStatusChipSegment(currentText, lineProg),
                lineProgress = lineProg,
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
        val (currentText, nextText, lineProg) = when (status) {
            is LyricsLoadStatus.Loaded -> {
                val match = LrcParser.findActiveLine(status.lines, effectivePos)
                if (match != null) {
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
                    "♪ ${track.cleanTitle} - ${track.cleanArtist}"
                } else {
                    "♪ ${track.cleanTitle}"
                }
                Triple(fallback, "暫無同步歌詞", songProg)
            }
            LyricsLoadStatus.Idle -> {
                Triple("♪ ${track.cleanTitle}", track.cleanArtist, 0f)
            }
        }

        val chipChunk = LrcParser.computeNativeStatusChipSegment(currentText, lineProg)

        _uiState.value = _uiState.value.copy(
            isPlaying = isRealPlaying,
            isDemoMode = false,
            track = track,
            currentLineText = currentText,
            nextLineText = nextText,
            nativeChipShortText = chipChunk,
            lineProgress = lineProg,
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
