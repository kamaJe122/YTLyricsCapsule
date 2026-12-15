package com.ytlyricscapsule.app.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ytlyricscapsule.app.update.AppUpdater
import com.ytlyricscapsule.app.update.ReleaseUpdateInfo
import kotlinx.coroutines.launch

@Composable
fun InAppUpdateCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val (currentCode, currentVerName) = remember { AppUpdater.getCurrentVersionInfo(context) }

    var repoSlug by remember { mutableStateOf(AppUpdater.getConfiguredRepo(context)) }
    var showEditRepoDialog by remember { mutableStateOf(false) }

    var isChecking by remember { mutableStateOf(false) }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableIntStateOf(0) }
    var latestRelease by remember { mutableStateOf<ReleaseUpdateInfo?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var canInstallApks by remember { mutableStateOf(AppUpdater.canInstallPackages(context)) }
    var pendingDownloadedReady by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canInstallApks = AppUpdater.canInstallPackages(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showEditRepoDialog) {
        var draftRepo by remember(repoSlug) { mutableStateOf(repoSlug) }
        AlertDialog(
            onDismissRequest = { showEditRepoDialog = false },
            title = { Text("設定 GitHub 更新來源") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "輸入發佈 APK Release 的 GitHub 倉庫（格式：帳號/倉庫名）：",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = draftRepo,
                        onValueChange = { draftRepo = it },
                        singleLine = true,
                        placeholder = { Text(AppUpdater.DEFAULT_GITHUB_REPO) }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        AppUpdater.setConfiguredRepo(context, draftRepo)
                        repoSlug = AppUpdater.getConfiguredRepo(context)
                        latestRelease = null
                        statusMessage = null
                        errorMessage = null
                        showEditRepoDialog = false
                    }
                ) {
                    Text("儲存")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditRepoDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "App 內建版本更新",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "目前版本：v$currentVerName (Build $currentCode)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(
                    onClick = { showEditRepoDialog = true },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "編輯 GitHub 更新倉庫",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = "更新來源：github.com/$repoSlug",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Check for Updates Button
            OutlinedButton(
                onClick = {
                    if (isChecking || isDownloading) return@OutlinedButton
                    isChecking = true
                    errorMessage = null
                    statusMessage = null
                    scope.launch {
                        val result = AppUpdater.checkLatestRelease(context)
                        isChecking = false
                        result.onSuccess { info ->
                            latestRelease = info
                            val hasNew = AppUpdater.isUpdateNewer(currentCode, currentVerName, info)
                            statusMessage = if (hasNew) {
                                "發現新版本 ${info.tagName}！"
                            } else {
                                "目前已是最新版本 (${info.tagName})"
                            }
                        }.onFailure { err ->
                            errorMessage = err.message ?: "檢查更新失敗"
                        }
                    }
                },
                enabled = !isChecking && !isDownloading,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isChecking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("正在連線 GitHub 檢查最新版本...")
                } else {
                    Text("檢查 GitHub 最新版本")
                }
            }

            errorMessage?.let { err ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x33FF5252))
                        .padding(12.dp)
                ) {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFF8A80)
                    )
                }
            }

            latestRelease?.let { release ->
                val isNewer = AppUpdater.isUpdateNewer(currentCode, currentVerName, release)
                val sizeMb = if (release.sizeBytes > 0) {
                    "%.2f MB".format(release.sizeBytes / (1024.0 * 1024.0))
                } else {
                    "APK"
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (isNewer) Icons.Default.SystemUpdate else Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = if (isNewer) Color(0xFFFF4D6D) else Color(0xFF44D7B6),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isNewer) {
                                        "新版本可用：${release.title}"
                                    } else {
                                        "已是最新版：${release.title}"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = sizeMb,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (release.changelog.isNotBlank()) {
                            Text(
                                text = release.changelog,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (!canInstallApks) {
                            Text(
                                text = "提示：首次在 App 內安裝更新需允許「安裝未知應用程式」權限，點擊下方下載後系統會自動引導開啟。",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFFCC80)
                            )
                        }

                        if (isDownloading) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "正在下載更新 APK... $downloadProgress%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                LinearProgressIndicator(
                                    progress = { (downloadProgress / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                    color = Color(0xFFFF0033)
                                )
                            }
                        } else {
                            Button(
                                onClick = {
                                    isDownloading = true
                                    downloadProgress = 0
                                    errorMessage = null
                                    scope.launch {
                                        val res = AppUpdater.downloadAndInstallApk(
                                            context = context,
                                            apkUrl = release.apkDownloadUrl,
                                            onProgress = { pct -> downloadProgress = pct }
                                        )
                                        isDownloading = false
                                        res.onSuccess {
                                            pendingDownloadedReady = true
                                            if (!AppUpdater.canInstallPackages(context)) {
                                                Toast.makeText(
                                                    context,
                                                    "請開啟「允許來自此來源的應用程式」後返回即可直接安裝！",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }.onFailure { err ->
                                            errorMessage = err.message ?: "下載安裝失敗"
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isNewer) Color(0xFFFF0033) else MaterialTheme.colorScheme.secondary,
                                    contentColor = if (isNewer) Color.White else MaterialTheme.colorScheme.onSecondary
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = if (isNewer) "一鍵下載並覆蓋安裝更新" else "重新下載並覆蓋安裝此版本",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                            }
                        }

                        // Quick retry install button right after returning from Unknown App Sources permission page
                        val readyFile = AppUpdater.getDownloadedApkIfReady(context)
                        if (pendingDownloadedReady && canInstallApks && readyFile != null && !isDownloading) {
                            Text(
                                text = "已取得安裝權限？點此直接啟動剛下載的 APK 安裝器 →",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF44D7B6),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { AppUpdater.promptInstallApk(context, readyFile) }
                                    .padding(vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
