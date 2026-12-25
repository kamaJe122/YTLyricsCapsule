package com.ytlyricscapsule.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import com.ytlyricscapsule.app.MainActivity
import com.ytlyricscapsule.app.model.CapsuleHorizontalAnchor
import com.ytlyricscapsule.app.model.CapsuleMode
import com.ytlyricscapsule.app.model.CapsuleSettings
import com.ytlyricscapsule.app.model.CapsuleUiState
import java.lang.ref.WeakReference

/**
 * Manages the top status bar custom capsule window (supports Left, Center, and Right status bar placement).
 * - Prefers [StatusBarCapsuleAccessibilityService] (`TYPE_ACCESSIBILITY_OVERLAY`) which draws
 *   directly on top of the Android 16/17 status bar layer.
 * - Automatically falls back to `TYPE_APPLICATION_OVERLAY` if `SYSTEM_ALERT_WINDOW` is granted
 *   and Accessibility is not yet enabled.
 */
object StatusBarCapsuleOverlayManager {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var accessibilityServiceRef: WeakReference<AccessibilityService>? = null

    private var activeWindowManager: WindowManager? = null
    private var activePillView: CapsulePillView? = null
    private var activeWindowType: Int = 0
    private var activeParams: WindowManager.LayoutParams? = null
    private var currentSourcePackage: String = ""
    private var pausedNow: Boolean = false

    fun onAccessibilityServiceConnected(service: AccessibilityService) {
        mainHandler.post {
            accessibilityServiceRef = WeakReference(service)
            if (activePillView != null && activeWindowType != WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) {
                removeOverlayInternal()
            }
            LyricsCoordinator.requestImmediateSync(service.applicationContext)
        }
    }

    fun onAccessibilityServiceDisconnected() {
        mainHandler.post {
            if (activeWindowType == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY) {
                removeOverlayInternal()
            }
            accessibilityServiceRef = null
        }
    }

    fun isAccessibilityConnected(): Boolean = accessibilityServiceRef?.get() != null

    fun isOverlayActivelyDisplayed(): Boolean = activePillView != null

    fun sync(appContext: Context, state: CapsuleUiState, settings: CapsuleSettings) {
        mainHandler.post {
            val visibleState = state.isPlaying || (state.isPaused && settings.keepCapsuleWhenPaused)
            val shouldShowCustom = settings.enabled &&
                visibleState &&
                state.track != null &&
                (settings.capsuleMode == CapsuleMode.CUSTOM_OVERLAY_ONLY ||
                    settings.capsuleMode == CapsuleMode.DUAL_SMART)

            if (!shouldShowCustom) {
                removeOverlayInternal()
                return@post
            }

            val a11yService = accessibilityServiceRef?.get()
            val canUseA11y = a11yService != null
            val canUseAppOverlay = Settings.canDrawOverlays(appContext)

            if (!canUseA11y && !canUseAppOverlay) {
                removeOverlayInternal()
                return@post
            }

            val targetType = if (canUseA11y) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            }
            val hostContext: Context = if (canUseA11y) a11yService!! else appContext

            if (activePillView != null && activeWindowType != targetType) {
                removeOverlayInternal()
            }

            pausedNow = !state.isPlaying
            currentSourcePackage = state.track?.packageName.orEmpty()
            val displayText = state.currentLineText.ifBlank {
                "${state.track?.cleanTitle.orEmpty()} • ${state.track?.cleanArtist.orEmpty()}"
            }

            if (activePillView == null) {
                createAndAttachOverlay(hostContext, targetType, settings, displayText, state.lineProgress, state.currentLineDurationMs)
            } else {
                updateExistingOverlay(hostContext, settings, displayText, state.lineProgress, state.currentLineDurationMs)
            }
        }
    }

    private fun createAndAttachOverlay(
        hostContext: Context,
        windowType: Int,
        settings: CapsuleSettings,
        text: String,
        lineProgress: Float,
        lineDurationMs: Long
    ) {
        val wm = hostContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val pillView = CapsulePillView(hostContext).apply {
            applySettings(settings)
            updateLyric(text, lineProgress, lineDurationMs)
            setPaused(pausedNow)
            applyCameraAvoidance(this, wm, settings)
            setOnClickListener {
                if (!settings.touchPassThrough) {
                    openCurrentMusicApp(hostContext.applicationContext)
                }
            }
        }

        val params = buildLayoutParams(hostContext, windowType, settings)
        runCatching {
            wm.addView(pillView, params)
            activeWindowManager = wm
            activePillView = pillView
            activeWindowType = windowType
            activeParams = params
        }
    }

    private fun updateExistingOverlay(
        hostContext: Context,
        settings: CapsuleSettings,
        text: String,
        lineProgress: Float,
        lineDurationMs: Long
    ) {
        val pill = activePillView ?: return
        val wm = activeWindowManager ?: return
        val oldParams = activeParams ?: return

        pill.applySettings(settings)
        pill.updateLyric(text, lineProgress, lineDurationMs)
        pill.setPaused(pausedNow)
        applyCameraAvoidance(pill, wm, settings)

        val newGravity = resolveWindowGravity(settings.horizontalAnchor)
        val newX = dpToPx(hostContext, settings.xOffsetDp)
        val newY = dpToPx(hostContext, settings.yOffsetDp)
        val desiredFlags = buildWindowFlags(settings.touchPassThrough)

        if (oldParams.gravity != newGravity ||
            oldParams.x != newX ||
            oldParams.y != newY ||
            oldParams.flags != desiredFlags
        ) {
            oldParams.gravity = newGravity
            oldParams.x = newX
            oldParams.y = newY
            oldParams.flags = desiredFlags
            runCatching { wm.updateViewLayout(pill, oldParams) }
        }
    }

    /**
     * Gives the capsule the front-camera cutout so the lyrics skip over the lens.
     * When centered, the capsule is also widened by the camera gap (Dynamic-Island style).
     */
    private fun applyCameraAvoidance(pill: CapsulePillView, wm: WindowManager, settings: CapsuleSettings) {
        val cutout = topCameraCutout(wm)
        pill.setCameraCutout(cutout, reserveGap = settings.horizontalAnchor == CapsuleHorizontalAnchor.CENTER)
    }

    private var cachedCutoutRotation: Int = -1
    private var cachedCutout: Rect? = null

    @Suppress("DEPRECATION")
    private fun topCameraCutout(wm: WindowManager): Rect? {
        val display = runCatching { wm.defaultDisplay }.getOrNull() ?: return null
        val rotation = display.rotation
        if (rotation == cachedCutoutRotation) return cachedCutout
        val rect = runCatching { display.cutout?.boundingRectTop }.getOrNull()
        cachedCutout = rect?.takeIf { !it.isEmpty }?.let { Rect(it) }
        cachedCutoutRotation = rotation
        return cachedCutout
    }

    private fun buildLayoutParams(
        context: Context,
        windowType: Int,
        settings: CapsuleSettings
    ): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            buildWindowFlags(settings.touchPassThrough),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = resolveWindowGravity(settings.horizontalAnchor)
            x = dpToPx(context, settings.xOffsetDp)
            y = dpToPx(context, settings.yOffsetDp)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            title = "YTLyricsStatusBarCapsule"
        }
    }

    private fun resolveWindowGravity(anchor: CapsuleHorizontalAnchor): Int {
        val horizontal = when (anchor) {
            CapsuleHorizontalAnchor.LEFT -> Gravity.START
            CapsuleHorizontalAnchor.CENTER -> Gravity.CENTER_HORIZONTAL
            CapsuleHorizontalAnchor.RIGHT -> Gravity.END
        }
        return Gravity.TOP or horizontal
    }

    @Suppress("DEPRECATION")
    private fun buildWindowFlags(touchPassThrough: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR
        if (touchPassThrough) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return flags
    }

    private fun removeOverlayInternal() {
        val view = activePillView
        val wm = activeWindowManager
        if (view != null && wm != null) {
            runCatching { wm.removeViewImmediate(view) }
                .onFailure { runCatching { wm.removeView(view) } }
        }
        activePillView = null
        activeWindowManager = null
        activeParams = null
        activeWindowType = 0
    }

    private fun openCurrentMusicApp(appContext: Context) {
        val intent = if (currentSourcePackage.isNotBlank()) {
            appContext.packageManager.getLaunchIntentForPackage(currentSourcePackage)
        } else {
            null
        } ?: Intent(appContext, MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { appContext.startActivity(intent) }
    }

    private fun dpToPx(context: Context, dp: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            context.resources.displayMetrics
        ).toInt()
}
