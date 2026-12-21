package com.lotus.mixmobile

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.abs
import kotlin.math.log10

/**
 * Modern high-resolution horizontal LED stereo peak meter (L / R)
 * with smooth ballistics, continuous gradient, subtle glow, and peak hold.
 */
class PeakMeterView(context: Context) : View(context) {
    private var levelL = 0f
    private var levelR = 0f
    private var holdL = 0f
    private var holdR = 0f
    private var holdFramesL = 0
    private var holdFramesR = 0
    private var isMutedState = false
    private val segments = 36

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0a1017") }
    private val offPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#141f2b") }
    private val offMutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#111820") }
    private val segPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6ec1f0")
        typeface = Typeface.DEFAULT_BOLD
    }
    private val rect = RectF()
    private val glowRect = RectF()
    private val segColors = IntArray(segments) { idx ->
        val t = idx.toFloat() / (segments - 1).toFloat()
        computeGradientColor(t)
    }

    private fun computeGradientColor(t: Float): Int {
        return when {
            t < 0.45f -> lerpColor(Color.parseColor("#0bd4a4"), Color.parseColor("#2ee69b"), t / 0.45f)
            t < 0.72f -> lerpColor(Color.parseColor("#2ee69b"), Color.parseColor("#92e665"), (t - 0.45f) / 0.27f)
            t < 0.88f -> lerpColor(Color.parseColor("#92e665"), Color.parseColor("#f7b83b"), (t - 0.72f) / 0.16f)
            else -> lerpColor(Color.parseColor("#f7b83b"), Color.parseColor("#ff525e"), (t - 0.88f) / 0.12f)
        }
    }

    private fun lerpColor(c1: Int, c2: Int, f: Float): Int {
        val k = f.coerceIn(0f, 1f)
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).toInt()
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).toInt()
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).toInt()
        return Color.rgb(r, g, b)
    }

    fun updateLevels(left: Float, right: Float, muted: Boolean = false) {
        val prevL = levelL
        val prevR = levelR
        val prevMuted = isMutedState
        isMutedState = muted

        if (muted) {
            levelL = 0f
            levelR = 0f
            holdL = 0f
            holdR = 0f
            holdFramesL = 0
            holdFramesR = 0
            if (prevL > 0.001f || prevR > 0.001f || !prevMuted) invalidate()
            return
        }

        val targetL = toMeterFraction(left)
        val targetR = toMeterFraction(right)

        levelL = if (targetL >= levelL) levelL + (targetL - levelL) * 0.62f else levelL * 0.82f + targetL * 0.18f
        levelR = if (targetR >= levelR) levelR + (targetR - levelR) * 0.62f else levelR * 0.82f + targetR * 0.18f
        if (levelL < 0.006f && targetL == 0f) levelL = 0f
        if (levelR < 0.006f && targetR == 0f) levelR = 0f

        if (levelL >= holdL) {
            holdL = levelL
            holdFramesL = 18
        } else if (holdFramesL > 0) {
            holdFramesL--
        } else {
            holdL = (holdL - 0.018f).coerceAtLeast(levelL)
        }

        if (levelR >= holdR) {
            holdR = levelR
            holdFramesR = 18
        } else if (holdFramesR > 0) {
            holdFramesR--
        } else {
            holdR = (holdR - 0.018f).coerceAtLeast(levelR)
        }

        if (abs(levelL - prevL) > 0.002f || abs(levelR - prevR) > 0.002f || prevMuted) {
            invalidate()
        }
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
        rect.set(left - 2f * density, top - 1f * density, left + width + 2f * density, top + height + 1f * density)
        canvas.drawRoundRect(rect, 3f * density, 3f * density, bgPaint)

        val gap = 1.6f * density
        val segW = (width - gap * (segments - 1)) / segments
        val levelPos = fraction * segments
        val holdIdx = if (!isMutedState && holdFraction > 0.03f) {
            ((holdFraction * segments).toInt() - 1).coerceIn(0, segments - 1)
        } else {
            -1
        }
        val inactivePaint = if (isMutedState) offMutedPaint else offPaint
        val radius = 1.6f * density

        for (i in 0 until segments) {
            val sx = left + i * (segW + gap)
            rect.set(sx, top, sx + segW, top + height)

            if (isMutedState) {
                canvas.drawRoundRect(rect, radius, radius, inactivePaint)
                continue
            }

            val fill = (levelPos - i).coerceIn(0f, 1f)
            val isHold = (i == holdIdx)
            if (fill > 0.02f || isHold) {
                val baseColor = segColors[i]
                val alphaFactor = if (isHold && fill <= 0.02f) 0.92f else (0.30f + 0.70f * fill)
                val segAlpha = (255f * alphaFactor).toInt().coerceIn(0, 255)

                glowPaint.color = Color.argb((segAlpha * 0.25f).toInt(), Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                glowRect.set(rect.left - 0.8f * density, rect.top - 0.8f * density, rect.right + 0.8f * density, rect.bottom + 0.8f * density)
                canvas.drawRoundRect(glowRect, radius * 1.4f, radius * 1.4f, glowPaint)

                if (fill < 0.98f && !isHold) {
                    canvas.drawRoundRect(rect, radius, radius, inactivePaint)
                }

                segPaint.color = Color.argb(segAlpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                canvas.drawRoundRect(rect, radius, radius, segPaint)
            } else {
                canvas.drawRoundRect(rect, radius, radius, inactivePaint)
            }
        }
    }
}
