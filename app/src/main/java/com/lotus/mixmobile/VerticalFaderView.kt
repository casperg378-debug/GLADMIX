package com.lotus.mixmobile

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View

/**
 * Modern Digital Touch-Bar vertical mixer fader:
 * - Slim recessed vertical track with subtle calibrated tick marks
 * - Glowing translucent gradient fill rising from bottom (or 0 dB center for bipolar EQ)
 * - Crisp glowing pill handle indicator bar (no bulky metallic cap)
 * - Smooth touch dragging & double-tap reset to default
 */
class VerticalFaderView(
    context: Context,
    var minValue: Float = 0f,
    var maxValue: Float = 200f,
    private var defaultValue: Float = 100f,
    var accentColor: Int = Color.rgb(93, 180, 232),
    var valueFormatter: ((Float) -> String)? = null,
    var onValueChanged: ((Float, Boolean) -> Unit)? = null
    var onLockedTap: (() -> Unit)? = null
) : View(context) {

    var value: Float = defaultValue
        set(v) {
            val clamped = v.coerceIn(minValue, maxValue)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    private var isDragging = false
    private var lastTapMs = 0L

    private val trackBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(17, 25, 36)
    }
    private val trackBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(48, 66, 86)
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.4f
    }
    private val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(18, 28, 40)
    }
    private val pillRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val pillCorePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    private val rect = RectF()
    private val pillRect = RectF()

    fun setValueSilently(v: Float) {
        value = v.coerceIn(minValue, maxValue)
        invalidate()
    }

    fun setDefault(v: Float) {
        defaultValue = v.coerceIn(minValue, maxValue)
    }

    private fun getTrackBounds(density: Float): Pair<Float, Float> {
        val topPad = 14f * density
        val bottomPad = 24f * density
        return topPad to (height - bottomPad).coerceAtLeast(topPad + 20f * density)
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val density = resources.displayMetrics.density
        val (trackTop, trackBottom) = getTrackBounds(density)
        val trackHeight = (trackBottom - trackTop).coerceAtLeast(10f)
        val cx = w / 2f

        val barHalf = (w * 0.085f).coerceIn(3.0f * density, 4.6f * density)
        val cornerR = barHalf

        // Subtle calibrated tick marks on left & right
        val tickSteps = 10
        val tickInner = barHalf + 5f * density
        for (i in 0..tickSteps) {
            val frac = i.toFloat() / tickSteps
            val y = trackBottom - frac * trackHeight
            val isUnity = (i == 5)
            val isMajor = (i == 0 || i == 10 || isUnity)
            val len = if (isUnity) 9f * density else if (isMajor) 7f * density else 4f * density
            tickPaint.color = if (isUnity) Color.argb(170, 232, 210, 140) else Color.rgb(68, 86, 106)
            tickPaint.strokeWidth = if (isUnity) 1.6f * density else 1.1f * density
            canvas.drawLine(cx - tickInner - len, y, cx - tickInner, y, tickPaint)
            canvas.drawLine(cx + tickInner, y, cx + tickInner + len, y, tickPaint)
        }

        // Slim recessed bar track
        rect.set(cx - barHalf, trackTop, cx + barHalf, trackBottom)
        canvas.drawRoundRect(rect, cornerR, cornerR, trackBgPaint)
        canvas.drawRoundRect(rect, cornerR, cornerR, trackBorderPaint)

        // Normalized position & fill range (bottom-up for channel faders, center-out for bipolar EQ)
        val norm = if (maxValue > minValue) ((value - minValue) / (maxValue - minValue)).coerceIn(0f, 1f) else 0f
        val thumbY = trackBottom - norm * trackHeight
        val isBipolar = minValue < 0f && maxValue > 0f
        val anchorY = if (isBipolar) {
            val zeroNorm = ((0f - minValue) / (maxValue - minValue)).coerceIn(0f, 1f)
            trackBottom - zeroNorm * trackHeight
        } else {
            trackBottom
        }
        val fillTop = minOf(thumbY, anchorY)
        val fillBottom = maxOf(thumbY, anchorY)

        if (fillBottom - fillTop > 1f) {
            // Soft outer glow halo
            glowPaint.color = withAlpha(accentColor, if (isDragging) 115 else 64)
            rect.set(cx - barHalf - 1.8f * density, fillTop, cx + barHalf + 1.8f * density, fillBottom)
            canvas.drawRoundRect(rect, cornerR + 2f * density, cornerR + 2f * density, glowPaint)

            // Luminous gradient bar fill
            fillPaint.shader = LinearGradient(
                0f, fillTop, 0f, fillBottom,
                intArrayOf(
                    Color.WHITE,
                    withAlpha(accentColor, 235),
                    withAlpha(accentColor, 110)
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
            rect.set(cx - barHalf + 1f * density, fillTop, cx + barHalf - 1f * density, fillBottom)
            canvas.drawRoundRect(rect, cornerR * 0.85f, cornerR * 0.85f, fillPaint)
            fillPaint.shader = null
        }

        // Crisp glowing thin pill handle indicator bar (Digital Touch-Bar style)
        val pillHalfW = (w * 0.25f).coerceIn(9.5f * density, 14.5f * density)
        val pillHalfH = (if (isDragging) 3.7f else 3.1f) * density
        pillRect.set(cx - pillHalfW, thumbY - pillHalfH, cx + pillHalfW, thumbY + pillHalfH)

        // Subtle pill halo
        glowPaint.color = withAlpha(accentColor, if (isDragging) 140 else 80)
        rect.set(pillRect.left - 2f * density, pillRect.top - 2f * density, pillRect.right + 2f * density, pillRect.bottom + 2f * density)
        canvas.drawRoundRect(rect, pillHalfH + 2f * density, pillHalfH + 2f * density, glowPaint)

        // Pill body + bright rim + center highlight
        canvas.drawRoundRect(pillRect, pillHalfH, pillHalfH, pillBgPaint)
        pillRimPaint.strokeWidth = (if (isDragging) 2.2f else 1.8f) * density
        pillRimPaint.color = if (isDragging) Color.WHITE else accentColor
        canvas.drawRoundRect(pillRect, pillHalfH, pillHalfH, pillRimPaint)

        pillCorePaint.color = if (isDragging) Color.WHITE else withAlpha(accentColor, 210)
        canvas.drawLine(
            pillRect.left + 4f * density,
            thumbY,
            pillRect.right - 4f * density,
            thumbY,
            pillCorePaint.apply { strokeWidth = 1.4f * density }
        )

        // Value readout below track
        val label = valueFormatter?.invoke(value) ?: String.format("%.0f%%", value)
        valuePaint.textSize = 9.2f * density
        valuePaint.color = if (isDragging) Color.WHITE else accentColor
        canvas.drawText(label, cx, h - 5f * density, valuePaint)
    }

    private fun updateFromY(y: Float) {
        val density = resources.displayMetrics.density
        val (trackTop, trackBottom) = getTrackBounds(density)
        val frac = ((trackBottom - y) / (trackBottom - trackTop).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val next = minValue + frac * (maxValue - minValue)
        if (next != value) {
            value = next
            onValueChanged?.invoke(value, true)
        }
    }

    var isLocked: Boolean = false
        set(v) {
            if (field != v) {
                field = v
                isDragging = false
                invalidate()
            }
        }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isLocked) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                onLockedTap?.invoke()
            }
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val now = System.currentTimeMillis()
                if (now - lastTapMs < 280L) {
                    value = defaultValue
                    onValueChanged?.invoke(value, true)
                    invalidate()
                    lastTapMs = 0L
                    return true
                }
                lastTapMs = now
                isDragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                updateFromY(event.y)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging) {
                    updateFromY(event.y)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isDragging) {
                    isDragging = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    invalidate()
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }
}
