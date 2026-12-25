package com.ytlyricscapsule.app.model

enum class CapsuleMode(val title: String, val subtitle: String) {
    DUAL_SMART(
        title = "雙模式協同（推薦 Pixel Android 16/17）",
        subtitle = "狀態列顯示「自訂寬版歌詞小膠囊」（可自由放左側或右側），同時提供鎖屏與通知中心動態歌詞卡"
    ),
    CUSTOM_OVERLAY_ONLY(
        title = "自訂狀態列懸浮小膠囊（支援放狀態列右邊／左邊）",
        subtitle = "直接繪製於上方狀態列，無寬度字數限制，可自由選擇靠右或靠左對齊、跑馬燈與微調座標"
    ),
    NATIVE_LIVE_UPDATE_ONLY(
        title = "Android 16+ 原生即時動態膠囊",
        subtitle = "純系統原生 Status Chip（系統固定於左側且限寬 96dp，長句自動智慧斷詞輪播）"
    )
}

enum class CapsuleHorizontalAnchor(val label: String) {
    LEFT("靠左對齊（狀態列左半邊）"),
    CENTER("置中對齊（自動避開前鏡頭）"),
    RIGHT("靠右對齊（狀態列右半邊）")
}

enum class CapsulePositionPreset(
    val label: String,
    val defaultAnchor: CapsuleHorizontalAnchor,
    val defaultXDp: Int,
    val defaultYDp: Int,
    val defaultMaxWidthDp: Int
) {
    COVER_CLOCK(
        label = "左上：覆蓋時鐘",
        defaultAnchor = CapsuleHorizontalAnchor.LEFT,
        defaultXDp = 8,
        defaultYDp = 4,
        defaultMaxWidthDp = 154
    ),
    BESIDE_CLOCK(
        label = "左上：時鐘右側",
        defaultAnchor = CapsuleHorizontalAnchor.LEFT,
        defaultXDp = 54,
        defaultYDp = 4,
        defaultMaxWidthDp = 112
    ),
    RIGHT_BESIDE_ICONS(
        label = "右上：鏡頭右方（圖示左側）",
        defaultAnchor = CapsuleHorizontalAnchor.RIGHT,
        defaultXDp = 76,
        defaultYDp = 4,
        defaultMaxWidthDp = 112
    ),
    RIGHT_CORNER(
        label = "右上：最右上角（覆蓋圖示）",
        defaultAnchor = CapsuleHorizontalAnchor.RIGHT,
        defaultXDp = 8,
        defaultYDp = 4,
        defaultMaxWidthDp = 154
    ),
    CUSTOM(
        label = "自訂微調位置",
        defaultAnchor = CapsuleHorizontalAnchor.LEFT,
        defaultXDp = 10,
        defaultYDp = 4,
        defaultMaxWidthDp = 150
    )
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
    val horizontalAnchor: CapsuleHorizontalAnchor = CapsuleHorizontalAnchor.LEFT,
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
    val supportOtherMusicApps: Boolean = false,
    /** When true, only YouTube Music (official + ReVanced/RVX forks) can start the lyrics capsule. */
    val onlyYtMusic: Boolean = true,
    /** Convert Simplified Chinese lyrics to Traditional (Japanese / Traditional lyrics are left as is). */
    val convertToTraditional: Boolean = true,
    /** Keep showing the current line while paused (hidden after [PAUSED_CAPSULE_TIMEOUT_MS]). */
    val keepCapsuleWhenPaused: Boolean = true
)

const val PAUSED_CAPSULE_TIMEOUT_MS = 5 * 60_000L

data class TrackInfo(
    val packageName: String,
    val rawTitle: String,
    val rawArtist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val cleanTitle: String = rawTitle,
    val cleanArtist: String = rawArtist
) {
    /**
     * Track identity excludes duration buckets so delayed metadata duration updates
     * do not cause erratic state resets, while still re-verifying lyrics when duration arrives.
     */
    val identityKey: String
        get() = "${cleanTitle.lowercase().trim()}|${cleanArtist.lowercase().trim()}"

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
    /** Track is loaded but paused (recently): the capsule may stay on screen, frozen. */
    val isPaused: Boolean = false,
    val isDemoMode: Boolean = false,
    val track: TrackInfo? = null,
    val currentLineText: String = "",
    val nextLineText: String = "",
    val nativeChipShortText: String = "",
    val lineProgress: Float = 0f,
    /** Duration of the currently sung line (ms); 0 when unknown. Drives marquee scroll speed. */
    val currentLineDurationMs: Long = 0L,
    val songProgress: Float = 0f,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lyricsStatus: LyricsLoadStatus = LyricsLoadStatus.Idle
)
