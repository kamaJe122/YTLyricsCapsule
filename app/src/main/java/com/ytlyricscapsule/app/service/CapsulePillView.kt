package com.ytlyricscapsule.app.service

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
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
    private var marqueeOffsetPx: Float = 0f
    private var eqPhase: Float = 0f

    private var marqueeAnimator: ValueAnimator? = null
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
        textPaint.textSize = sp(settings.fontSizeSp.toFloat())

        maxCapsuleWidthPx = dp(settings.maxWidthDp.toFloat()).toInt()
        capsuleHeightPx = dp(settings.heightDp.toFloat()).toInt()
        showProgressBar = settings.showProgressBarInCapsule

        recalculateTextAndMarquee(resetMarquee = false)
        requestLayout()
        invalidate()
    }

    fun updateLyric(text: String, progress: Float) {
        val textChanged = text != lyricText
        lyricText = text
        lineProgress = progress.coerceIn(0f, 1f)
        if (textChanged) {
            recalculateTextAndMarquee(resetMarquee = true)
            requestLayout()
        }
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!eqAnimator.isStarted) eqAnimator.start()
    }

    override fun onDetachedFromWindow() {
        eqAnimator.cancel()
        marqueeAnimator?.cancel()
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
        if (measuredTextWidth <= availableWidth) {
            canvas.drawText(lyricText, textStartX, baselineY, textPaint)
        } else {
            canvas.drawText(lyricText, textStartX - marqueeOffsetPx, baselineY, textPaint)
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

    private fun recalculateTextAndMarquee(resetMarquee: Boolean) {
        measuredTextWidth = textPaint.measureText(lyricText)
        val availableWidth = max(1f, maxCapsuleWidthPx - dp(30f))
        val overflow = measuredTextWidth - availableWidth

        if (resetMarquee) {
            marqueeAnimator?.cancel()
            marqueeOffsetPx = 0f
        }

        if (overflow > dp(3f)) {
            if (resetMarquee || marqueeAnimator == null || marqueeAnimator?.isRunning != true) {
                marqueeAnimator?.cancel()
                val scrollDuration = (1800L + (overflow / dp(1f) * 28f).toLong()).coerceIn(2000L, 6500L)
                marqueeAnimator = ValueAnimator.ofFloat(0f, overflow + dp(8f)).apply {
                    startDelay = 450L
                    duration = scrollDuration
                    interpolator = LinearInterpolator()
                    addUpdateListener {
                        marqueeOffsetPx = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            }
        } else {
            marqueeAnimator?.cancel()
            marqueeOffsetPx = 0f
        }
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
}
