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
 * Hardware-style vertical mixer fader with recessed groove, calibrated tick marks,
 * metallic sculpted fader cap, smooth touch dragging, and double-tap reset.
 */
class VerticalFaderView(
    context: Context,
    var minValue: Float = 0f,
    var maxValue: Float = 200f,
    private var defaultValue: Float = 100f,
    var accentColor: Int = Color.rgb(93, 180, 232),
    var valueFormatter: ((Float) -> String)? = null,
    var onValueChanged: ((Float, Boolean) -> Unit)? = null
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

    private val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(19, 28, 37)
    }
    private val grooveBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(65, 85, 104)
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(120, 120, 130)
        strokeWidth = 1.5f
    }
    private val capPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val capEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(125, 125, 136)
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val capNotchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 232, 150)
        strokeWidth = 3f
    }
    private val gripPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(24, 24, 28)
        strokeWidth = 1.5f
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(93, 180, 232)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val scalePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(140, 140, 150)
        textAlign = Paint.Align.RIGHT
    }

    private val rect = RectF()
    private val capRect = RectF()

    fun setValueSilently(v: Float) {
        value = v.coerceIn(minValue, maxValue)
        invalidate()
    }

    fun setDefault(v: Float) {
        defaultValue = v.coerceIn(minValue, maxValue)
    }

    private fun getTrackBounds(density: Float): Pair<Float, Float> {
        val topPad = 20f * density
        val bottomPad = 26f * density
        return topPad to (height - bottomPad).coerceAtLeast(topPad + 20f * density)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val density = resources.displayMetrics.density
        val (trackTop, trackBottom) = getTrackBounds(density)
        val trackHeight = (trackBottom - trackTop).coerceAtLeast(10f)
        val cx = w / 2f + 4f * density

        // Scale ticks & subtle dB labels
        val tickSteps = 10
        scalePaint.textSize = 7.5f * density
        for (i in 0..tickSteps) {
            val frac = i.toFloat() / tickSteps
            val y = trackBottom - frac * trackHeight
            val isMajor = i == 0 || i == 5 || i == 10
            val len = if (isMajor) 11f * density else 6f * density
            tickPaint.color = if (i == 5) accentColor else Color.rgb(92, 92, 102)
            canvas.drawLine(cx - 8f * density - len, y, cx - 8f * density, y, tickPaint)
            canvas.drawLine(cx + 8f * density, y, cx + 8f * density + len, y, tickPaint)
        }

        // Recessed fader groove
        val grooveHalf = 3.5f * density
        rect.set(cx - grooveHalf, trackTop, cx + grooveHalf, trackBottom)
        canvas.drawRoundRect(rect, grooveHalf, grooveHalf, groovePaint)
        canvas.drawRoundRect(rect, grooveHalf, grooveHalf, grooveBorderPaint)

        // Normalized position
        val norm = if (maxValue > minValue) ((value - minValue) / (maxValue - minValue)).coerceIn(0f, 1f) else 0f
        val capY = trackBottom - norm * trackHeight

        // Active glow inside groove below cap
        fillPaint.color = accentColor
        rect.set(cx - grooveHalf * 0.55f, capY, cx + grooveHalf * 0.55f, trackBottom)
        canvas.drawRoundRect(rect, grooveHalf * 0.5f, grooveHalf * 0.5f, fillPaint)

        // Sculpted metallic fader cap
        val capHalfW = (w * 0.34f).coerceIn(14f * density, 24f * density)
        val capHalfH = 11f * density
        capRect.set(cx - capHalfW, capY - capHalfH, cx + capHalfW, capY + capHalfH)
        capPaint.shader = LinearGradient(
            0f, capRect.top, 0f, capRect.bottom,
            intArrayOf(
                Color.rgb(98, 98, 108),
                Color.rgb(65, 85, 104),
                Color.rgb(28, 28, 34),
                Color.rgb(66, 66, 76)
            ),
            floatArrayOf(0f, 0.42f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(capRect, 3.5f * density, 3.5f * density, capPaint)
        capEdgePaint.color = if (isDragging) accentColor else Color.rgb(125, 125, 136)
        canvas.drawRoundRect(capRect, 3.5f * density, 3.5f * density, capEdgePaint)

        // Grip lines & center marker notch
        canvas.drawLine(capRect.left + 3f * density, capY - 5f * density, capRect.right - 3f * density, capY - 5f * density, gripPaint)
        canvas.drawLine(capRect.left + 3f * density, capY + 5f * density, capRect.right - 3f * density, capY + 5f * density, gripPaint)
        capNotchPaint.color = if (isDragging) Color.WHITE else accentColor
        canvas.drawLine(capRect.left + 2f * density, capY, capRect.right - 2f * density, capY, capNotchPaint)

        // Readout below track
        val label = valueFormatter?.invoke(value) ?: String.format("%.0f%%", value)
        valuePaint.textSize = 9.5f * density
        valuePaint.color = if (isDragging) Color.WHITE else accentColor
        canvas.drawText(label, cx, h - 6f * density, valuePaint)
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

    override fun onTouchEvent(event: MotionEvent): Boolean {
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
