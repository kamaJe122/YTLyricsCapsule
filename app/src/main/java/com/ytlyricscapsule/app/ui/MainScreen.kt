package com.ytlyricscapsule.app.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ytlyricscapsule.app.data.SettingsRepository
import com.ytlyricscapsule.app.model.CapsuleHorizontalAnchor
import com.ytlyricscapsule.app.model.CapsuleMode
import com.ytlyricscapsule.app.model.CapsulePositionPreset
import com.ytlyricscapsule.app.model.CapsuleSettings
import com.ytlyricscapsule.app.model.CapsuleThemeStyle
import com.ytlyricscapsule.app.model.CapsuleUiState
import com.ytlyricscapsule.app.model.LyricsLoadStatus
import com.ytlyricscapsule.app.permission.AppPermissions
import com.ytlyricscapsule.app.service.LyricsCoordinator
import com.ytlyricscapsule.app.util.PermissionHelper
import com.ytlyricscapsule.app.util.PermissionSnapshot

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainScreen(
    settings: CapsuleSettings,
    uiState: CapsuleUiState,
    permissions: PermissionSnapshot,
    onRequestPostNotificationPermission: () -> Unit
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF0033)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "YT 歌詞小膠囊",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Pixel 狀態列左右自由定位即時同步歌詞",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Switch(
                    checked = settings.enabled,
                    onCheckedChange = { checked ->
                        SettingsRepository.update { it.copy(enabled = checked) }
                        com.ytlyricscapsule.app.service.CapsuleToggleTileService.requestRefresh(context)
                    }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Simulated Pixel Status Bar Preview & 1-Tap Live Test Card
            PixelStatusBarPreviewCard(
                settings = settings,
                uiState = uiState,
                onToggleDemo = { LyricsCoordinator.toggleDemoMode(context) }
            )

            // 2. Required Permissions & Sideload Restricted Settings Helper
            PermissionsSetupCard(
                permissions = permissions,
                settings = settings,
                onRequestPostNotifications = onRequestPostNotificationPermission
            )

            // 3. Now Playing & Lyrics Sync Status Card (with live mm:ss clock & quick ±0.5s sync buttons)
            NowPlayingStatusCard(
                settings = settings,
                uiState = uiState,
                onRetryLyrics = {
                    LyricsCoordinator.retryFetchLyrics(context)
                    Toast.makeText(context, "已清除該曲快取並重新搜尋時間軸歌詞...", Toast.LENGTH_SHORT).show()
                },
                onClearCache = {
                    val count = LyricsCoordinator.clearLyricsCache(context)
                    Toast.makeText(context, "已清除 $count 首快取歌詞並重新抓取", Toast.LENGTH_SHORT).show()
                }
            )

            // 4. Status Bar Position (Left / Center / Right), Size, Theme & Lyric Offset Calibration
            CapsuleCalibrationCard(settings = settings)

            // 5. Dual Capsule Mode Selector
            CapsuleModeCard(settings = settings)

            // 6. Supported Music Apps Filter (YT Music / ReVanced / YouTube)
            SupportedPlayersCard(settings = settings)

            // 7. Built-in GitHub Releases In-App Updater (1-Tap Check, Download & Install)
            InAppUpdateCard()

            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun PixelStatusBarPreviewCard(
    settings: CapsuleSettings,
    uiState: CapsuleUiState,
    onToggleDemo: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pixel 上方狀態列即時模擬預覽",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (uiState.isPlaying) "● 顯示中" else "待機中",
                    color = if (uiState.isPlaying) Color(0xFF44D7B6) else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium
                )
            }

            // Mock Pixel Top Status Bar with center punch-hole camera
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF070709))
                    .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(14.dp))
            ) {
                // Underlying Pixel Clock on Top-Left
                Text(
                    text = "09:41",
                    color = Color(0xCCFFFFFF),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 14.dp)
                )

                // Center Front Camera Punch-Hole
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .align(Alignment.Center)
                        .clip(CircleShape)
                        .background(Color.Black)
                        .border(1.dp, Color(0x33FFFFFF), CircleShape)
                )

                // Right Status Icons
                Text(
                    text = "5G  ◢  98%",
                    color = Color(0xCCFFFFFF),
                    fontSize = 11.sp,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 14.dp)
                )

                val isNativeOnly = settings.capsuleMode == CapsuleMode.NATIVE_LIVE_UPDATE_ONLY
                val previewText = when {
                    isNativeOnly -> uiState.nativeChipShortText.ifBlank { "♪ 歌詞預覽" }
                    uiState.currentLineText.isNotBlank() -> uiState.currentLineText
                    else -> "♪ 播放 YT Music 即時跑歌詞"
                }

                val previewMaxW = if (isNativeOnly) {
                    96.dp
                } else {
                    settings.maxWidthDp.coerceIn(72, 220).dp
                }

                val effectiveAnchor = if (isNativeOnly) {
                    CapsuleHorizontalAnchor.LEFT
                } else {
                    settings.horizontalAnchor
                }

                val boxAlignment = when (effectiveAnchor) {
                    CapsuleHorizontalAnchor.LEFT -> Alignment.CenterStart
                    CapsuleHorizontalAnchor.CENTER -> Alignment.Center
                    CapsuleHorizontalAnchor.RIGHT -> Alignment.CenterEnd
                }

                val signedOffsetX = when {
                    isNativeOnly -> 52.dp
                    effectiveAnchor == CapsuleHorizontalAnchor.LEFT -> settings.xOffsetDp.coerceIn(0, 260).dp
                    effectiveAnchor == CapsuleHorizontalAnchor.RIGHT -> (-settings.xOffsetDp.coerceIn(0, 260)).dp
                    else -> settings.xOffsetDp.coerceIn(-160, 160).dp
                }

                Box(
                    modifier = Modifier
                        .align(boxAlignment)
                        .offset(x = signedOffsetX)
                        .widthIn(min = 64.dp, max = previewMaxW)
                        .height(settings.heightDp.coerceIn(18, 32).dp)
                        .clip(CircleShape)
                        .background(Color(settings.themeStyle.bgColorArgb))
                        .border(1.dp, Color(settings.themeStyle.borderColorArgb), CircleShape)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color(settings.themeStyle.accentColorArgb))
                        )
                        Text(
                            text = previewText,
                            color = Color(settings.themeStyle.textColorArgb),
                            fontSize = settings.fontSizeSp.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Button(
                onClick = onToggleDemo,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (uiState.isDemoMode) Color(0xFF3A2028) else Color(0xFFFF0033),
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(
                    imageVector = if (uiState.isDemoMode) Icons.Default.Stop else Icons.Default.PlayArrow,
                    contentDescription = null
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (uiState.isDemoMode) {
                        "停止測試（關閉模擬歌詞小膠囊）"
                    } else {
                        "立即在真實狀態列測試歌詞小膠囊"
                    },
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun PermissionsSetupCard(
    permissions: PermissionSnapshot,
    settings: CapsuleSettings,
    onRequestPostNotifications: () -> Unit
) {
    val context = LocalContext.current
    val needsCustomOverlay = settings.capsuleMode != CapsuleMode.NATIVE_LIVE_UPDATE_ONLY
    val needsNativeLiveUpdate = settings.capsuleMode != CapsuleMode.CUSTOM_OVERLAY_ONLY

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "權限與系統設定檢查",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            PermissionRow(
                title = "1. 通知存取權（偵測 YT Music 歌曲與毫秒進度）",
                subtitle = if (permissions.notificationListenerGranted) {
                    "已啟用 — 直接同步系統 MediaSession 精準毫秒進度"
                } else {
                    "必開：用於偵測當前播放曲目與精準時間軸"
                },
                granted = permissions.notificationListenerGranted,
                actionLabel = "前往開啟",
                onClick = { PermissionHelper.openNotificationListenerSettings(context) }
            )

            if (needsCustomOverlay) {
                PermissionRow(
                    title = "2. 無障礙狀態列圖層（讓小膠囊直接放在狀態列左邊或右邊）",
                    subtitle = when {
                        permissions.accessibilityOverlayGranted ->
                            "已啟用 — 小膠囊可自由放狀態列左側或右側"
                        permissions.systemOverlayGranted ->
                            "目前使用一般懸浮窗備援（若要蓋在狀態列最頂層請開啟無障礙）"
                        else ->
                            "推薦開啟：僅用於在狀態列繪製膠囊，絕不讀取螢幕內容"
                    },
                    granted = permissions.accessibilityOverlayGranted,
                    actionLabel = "無障礙設定",
                    onClick = { PermissionHelper.openAccessibilitySettings(context) }
                )

                if (!permissions.accessibilityOverlayGranted) {
                    PermissionRow(
                        title = "（備用）顯示在其他應用程式上層",
                        subtitle = if (permissions.systemOverlayGranted) {
                            "已授權備用懸浮窗（會顯示於狀態列正下方）"
                        } else {
                            "若暫不想開無障礙，可改開此權限在狀態列下方顯示膠囊"
                        },
                        granted = permissions.systemOverlayGranted,
                        actionLabel = "授權懸浮窗",
                        onClick = { PermissionHelper.openSystemOverlaySettings(context) }
                    )
                }
            }

            if (needsNativeLiveUpdate) {
                PermissionRow(
                    title = "3. 通知權限（發送即時動態歌詞卡）",
                    subtitle = if (permissions.postNotificationsGranted) "已允許發送通知" else "點擊允許發送即時歌詞通知",
                    granted = permissions.postNotificationsGranted,
                    actionLabel = "允許通知",
                    onClick = onRequestPostNotifications
                )

                if (permissions.isAndroid16OrAbove) {
                    PermissionRow(
                        title = "4. Android 16+ 即時動態膠囊權限 (Live Updates)",
                        subtitle = if (permissions.promotedLiveUpdatesAllowed) {
                            "已啟用 Pixel 原生狀態列即時動態膠囊 (Promoted Ongoing)"
                        } else {
                            "請確認系統已允許本 App 顯示「即時動態 / 置頂進行中通知」"
                        },
                        granted = permissions.promotedLiveUpdatesAllowed,
                        actionLabel = "檢查設定",
                        onClick = { PermissionHelper.openPromotedNotificationsSettings(context) }
                    )
                }
            }

            OutlinedButton(
                onClick = { AppPermissions.open(context) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("查看全部權限")
            }

            if (!permissions.notificationListenerGranted || (needsCustomOverlay && !permissions.accessibilityOverlayGranted)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = Color(0xFFFFB74D),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Pixel 安裝 APK 出現「受限制的設定」無法勾選？",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color(0xFFFFE0B2),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = "點下方按鈕進入本 App 資訊頁 → 點右上角「⋮」→ 選擇「允許受限制的設定」（驗證指紋/PIN 碼後），即可正常開啟通知存取與無障礙膠囊！",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = { PermissionHelper.openAppDetailsSettings(context) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("開啟本 App 資訊頁（解除受限制的設定）")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    actionLabel: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = if (granted) Color(0xFF44D7B6) else Color(0xFFFFB74D),
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (!granted) {
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onClick,
                shape = RoundedCornerShape(10.dp),
                contentPadding = ButtonDefaults.TextButtonContentPadding
            ) {
                Text(actionLabel, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun NowPlayingStatusCard(
    settings: CapsuleSettings,
    uiState: CapsuleUiState,
    onRetryLyrics: () -> Unit,
    onClearCache: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "目前播放與歌詞時間軸狀態",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                IconButton(onClick = onRetryLyrics, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "重新抓取歌詞",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            val track = uiState.track
            if (track == null) {
                Text(
                    text = "尚未偵測到播放中的 YouTube Music 音樂。打開 YT Music 播一首歌，或點擊上方「立即測試」預覽效果！",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "${track.cleanTitle} — ${track.cleanArtist.ifBlank { "未知演出者" }}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold
                )

                val statusBadge = when (val st = uiState.lyricsStatus) {
                    is LyricsLoadStatus.Loaded -> "已對齊時間軸歌詞（${st.lines.size} 行 • ${st.source}）"
                    is LyricsLoadStatus.Loading -> "正在從 LRCLIB 搜尋精準時間軸歌詞..."
                    is LyricsLoadStatus.NotFound -> "此曲暫無對應的同步 LRC 歌詞（僅顯示曲名）"
                    LyricsLoadStatus.Idle -> "準備中"
                }
                Text(
                    text = statusBadge,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF44D7B6)
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = uiState.currentLineText.ifBlank { "♪ ..." },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        if (uiState.nextLineText.isNotBlank()) {
                            Text(
                                text = "下一句：${uiState.nextLineText}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Live mm:ss timer so user can verify exact sync with YT Music player
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${formatTimeMs(uiState.positionMs)} / ${formatTimeMs(uiState.durationMs)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val sign = if (settings.lyricOffsetMs > 0) "+" else ""
                    Text(
                        text = "時間微調：$sign${settings.lyricOffsetMs} ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                LinearProgressIndicator(
                    progress = { uiState.songProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape),
                    color = Color(0xFFFF0033),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )

                // Quick 1-tap sync offset controls right on the Now Playing card
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            SettingsRepository.update {
                                it.copy(lyricOffsetMs = (it.lyricOffsetMs - 500).coerceIn(-10_000, 10_000))
                            }
                        }
                    ) {
                        Text("歌詞慢 0.5 秒 (-500ms)", fontSize = 12.sp)
                    }
                    if (settings.lyricOffsetMs != 0) {
                        TextButton(
                            onClick = { SettingsRepository.update { it.copy(lyricOffsetMs = 0) } }
                        ) {
                            Text("歸零", fontSize = 12.sp)
                        }
                    }
                    TextButton(
                        onClick = {
                            SettingsRepository.update {
                                it.copy(lyricOffsetMs = (it.lyricOffsetMs + 500).coerceIn(-10_000, 10_000))
                            }
                        }
                    ) {
                        Text("歌詞快 0.5 秒 (+500ms)", fontSize = 12.sp)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = "清除全部歌詞快取並重抓",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onClearCache() }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
    }
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val min = totalSec / 60
    val sec = totalSec % 60
    return "%02d:%02d".format(min, sec)
}

@Composable
private fun CapsuleModeCard(settings: CapsuleSettings) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "狀態列小膠囊顯示模式",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            CapsuleMode.entries.forEach { mode ->
                val selected = settings.capsuleMode == mode
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else Color.Transparent
                        )
                        .clickable {
                            SettingsRepository.update { it.copy(capsuleMode = mode) }
                        }
                        .padding(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = { SettingsRepository.update { it.copy(capsuleMode = mode) } }
                    )
                    Spacer(Modifier.width(6.dp))
                    Column {
                        Text(
                            text = mode.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = mode.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CapsuleCalibrationCard(settings: CapsuleSettings) {
    val context = LocalContext.current

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "狀態列左右位置、外觀與歌詞微調",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Quick Position Presets (Both Left & Right sides of Status Bar!)
            Text(
                text = "狀態列快速定位（左邊／右邊一鍵切換）",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    CapsulePositionPreset.COVER_CLOCK,
                    CapsulePositionPreset.BESIDE_CLOCK,
                    CapsulePositionPreset.RIGHT_BESIDE_ICONS,
                    CapsulePositionPreset.RIGHT_CORNER
                ).forEach { preset ->
                    FilterChip(
                        selected = settings.positionPreset == preset,
                        onClick = {
                            val switchedFromNativeOnly =
                                settings.capsuleMode == CapsuleMode.NATIVE_LIVE_UPDATE_ONLY &&
                                    preset.defaultAnchor != CapsuleHorizontalAnchor.LEFT
                            SettingsRepository.update {
                                it.copy(
                                    capsuleMode = if (switchedFromNativeOnly) CapsuleMode.DUAL_SMART else it.capsuleMode,
                                    positionPreset = preset,
                                    horizontalAnchor = preset.defaultAnchor,
                                    xOffsetDp = preset.defaultXDp,
                                    yOffsetDp = preset.defaultYDp,
                                    maxWidthDp = preset.defaultMaxWidthDp
                                )
                            }
                            if (switchedFromNativeOnly) {
                                Toast.makeText(
                                    context,
                                    "已自動切換為「雙模式協同」以支援放置於狀態列右側（請確認已開啟無障礙狀態列圖層）",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        label = { Text(preset.label, fontSize = 12.sp) }
                    )
                }
            }

            // Horizontal Anchor Selector (LEFT / CENTER / RIGHT)
            Text(
                text = "水平對齊基準",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CapsuleHorizontalAnchor.entries.forEach { anchor ->
                    FilterChip(
                        selected = settings.horizontalAnchor == anchor,
                        onClick = {
                            val switchedFromNativeOnly =
                                settings.capsuleMode == CapsuleMode.NATIVE_LIVE_UPDATE_ONLY &&
                                    anchor != CapsuleHorizontalAnchor.LEFT
                            SettingsRepository.update {
                                it.copy(
                                    capsuleMode = if (switchedFromNativeOnly) CapsuleMode.DUAL_SMART else it.capsuleMode,
                                    positionPreset = CapsulePositionPreset.CUSTOM,
                                    horizontalAnchor = anchor,
                                    xOffsetDp = if (anchor == CapsuleHorizontalAnchor.CENTER) 0 else it.xOffsetDp.coerceIn(0, 360)
                                )
                            }
                        },
                        label = { Text(anchor.label, fontSize = 12.sp) }
                    )
                }
            }

            // Theme Style Chips
            Text(
                text = "膠囊配色風格",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CapsuleThemeStyle.entries.forEach { theme ->
                    FilterChip(
                        selected = settings.themeStyle == theme,
                        onClick = {
                            SettingsRepository.update { it.copy(themeStyle = theme) }
                        },
                        label = { Text(theme.label, fontSize = 12.sp) }
                    )
                }
            }

            HorizontalDivider(color = Color(0x1FFFFFFF))

            val xLabel = when (settings.horizontalAnchor) {
                CapsuleHorizontalAnchor.LEFT -> "距離螢幕左邊緣 X"
                CapsuleHorizontalAnchor.RIGHT -> "距離螢幕右邊緣 X"
                CapsuleHorizontalAnchor.CENTER -> "中心水平偏移 X"
            }
            val xRange = if (settings.horizontalAnchor == CapsuleHorizontalAnchor.CENTER) {
                -180f..180f
            } else {
                0f..360f
            }
            val xMin = xRange.start.toInt()
            val xMax = xRange.endInclusive.toInt()

            CalibratedSliderRow(
                label = xLabel,
                valueText = "${settings.xOffsetDp} dp",
                value = settings.xOffsetDp.coerceIn(xMin, xMax).toFloat(),
                range = xRange,
                onStep = { delta ->
                    SettingsRepository.update {
                        it.copy(
                            positionPreset = CapsulePositionPreset.CUSTOM,
                            xOffsetDp = (it.xOffsetDp + delta * 2).coerceIn(xMin, xMax)
                        )
                    }
                },
                onValueChange = { v ->
                    SettingsRepository.update {
                        it.copy(
                            positionPreset = CapsulePositionPreset.CUSTOM,
                            xOffsetDp = v.toInt().coerceIn(xMin, xMax)
                        )
                    }
                }
            )

            CalibratedSliderRow(
                label = "垂直位置 Y",
                valueText = "${settings.yOffsetDp} dp",
                value = settings.yOffsetDp.toFloat(),
                range = 0f..48f,
                onStep = { delta ->
                    SettingsRepository.update {
                        it.copy(
                            positionPreset = CapsulePositionPreset.CUSTOM,
                            yOffsetDp = (it.yOffsetDp + delta).coerceIn(0, 48)
                        )
                    }
                },
                onValueChange = { v ->
                    SettingsRepository.update {
                        it.copy(
                            positionPreset = CapsulePositionPreset.CUSTOM,
                            yOffsetDp = v.toInt()
                        )
                    }
                }
            )

            CalibratedSliderRow(
                label = "膠囊最大寬度",
                valueText = "${settings.maxWidthDp} dp",
                value = settings.maxWidthDp.toFloat(),
                range = 72f..260f,
                onStep = { delta ->
                    SettingsRepository.update {
                        it.copy(maxWidthDp = (it.maxWidthDp + delta * 2).coerceIn(72, 260))
                    }
                },
                onValueChange = { v ->
                    SettingsRepository.update { it.copy(maxWidthDp = v.toInt()) }
                }
            )

            CalibratedSliderRow(
                label = "膠囊高度",
                valueText = "${settings.heightDp} dp",
                value = settings.heightDp.toFloat(),
                range = 18f..36f,
                onStep = { delta ->
                    SettingsRepository.update { it.copy(heightDp = (it.heightDp + delta).coerceIn(18, 36)) }
                },
                onValueChange = { v ->
                    SettingsRepository.update { it.copy(heightDp = v.toInt()) }
                }
            )

            CalibratedSliderRow(
                label = "歌詞字體大小",
                valueText = "${settings.fontSizeSp} sp",
                value = settings.fontSizeSp.toFloat(),
                range = 10f..16f,
                onStep = { delta ->
                    SettingsRepository.update { it.copy(fontSizeSp = (it.fontSizeSp + delta).coerceIn(10, 16)) }
                },
                onValueChange = { v ->
                    SettingsRepository.update { it.copy(fontSizeSp = v.toInt()) }
                }
            )

            HorizontalDivider(color = Color(0x1FFFFFFF))

            val offsetSign = if (settings.lyricOffsetMs > 0) "+" else ""
            CalibratedSliderRow(
                label = "歌詞時間軸微調（正數＝提前跑詞）",
                valueText = "$offsetSign${settings.lyricOffsetMs} ms",
                value = settings.lyricOffsetMs.coerceIn(-10_000, 10_000).toFloat(),
                range = -10_000f..10_000f,
                onStep = { delta ->
                    SettingsRepository.update {
                        it.copy(lyricOffsetMs = (it.lyricOffsetMs + delta * 100).coerceIn(-10_000, 10_000))
                    }
                },
                onValueChange = { v ->
                    val snapped = ((v / 100f).toInt() * 100).coerceIn(-10_000, 10_000)
                    SettingsRepository.update { it.copy(lyricOffsetMs = snapped) }
                }
            )

            SettingToggleRow(
                title = "觸控穿透（推薦開啟）",
                subtitle = "開啟後從狀態列往下滑仍可順暢拉下通知／控制中心；關閉則點擊小膠囊可跳回 YT Music",
                checked = settings.touchPassThrough,
                onCheckedChange = { checked ->
                    SettingsRepository.update { it.copy(touchPassThrough = checked) }
                }
            )

            SettingToggleRow(
                title = "膠囊底部顯示單句卡拉 OK 進度線",
                subtitle = "於小膠囊下緣繪製細緻的紅色單句進度條",
                checked = settings.showProgressBarInCapsule,
                onCheckedChange = { checked ->
                    SettingsRepository.update { it.copy(showProgressBarInCapsule = checked) }
                }
            )
        }
    }
}

@Composable
private fun CalibratedSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onStep: (Int) -> Unit,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onStep(-1) }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Remove, contentDescription = "減少", modifier = Modifier.size(16.dp))
                }
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                IconButton(onClick = { onStep(1) }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Add, contentDescription = "增加", modifier = Modifier.size(16.dp))
                }
            }
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range
        )
    }
}

@Composable
private fun SupportedPlayersCard(settings: CapsuleSettings) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "歌詞顯示與支援的播放器",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            SettingToggleRow(
                title = "簡體歌詞自動轉成繁體",
                subtitle = "日文歌與原本就是繁體的歌詞不會被轉換",
                checked = settings.convertToTraditional,
                onCheckedChange = { v -> SettingsRepository.update { it.copy(convertToTraditional = v) } }
            )

            SettingToggleRow(
                title = "暫停時保留膠囊",
                subtitle = "停在目前這一句，暫停超過 5 分鐘才自動隱藏",
                checked = settings.keepCapsuleWhenPaused,
                onCheckedChange = { v -> SettingsRepository.update { it.copy(keepCapsuleWhenPaused = v) } }
            )

            HorizontalDivider(color = Color(0x1FFFFFFF))

            SettingToggleRow(
                title = "只在 YouTube Music 播放時啟動",
                subtitle = "開啟後，YouTube 影片與其他播放器一律不會跳出歌詞膠囊",
                checked = settings.onlyYtMusic,
                onCheckedChange = { v -> SettingsRepository.update { it.copy(onlyYtMusic = v) } }
            )

            HorizontalDivider(color = Color(0x1FFFFFFF))

            SettingToggleRow(
                title = "YouTube Music（官方版）",
                subtitle = "com.google.android.apps.youtube.music",
                checked = settings.supportYtMusicOfficial,
                onCheckedChange = { v -> SettingsRepository.update { it.copy(supportYtMusicOfficial = v) } }
            )

            SettingToggleRow(
                title = "YT Music ReVanced / RVX",
                subtitle = "app.revanced / app.rvx YouTube Music 分支",
                checked = settings.supportYtMusicRevanced,
                onCheckedChange = { v -> SettingsRepository.update { it.copy(supportYtMusicRevanced = v) } }
            )

            if (!settings.onlyYtMusic) {
                SettingToggleRow(
                    title = "YouTube / YouTube ReVanced（MV 音樂影片）",
                    subtitle = "自動過濾 Official MV / 唱片公司頻道雜訊並抓取同步歌詞",
                    checked = settings.supportYoutubeVideo,
                    onCheckedChange = { v -> SettingsRepository.update { it.copy(supportYoutubeVideo = v) } }
                )

                SettingToggleRow(
                    title = "允許其他所有音樂播放器",
                    subtitle = "Spotify、Apple Music、Poweramp 等標準媒體通知",
                    checked = settings.supportOtherMusicApps,
                    onCheckedChange = { v -> SettingsRepository.update { it.copy(supportOtherMusicApps = v) } }
                )
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
