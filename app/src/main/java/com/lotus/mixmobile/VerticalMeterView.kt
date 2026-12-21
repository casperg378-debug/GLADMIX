package com.lotus.mixmobile

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.log10

/**
 * Compact vertical segmented LED peak meter placed directly beside each mixer fader.
 */
class VerticalMeterView(context: Context) : View(context) {
    private var level = 0f
    private var hold = 0f
    private val segments = 16

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0e161f") }
    private val offPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1c2a38") }
    private val greenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#36c98e") }
    private val amberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#e8a54a") }
    private val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#df5858") }
    private val rect = RectF()

    fun updateLevel(linear: Float) {
        val db = if (linear <= 1e-4f) -54f else (20.0 * log10(linear.toDouble())).toFloat()
        val frac = ((db + 54f) / 54f).coerceIn(0f, 1f)
        level = frac
        hold = if (frac >= hold) frac else (hold - 0.025f).coerceAtLeast(0f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, 4f, 4f, bgPaint)

        val pad = 2f
        val gap = 2f
        val usableH = (h - pad * 2f - gap * (segments - 1)).coerceAtLeast(1f)
        val segH = usableH / segments
        val lit = (level * segments).toInt()
        val holdIdx = (hold * segments).toInt().coerceIn(0, segments - 1)

        for (i in 0 until segments) {
            val top = h - pad - (i + 1) * segH - i * gap
            rect.set(pad, top, w - pad, top + segH)
            val paint = if (i < lit || (hold > 0.03f && i == holdIdx)) {
                when {
                    i >= 13 -> redPaint
                    i >= 10 -> amberPaint
                    else -> greenPaint
                }
            } else {
                offPaint
            }
            canvas.drawRoundRect(rect, 2f, 2f, paint)
        }
    }
}
