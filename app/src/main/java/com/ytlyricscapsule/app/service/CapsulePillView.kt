package com.ytlyricscapsule.app.service

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.view.animation.LinearInterpolator
import com.ytlyricscapsule.app.model.CapsuleSettings
import kotlin.math.max
import kotlin.math.sin

/**
 * Lightweight, 60/120Hz hardware-accelerated custom View that renders the top-left Status Bar Lyrics Capsule.
 * Avoids ComposeView lifecycle overhead inside AccessibilityService overlays while delivering smooth
 * marquee scrolling, animated music equalizer bars, and a subtle bottom karaoke line-progress indicator.
 */
class CapsulePillView(context: Context) : View(context) {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val progressBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x26FFFFFF
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private val pillRect = RectF()
    private val progressRect = RectF()

    private var lyricText: String = ""
    private var lineProgress: Float = 0f
    private var showProgressBar: Boolean = true
    private var maxCapsuleWidthPx: Int = dp(154f).toInt()
    private var capsuleHeightPx: Int = dp(24f).toInt()

    private var measuredTextWidth: Float = 0f
    private var eqPhase: Float = 0f

    /** Uptime when the current lyric text appeared; the marquee position is derived from it on every frame. */
    private var marqueeStartUptimeMs: Long = SystemClock.uptimeMillis()
    /** How long the current lyric line lasts in the song (0 = unknown). */
    private var lineDurationMs: Long = 0L
    private val eqAnimator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
        duration = 1100L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            eqPhase = it.animatedValue as Float
            invalidate()
        }
    }

    init {
        applySettings(CapsuleSettings())
    }

    fun applySettings(settings: CapsuleSettings) {
        val style = settings.themeStyle
        bgPaint.color = style.bgColorArgb
        borderPaint.color = style.borderColorArgb
        accentPaint.color = style.accentColorArgb
        textPaint.color = style.textColorArgb
        val newTextSize = sp(settings.fontSizeSp.toFloat())
        val newMaxWidth = dp(settings.maxWidthDp.toFloat()).toInt()
        val newHeight = dp(settings.heightDp.toFloat()).toInt()
        val sizeChanged = newTextSize != textPaint.textSize ||
            newMaxWidth != maxCapsuleWidthPx ||
            newHeight != capsuleHeightPx
        textPaint.textSize = newTextSize
        maxCapsuleWidthPx = newMaxWidth
        capsuleHeightPx = newHeight
        showProgressBar = settings.showProgressBarInCapsule

        // Called on every 100ms tick: only re-measure / re-layout when a size actually changed,
        // and never restart the marquee here (restarting it each tick kept it frozen at the start).
        if (sizeChanged) {
            measuredTextWidth = textPaint.measureText(lyricText)
            requestLayout()
        }
        invalidate()
    }

    fun updateLyric(text: String, progress: Float, lineDurationMs: Long = 0L) {
        val textChanged = text != lyricText
        lyricText = text
        lineProgress = progress.coerceIn(0f, 1f)
        if (textChanged) {
            this.lineDurationMs = lineDurationMs.coerceAtLeast(0L)
            measuredTextWidth = textPaint.measureText(lyricText)
            marqueeStartUptimeMs = SystemClock.uptimeMillis()
            requestLayout()
        } else if (lineDurationMs > 0L) {
            this.lineDurationMs = lineDurationMs
        }
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!eqAnimator.isStarted) eqAnimator.start()
    }

    override fun onDetachedFromWindow() {
        eqAnimator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val iconZonePx = dp(22f)
        val rightPadPx = dp(10f)
        val desiredWidth = (iconZonePx + measuredTextWidth + rightPadPx).toInt()
        val minWidth = dp(64f).toInt()
        val finalWidth = desiredWidth.coerceIn(minWidth, maxCapsuleWidthPx)
        setMeasuredDimension(finalWidth, capsuleHeightPx)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val radius = h / 2f
        val halfStroke = borderPaint.strokeWidth / 2f
        pillRect.set(halfStroke, halfStroke, w - halfStroke, h - halfStroke)

        // 1. Capsule Background & Subtle Border
        canvas.drawRoundRect(pillRect, radius, radius, bgPaint)
        canvas.drawRoundRect(pillRect, radius, radius, borderPaint)

        // 2. Animated 3-bar YT Music Equalizer Icon on the left
        val eqStartX = dp(8.5f)
        val barWidth = dp(2.1f)
        val barGap = dp(1.6f)
        val maxBarH = h * 0.46f
        val minBarH = h * 0.16f
        val centerY = h / 2f

        for (i in 0..2) {
            val wave = (sin(eqPhase + i * 1.35f) + 1f) / 2f
            val barH = minBarH + (maxBarH - minBarH) * wave
            val left = eqStartX + i * (barWidth + barGap)
            val top = centerY - barH / 2f
            val bottom = centerY + barH / 2f
            canvas.drawRoundRect(left, top, left + barWidth, bottom, barWidth / 2f, barWidth / 2f, accentPaint)
        }

        // 3. Clipped Lyric Text (with automatic smooth horizontal scroll if longer than capsule)
        val textStartX = dp(22f)
        val textEndX = w - dp(8f)
        val availableWidth = max(1f, textEndX - textStartX)

        val fontMetrics = textPaint.fontMetrics
        val baselineY = h / 2f - (fontMetrics.ascent + fontMetrics.descent) / 2f - if (showProgressBar) dp(0.8f) else 0f

        canvas.save()
        canvas.clipRect(textStartX, 0f, textEndX, h)
        val overflow = measuredTextWidth - availableWidth
        if (overflow <= dp(2f)) {
            canvas.drawText(lyricText, textStartX, baselineY, textPaint)
        } else {
            val offset = computeMarqueeOffset(overflow + dp(6f))
            canvas.drawText(lyricText, textStartX - offset, baselineY, textPaint)
            // Keep frames coming while scrolling even if the EQ animator is paused.
            postInvalidateOnAnimation()
        }
        canvas.restore()

        // 4. Optional Bottom Karaoke Line-Progress Indicator inside Capsule
        if (showProgressBar && w > dp(40f)) {
            val inset = radius * 0.65f
            val barHeight = dp(1.8f)
            val barTop = h - barHeight - dp(1.5f)
            val barWidthTotal = max(0f, w - inset * 2f)
            progressRect.set(inset, barTop, inset + barWidthTotal, barTop + barHeight)
            canvas.drawRoundRect(progressRect, barHeight / 2f, barHeight / 2f, progressBgPaint)

            val activeWidth = barWidthTotal * lineProgress
            if (activeWidth > 1f) {
                progressRect.set(inset, barTop, inset + activeWidth, barTop + barHeight)
                canvas.drawRoundRect(progressRect, barHeight / 2f, barHeight / 2f, accentPaint)
            }
        }
    }

    /**
     * Time-based marquee that adapts to the capsule's real width:
     * wait briefly → scroll the hidden part into view → hold at the end → jump back and repeat.
     * The scroll speed is fitted to how long the lyric line lasts, so the whole line is read
     * before the next one starts (bounded so it is never unreadably fast or uselessly slow).
     */
    private fun computeMarqueeOffset(scrollDistancePx: Float): Float {
        val distanceDp = scrollDistancePx / dp(1f)
        val fastestMs = (distanceDp * 9f).toLong()   // ≈110 dp/s
        val slowestMs = (distanceDp * 40f).toLong()  // ≈25 dp/s
        val scrollMs = if (lineDurationMs > 0L) {
            (lineDurationMs - MARQUEE_START_DELAY_MS - MARQUEE_END_HOLD_MS).coerceIn(fastestMs, slowestMs)
        } else {
            (distanceDp * 22f).toLong()
        }.coerceAtLeast(300L)

        val cycleMs = MARQUEE_START_DELAY_MS + scrollMs + MARQUEE_LOOP_HOLD_MS
        val t = (SystemClock.uptimeMillis() - marqueeStartUptimeMs).coerceAtLeast(0L) % cycleMs
        val fraction = when {
            t < MARQUEE_START_DELAY_MS -> 0f
            t < MARQUEE_START_DELAY_MS + scrollMs -> (t - MARQUEE_START_DELAY_MS).toFloat() / scrollMs
            else -> 1f
        }
        return scrollDistancePx * fraction
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    private companion object {
        const val MARQUEE_START_DELAY_MS = 500L
        const val MARQUEE_END_HOLD_MS = 400L
        const val MARQUEE_LOOP_HOLD_MS = 1500L
    }
}
