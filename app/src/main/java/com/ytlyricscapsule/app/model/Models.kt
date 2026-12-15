package com.ytlyricscapsule.app.model

enum class CapsuleMode(val title: String, val subtitle: String) {
    DUAL_SMART(
        title = "雙模式協同（推薦 Pixel Android 16/17）",
        subtitle = "左上角狀態列顯示「自訂寬版歌詞小膠囊」突破字數限制，同時啟用原生 Live Update 鎖屏與通知動態卡"
    ),
    CUSTOM_OVERLAY_ONLY(
        title = "自訂狀態列懸浮小膠囊",
        subtitle = "直接繪製於左上角狀態列，可自由調整寬度、跑馬燈與位置（可選擇覆蓋時鐘或並排）"
    ),
    NATIVE_LIVE_UPDATE_ONLY(
        title = "Android 16+ 原生即時動態膠囊",
        subtitle = "純系統原生 Status Chip（受系統 96dp 限制，長句將依時間軸自動智慧斷詞輪播）"
    )
}

enum class CapsulePositionPreset(
    val label: String,
    val defaultXDp: Int,
    val defaultYDp: Int,
    val defaultMaxWidthDp: Int
) {
    COVER_CLOCK("覆蓋左上時鐘（播放時取代時鐘）", defaultXDp = 8, defaultYDp = 4, defaultMaxWidthDp = 154),
    BESIDE_CLOCK("時鐘右側並排（避開中間挖孔鏡頭）", defaultXDp = 54, defaultYDp = 4, defaultMaxWidthDp = 112),
    CUSTOM("自訂微調座標與寬度", defaultXDp = 10, defaultYDp = 4, defaultMaxWidthDp = 150)
}

enum class CapsuleThemeStyle(
    val label: String,
    val bgColorArgb: Int,
    val borderColorArgb: Int,
    val accentColorArgb: Int,
    val textColorArgb: Int
) {
    PIXEL_AMOLED_BLACK(
        label = "Pixel 純黑膠囊（完美融入狀態列）",
        bgColorArgb = 0xFA0B0B0E.toInt(),
        borderColorArgb = 0x40FFFFFF,
        accentColorArgb = 0xFFFF0033.toInt(),
        textColorArgb = 0xFFFFFFFF.toInt()
    ),
    YT_MUSIC_CRIMSON(
        label = "YT Music 緋紅膠囊",
        bgColorArgb = 0xF2260810.toInt(),
        borderColorArgb = 0x66FF3355,
        accentColorArgb = 0xFFFF1744.toInt(),
        textColorArgb = 0xFFFFF5F7.toInt()
    ),
    TRANSLUCENT_DARK(
        label = "霧面深灰半透明",
        bgColorArgb = 0xD91A1B20.toInt(),
        borderColorArgb = 0x38FFFFFF,
        accentColorArgb = 0xFF44D7B6.toInt(),
        textColorArgb = 0xFFFFFFFF.toInt()
    )
}

data class CapsuleSettings(
    val enabled: Boolean = true,
    val capsuleMode: CapsuleMode = CapsuleMode.DUAL_SMART,
    val positionPreset: CapsulePositionPreset = CapsulePositionPreset.COVER_CLOCK,
    val themeStyle: CapsuleThemeStyle = CapsuleThemeStyle.PIXEL_AMOLED_BLACK,
    val xOffsetDp: Int = 8,
    val yOffsetDp: Int = 4,
    val maxWidthDp: Int = 154,
    val heightDp: Int = 24,
    val fontSizeSp: Int = 12,
    val lyricOffsetMs: Int = 0,
    val touchPassThrough: Boolean = true,
    val showProgressBarInCapsule: Boolean = true,
    val supportYtMusicOfficial: Boolean = true,
    val supportYtMusicRevanced: Boolean = true,
    val supportYoutubeVideo: Boolean = true,
    val supportOtherMusicApps: Boolean = false
)

data class TrackInfo(
    val packageName: String,
    val rawTitle: String,
    val rawArtist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val cleanTitle: String = rawTitle,
    val cleanArtist: String = rawArtist
) {
    val uniqueKey: String
        get() = "${cleanTitle.lowercase().trim()}|${cleanArtist.lowercase().trim()}|${durationMs / 1000}"
}

data class LyricLine(
    val startTimeMs: Long,
    val text: String
)

sealed class LyricsLoadStatus {
    data object Idle : LyricsLoadStatus()
    data class Loading(val track: TrackInfo) : LyricsLoadStatus()
    data class Loaded(
        val track: TrackInfo,
        val lines: List<LyricLine>,
        val isSynced: Boolean,
        val source: String
    ) : LyricsLoadStatus()
    data class NotFound(val track: TrackInfo) : LyricsLoadStatus()
}

data class CapsuleUiState(
    val isPlaying: Boolean = false,
    val isDemoMode: Boolean = false,
    val track: TrackInfo? = null,
    val currentLineText: String = "",
    val nextLineText: String = "",
    val nativeChipShortText: String = "",
    val lineProgress: Float = 0f,
    val songProgress: Float = 0f,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lyricsStatus: LyricsLoadStatus = LyricsLoadStatus.Idle
)
