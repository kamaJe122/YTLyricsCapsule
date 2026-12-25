package com.ytlyricscapsule.app.data

import android.content.Context
import android.content.SharedPreferences
import com.ytlyricscapsule.app.model.CapsuleHorizontalAnchor
import com.ytlyricscapsule.app.model.CapsuleMode
import com.ytlyricscapsule.app.model.CapsulePositionPreset
import com.ytlyricscapsule.app.model.CapsuleSettings
import com.ytlyricscapsule.app.model.CapsuleThemeStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object SettingsRepository {
    private val YT_MUSIC_OFFICIAL = setOf("com.google.android.apps.youtube.music")
    private val YT_MUSIC_FORKS = setOf(
        "app.revanced.android.apps.youtube.music",
        "app.rvx.android.apps.youtube.music",
        "com.vanced.android.apps.youtube.music"
    )

    private const val PREFS_NAME = "yt_lyrics_capsule_prefs"
    private lateinit var prefs: SharedPreferences

    private val _settings = MutableStateFlow(CapsuleSettings())
    val settings: StateFlow<CapsuleSettings> = _settings.asStateFlow()

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _settings.value = loadFromPrefs()
    }

    fun update(transform: (CapsuleSettings) -> CapsuleSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        saveToPrefs(next)
    }

    fun isPackageAllowed(packageName: String): Boolean {
        val s = _settings.value
        if (s.onlyYtMusic) {
            return when (packageName) {
                in YT_MUSIC_OFFICIAL -> s.supportYtMusicOfficial
                in YT_MUSIC_FORKS -> s.supportYtMusicRevanced
                else -> false
            }
        }
        return when (packageName) {
            "com.google.android.apps.youtube.music" -> s.supportYtMusicOfficial
            "app.revanced.android.apps.youtube.music",
            "app.rvx.android.apps.youtube.music",
            "com.vanced.android.apps.youtube.music" -> s.supportYtMusicRevanced
            "com.google.android.youtube",
            "app.revanced.android.youtube",
            "app.rvx.android.youtube" -> s.supportYoutubeVideo
            else -> s.supportOtherMusicApps
        }
    }

    private fun loadFromPrefs(): CapsuleSettings {
        if (!::prefs.isInitialized) return CapsuleSettings()
        val modeName = prefs.getString("capsule_mode", CapsuleMode.DUAL_SMART.name)
        val presetName = prefs.getString("position_preset", CapsulePositionPreset.COVER_CLOCK.name)
        val themeName = prefs.getString("theme_style", CapsuleThemeStyle.PIXEL_AMOLED_BLACK.name)

        val mode = runCatching { CapsuleMode.valueOf(modeName!!) }.getOrDefault(CapsuleMode.DUAL_SMART)
        val preset = runCatching { CapsulePositionPreset.valueOf(presetName!!) }.getOrDefault(CapsulePositionPreset.COVER_CLOCK)
        val anchorName = prefs.getString("horizontal_anchor", preset.defaultAnchor.name)
        val anchor = runCatching { CapsuleHorizontalAnchor.valueOf(anchorName!!) }.getOrDefault(preset.defaultAnchor)
        val theme = runCatching { CapsuleThemeStyle.valueOf(themeName!!) }.getOrDefault(CapsuleThemeStyle.PIXEL_AMOLED_BLACK)

        return CapsuleSettings(
            enabled = prefs.getBoolean("enabled", true),
            capsuleMode = mode,
            positionPreset = preset,
            horizontalAnchor = anchor,
            themeStyle = theme,
            xOffsetDp = prefs.getInt("x_offset_dp", preset.defaultXDp),
            yOffsetDp = prefs.getInt("y_offset_dp", preset.defaultYDp),
            maxWidthDp = prefs.getInt("max_width_dp", preset.defaultMaxWidthDp),
            heightDp = prefs.getInt("height_dp", 24),
            fontSizeSp = prefs.getInt("font_size_sp", 12),
            lyricOffsetMs = prefs.getInt("lyric_offset_ms", 0),
            touchPassThrough = prefs.getBoolean("touch_pass_through", true),
            showProgressBarInCapsule = prefs.getBoolean("show_progress_bar", true),
            supportYtMusicOfficial = prefs.getBoolean("support_ytm_official", true),
            supportYtMusicRevanced = prefs.getBoolean("support_ytm_revanced", true),
            supportYoutubeVideo = prefs.getBoolean("support_yt_video", true),
            supportOtherMusicApps = prefs.getBoolean("support_other_apps", false),
            onlyYtMusic = prefs.getBoolean("only_yt_music", true),
            convertToTraditional = prefs.getBoolean("convert_to_traditional", true),
            keepCapsuleWhenPaused = prefs.getBoolean("keep_capsule_when_paused", true)
        )
    }

    private fun saveToPrefs(s: CapsuleSettings) {
        if (!::prefs.isInitialized) return
        prefs.edit()
            .putBoolean("enabled", s.enabled)
            .putString("capsule_mode", s.capsuleMode.name)
            .putString("position_preset", s.positionPreset.name)
            .putString("horizontal_anchor", s.horizontalAnchor.name)
            .putString("theme_style", s.themeStyle.name)
            .putInt("x_offset_dp", s.xOffsetDp)
            .putInt("y_offset_dp", s.yOffsetDp)
            .putInt("max_width_dp", s.maxWidthDp)
            .putInt("height_dp", s.heightDp)
            .putInt("font_size_sp", s.fontSizeSp)
            .putInt("lyric_offset_ms", s.lyricOffsetMs)
            .putBoolean("touch_pass_through", s.touchPassThrough)
            .putBoolean("show_progress_bar", s.showProgressBarInCapsule)
            .putBoolean("support_ytm_official", s.supportYtMusicOfficial)
            .putBoolean("support_ytm_revanced", s.supportYtMusicRevanced)
            .putBoolean("support_yt_video", s.supportYoutubeVideo)
            .putBoolean("support_other_apps", s.supportOtherMusicApps)
            .putBoolean("only_yt_music", s.onlyYtMusic)
            .putBoolean("convert_to_traditional", s.convertToTraditional)
            .putBoolean("keep_capsule_when_paused", s.keepCapsuleWhenPaused)
            .apply()
    }
}
