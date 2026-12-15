package com.ytlyricscapsule.app.ui

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val YtCapsuleDarkColors = darkColorScheme(
    primary = Color(0xFFFF4D6D),
    onPrimary = Color(0xFF2B0008),
    primaryContainer = Color(0xFF5C0B1E),
    onPrimaryContainer = Color(0xFFFFD9DE),
    secondary = Color(0xFF44D7B6),
    onSecondary = Color(0xFF00382C),
    background = Color(0xFF0C0C10),
    onBackground = Color(0xFFF3F3F7),
    surface = Color(0xFF16161D),
    onSurface = Color(0xFFF3F3F7),
    surfaceVariant = Color(0xFF22222C),
    onSurfaceVariant = Color(0xFFC4C5D0)
)

@Composable
fun YTLyricsCapsuleTheme(
    useDynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colors = if (useDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(context)
    } else {
        YtCapsuleDarkColors
    }

    MaterialTheme(
        colorScheme = colors,
        content = content
    )
}
