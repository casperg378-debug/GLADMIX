package com.lotus.mixmobile

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.abs
import kotlin.math.log10

/**
 * Modern high-resolution vertical LED peak meter with smooth ballistics,
 * continuous color gradient, soft glow, peak-hold marker, and clean mute state.
 */
class VerticalMeterView(context: Context) : View(context) {
    private var displayLevel = 0f
    private var holdLevel = 0f
    private var holdFrames = 0
    private var isMutedState = false
    private val segments = 28

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0a1017")
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = Color.parseColor("#1e2d3d")
    }
    private val offPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#141f2b")
    }
    private val offMutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#111820")
    }
    private val segPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(46, 255, 255, 255)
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

    /**
     * Updates meter level with optional mute lock.
     * When muted is true, the meter immediately stops and clears peak hold with zero flicker.
     */
    fun updateLevel(linear: Float, muted: Boolean = false) {
        val prevLevel = displayLevel
        val prevHold = holdLevel
        val prevMuted = isMutedState
        isMutedState = muted

        if (muted) {
            displayLevel = 0f
            holdLevel = 0f
            holdFrames = 0
            if (prevLevel > 0.001f || prevHold > 0.001f || !prevMuted) {
                invalidate()
            }
            return
        }

        val target = if (linear <= 1e-4f) {
            0f
        } else {
            val db = (20.0 * log10(linear.toDouble())).toFloat()
            ((db + 54f) / 54f).coerceIn(0f, 1f)
        }

        // Smooth attack / silky exponential decay (prevents harsh jittering/blinking)
        displayLevel = if (target >= displayLevel) {
            displayLevel + (target - displayLevel) * 0.62f
        } else {
            displayLevel * 0.82f + target * 0.18f
        }
        if (displayLevel < 0.006f && target == 0f) displayLevel = 0f

        // Peak hold with pause before smooth release
        if (displayLevel >= holdLevel) {
            holdLevel = displayLevel
            holdFrames = 18
        } else if (holdFrames > 0) {
            holdFrames--
        } else {
            holdLevel = (holdLevel - 0.018f).coerceAtLeast(displayLevel)
            if (holdLevel < 0.01f) holdLevel = 0f
        }

        if (abs(displayLevel - prevLevel) > 0.002f || abs(holdLevel - prevHold) > 0.002f || prevMuted) {
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 2f || h <= 2f) return
        val density = resources.displayMetrics.density

        val trackRadius = 4f * density
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, trackRadius, trackRadius, bgPaint)
        borderPaint.strokeWidth = 0.8f * density
        rect.set(0.5f, 0.5f, w - 0.5f, h - 0.5f)
        canvas.drawRoundRect(rect, trackRadius, trackRadius, borderPaint)

        val padX = 2.2f * density
        val padY = 2.5f * density
        val gap = 1.6f * density
        val usableH = (h - padY * 2f - gap * (segments - 1)).coerceAtLeast(1f)
        val segH = usableH / segments
        val segRadius = 1.6f * density

        val levelPos = displayLevel * segments
        val holdIdx = if (!isMutedState && holdLevel > 0.03f) {
            ((holdLevel * segments).toInt() - 1).coerceIn(0, segments - 1)
        } else {
            -1
        }
        val inactivePaint = if (isMutedState) offMutedPaint else offPaint

        for (i in 0 until segments) {
            val top = h - padY - (i + 1) * segH - i * gap
            rect.set(padX, top, w - padX, top + segH)

            if (isMutedState) {
                canvas.drawRoundRect(rect, segRadius, segRadius, inactivePaint)
                continue
            }

            val fill = (levelPos - i).coerceIn(0f, 1f)
            val isHold = (i == holdIdx)

            if (fill > 0.02f || isHold) {
                val baseColor = segColors[i]
                val alphaFactor = if (isHold && fill <= 0.02f) 0.92f else (0.30f + 0.70f * fill)
                val segAlpha = (255f * alphaFactor).toInt().coerceIn(0, 255)

                // Soft translucent halo behind lit segment
                glowPaint.color = Color.argb((segAlpha * 0.28f).toInt(), Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                val gPad = 1.0f * density
                glowRect.set(rect.left - gPad, rect.top - gPad * 0.5f, rect.right + gPad, rect.bottom + gPad * 0.5f)
                canvas.drawRoundRect(glowRect, segRadius * 1.4f, segRadius * 1.4f, glowPaint)

                // Unlit base so partial top segments blend smoothly
                if (fill < 0.98f && !isHold) {
                    canvas.drawRoundRect(rect, segRadius, segRadius, inactivePaint)
                }

                // Active LED bar
                segPaint.color = Color.argb(segAlpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
                canvas.drawRoundRect(rect, segRadius, segRadius, segPaint)

                // Subtle glossy center highlight on bright segments
                if (fill > 0.6f || isHold) {
                    val hiH = (segH * 0.35f).coerceAtLeast(1f)
                    glowRect.set(rect.left + 0.8f * density, rect.top, rect.right - 0.8f * density, rect.top + hiH)
                    canvas.drawRoundRect(glowRect, segRadius, segRadius, highlightPaint)
                }
            } else {
                canvas.drawRoundRect(rect, segRadius, segRadius, inactivePaint)
            }
        }
    }
}
