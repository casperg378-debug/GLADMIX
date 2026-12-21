package com.lotus.mixmobile

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Hardware-style rotary mixer knob with LED arc ring, optional bipolar center detent,
 * vertical drag control, and double-tap reset.
 */
class RotaryKnobView(
    context: Context,
    var label: String = "",
    var minValue: Float = 0f,
    var maxValue: Float = 100f,
    private var defaultValue: Float = 50f,
    var bipolar: Boolean = false,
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

    private val startAngle = 135f
    private val sweepRange = 270f

    private var lastTouchY = 0f
    private var isDragging = false
    private var lastTapMs = 0L

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(47, 67, 86)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(110, 110, 120)
        strokeWidth = 2f
        strokeCap = Paint.Cap.ROUND
    }
    private val knobBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knobRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(88, 86, 94)
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }
    private val indicatorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 232, 150)
        strokeCap = Paint.Cap.ROUND
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(195, 195, 204)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(93, 180, 232)
        textAlign = Paint.Align.CENTER
    }
    private val arcRect = RectF()
    private var cachedRadius = -1f
    private var cachedCx = -1f
    private var cachedCy = -1f

    fun setValueSilently(v: Float) {
        value = v.coerceIn(minValue, maxValue)
        invalidate()
    }

    fun setDefault(v: Float) {
        defaultValue = v.coerceIn(minValue, maxValue)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val density = resources.displayMetrics.density
        val labelH = if (label.isNotEmpty()) 13f * density else 0f
        val valueH = 14f * density
        val availW = w - 8f * density
        val availH = h - labelH - valueH - 4f * density
        val diameter = min(availW, availH).coerceAtLeast(18f * density)
        val cx = w / 2f
        val cy = labelH + availH / 2f + 2f * density
        val outerR = diameter / 2f
        val arcR = outerR - 3f * density
        val knobR = (outerR * 0.68f).coerceAtLeast(8f * density)

        val strokeW = (outerR * 0.14f).coerceIn(2.5f * density, 5.5f * density)
        trackPaint.strokeWidth = strokeW
        arcPaint.strokeWidth = strokeW
        arcPaint.color = accentColor

        // Label on top
        if (label.isNotEmpty()) {
            labelPaint.textSize = (diameter * 0.18f).coerceIn(8.5f * density, 11.5f * density)
            canvas.drawText(label, cx, labelH - 2f * density, labelPaint)
        }

        // Tick marks
        val tickCount = 11
        val tickInner = outerR * 0.90f
        val tickOuter = outerR * 1.00f
        for (i in 0 until tickCount) {
            val deg = startAngle + (sweepRange * i / (tickCount - 1))
            val rad = Math.toRadians(deg.toDouble())
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            tickPaint.color = if (i == 0 || i == tickCount - 1 || (bipolar && i == tickCount / 2)) {
                accentColor
            } else {
                Color.rgb(95, 95, 106)
            }
            canvas.drawLine(
                cx + tickInner * cosA, cy + tickInner * sinA,
                cx + tickOuter * cosA, cy + tickOuter * sinA,
                tickPaint
            )
        }

        // LED arc track
        arcRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
        canvas.drawArc(arcRect, startAngle, sweepRange, false, trackPaint)

        // Active LED arc
        val norm = if (maxValue > minValue) ((value - minValue) / (maxValue - minValue)).coerceIn(0f, 1f) else 0f
        if (bipolar) {
            val centerAngle = startAngle + sweepRange / 2f
            val valAngle = startAngle + sweepRange * norm
            val sweep = valAngle - centerAngle
            if (kotlin.math.abs(sweep) > 1f) {
                canvas.drawArc(arcRect, centerAngle, sweep, false, arcPaint)
            }
        } else {
            val sweep = sweepRange * norm
            if (sweep > 1f) {
                canvas.drawArc(arcRect, startAngle, sweep, false, arcPaint)
            }
        }

        // Metallic radial gradient knob body
        if (cachedRadius != knobR || cachedCx != cx || cachedCy != cy) {
            cachedRadius = knobR
            cachedCx = cx
            cachedCy = cy
            knobBodyPaint.shader = RadialGradient(
                cx - knobR * 0.25f, cy - knobR * 0.28f, knobR * 1.2f,
                intArrayOf(
                    Color.rgb(82, 82, 92),
                    Color.rgb(34, 34, 40),
                    Color.rgb(16, 16, 20)
                ),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, knobR, knobBodyPaint)
        canvas.drawCircle(cx, cy, knobR, knobRimPaint)

        // Indicator pointer
        val angleRad = Math.toRadians((startAngle + sweepRange * norm).toDouble())
        indicatorPaint.strokeWidth = (knobR * 0.14f).coerceIn(2f * density, 4f * density)
        indicatorPaint.color = if (isDragging) Color.WHITE else accentColor
        val pStart = knobR * 0.22f
        val pEnd = knobR * 0.84f
        canvas.drawLine(
            cx + pStart * cos(angleRad).toFloat(),
            cy + pStart * sin(angleRad).toFloat(),
            cx + pEnd * cos(angleRad).toFloat(),
            cy + pEnd * sin(angleRad).toFloat(),
            indicatorPaint
        )

        // Value readout below
        val text = valueFormatter?.invoke(value) ?: String.format("%.0f", value)
        valuePaint.textSize = (diameter * 0.17f).coerceIn(8f * density, 11f * density)
        valuePaint.color = if (isDragging) Color.WHITE else accentColor
        canvas.drawText(text, cx, h - 3f * density, valuePaint)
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
                lastTouchY = event.y
                isDragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging) {
                    val dy = lastTouchY - event.y
                    lastTouchY = event.y
                    val sensitivity = (maxValue - minValue) / (150f * resources.displayMetrics.density)
                    val next = (value + dy * sensitivity).coerceIn(minValue, maxValue)
                    if (next != value) {
                        value = next
                        onValueChanged?.invoke(value, true)
                    }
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
