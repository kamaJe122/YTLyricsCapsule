package com.ytlyricscapsule.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ytlyricscapsule.app.data.SettingsRepository
import com.ytlyricscapsule.app.permission.AppPermissions
import com.ytlyricscapsule.app.service.LyricsCoordinator
import com.ytlyricscapsule.app.ui.MainScreen
import com.ytlyricscapsule.app.ui.YTLyricsCapsuleTheme
import com.ytlyricscapsule.app.util.PermissionHelper

class MainActivity : ComponentActivity() {

    /** 每一版第一次打開時，把還沒開的權限一次列出來 */
    override fun onResume() {
        super.onResume()
        if (AppPermissions.due(this) > 0) AppPermissions.open(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SettingsRepository.init(applicationContext)
        LyricsCoordinator.init(applicationContext)
        enableEdgeToEdge()

        setContent {
            YTLyricsCapsuleTheme {
                val settings by SettingsRepository.settings.collectAsState()
                val uiState by LyricsCoordinator.uiState.collectAsState()
                var permissions by remember {
                    mutableStateOf(PermissionHelper.checkAll(this@MainActivity))
                }

                val notifPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) {
                    permissions = PermissionHelper.checkAll(this@MainActivity)
                    LyricsCoordinator.requestImmediateSync(applicationContext)
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            permissions = PermissionHelper.checkAll(this@MainActivity)
                            LyricsCoordinator.requestImmediateSync(applicationContext)
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                MainScreen(
                    settings = settings,
                    uiState = uiState,
                    permissions = permissions,
                    onRequestPostNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                )
            }
        }
    }
}
