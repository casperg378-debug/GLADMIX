package com.lotus.mixmobile

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.log10

/**
 * Segmented hardware LED stereo output peak meter (L / R) with peak-hold indicators.
 */
class PeakMeterView(context: Context) : View(context) {
    private var levelL = 0f
    private var levelR = 0f
    private var holdL = 0f
    private var holdR = 0f

    private val offPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(26, 36, 46) }
    private val greenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(60, 200, 148) }
    private val yellowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(230, 162, 76) }
    private val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(219, 90, 90) }
    private val holdPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(126, 201, 245) }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(93, 180, 232)
        typeface = Typeface.DEFAULT_BOLD
    }
    private val rect = RectF()
    private val segments = 28

    fun updateLevels(left: Float, right: Float) {
        levelL = toMeterFraction(left)
        levelR = toMeterFraction(right)
        holdL = if (levelL >= holdL) levelL else (holdL - 0.018f).coerceAtLeast(0f)
        holdR = if (levelR >= holdR) levelR else (holdR - 0.018f).coerceAtLeast(0f)
        invalidate()
    }

    private fun toMeterFraction(linear: Float): Float {
        if (linear <= 1e-4f) return 0f
        val db = (20.0 * log10(linear.toDouble())).toFloat()
        return ((db + 54f) / 54f).coerceIn(0f, 1f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val density = resources.displayMetrics.density
        val labelWidth = 22f * density
        val barHeight = (h - 10f * density) / 2f
        val trackLeft = labelWidth
        val trackRight = w - 4f * density
        val trackWidth = (trackRight - trackLeft).coerceAtLeast(10f)

        textPaint.textSize = 11f * density
        canvas.drawText("L", 4f * density, barHeight * 0.80f, textPaint)
        drawSegmentedBar(canvas, trackLeft, 2f * density, trackWidth, barHeight - 2f * density, levelL, holdL, density)

        canvas.drawText("R", 4f * density, barHeight + 6f * density + barHeight * 0.80f, textPaint)
        drawSegmentedBar(canvas, trackLeft, barHeight + 8f * density, trackWidth, barHeight - 2f * density, levelR, holdR, density)
    }

    private fun drawSegmentedBar(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        fraction: Float,
        holdFraction: Float,
        density: Float
    ) {
        val gap = 2f * density
        val segW = (width - gap * (segments - 1)) / segments
        val activeSeg = (fraction * segments).toInt()
        val holdSeg = ((holdFraction * segments).toInt() - 1).coerceIn(-1, segments - 1)

        for (i in 0 until segments) {
            val sx = left + i * (segW + gap)
            rect.set(sx, top, sx + segW, top + height)
            val norm = (i + 1).toFloat() / segments
            val paint = when {
                i == holdSeg && holdFraction > 0.03f -> holdPaint
                i < activeSeg && norm > 0.88f -> redPaint
                i < activeSeg && norm > 0.68f -> yellowPaint
                i < activeSeg -> greenPaint
                else -> offPaint
            }
            canvas.drawRoundRect(rect, 2f * density, 2f * density, paint)
        }
    }
}
