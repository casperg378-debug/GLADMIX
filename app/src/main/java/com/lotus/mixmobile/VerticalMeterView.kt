package com.lotus.mixmobile

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.abs
import kotlin.math.log10

/**
 * Modern continuous OLED plasma-bar vertical peak meter:
 * - Sleek rounded capsule track (no stiff boxy LED blocks)
 * - Smooth vertical gradient (teal-cyan -> emerald-mint -> amber -> coral-red)
 * - Soft ambient glow halo, bright crest tip, and gliding peak-hold hairline
 * - Subtle translucent micro-scale lines for studio readability
 */
class VerticalMeterView(context: Context) : View(context) {
    private var displayLevel = 0f
    private var holdLevel = 0f
    private var holdFrames = 0
    private var isMutedState = false

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#080e16")
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#1c2b3c")
    }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val crestPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val holdPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(36, 10, 16, 24)
    }
    private val mutedLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(55, 100, 116, 139)
    }

    private val trackRect = RectF()
    private val fillRect = RectF()
    private val glowRect = RectF()
    private var barShader: LinearGradient? = null
    private var lastShaderH = -1f

    private fun colorAt(t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        return when {
            k < 0.48f -> lerpColor(Color.parseColor("#0ea5e9"), Color.parseColor("#10d9a0"), k / 0.48f)
            k < 0.78f -> lerpColor(Color.parseColor("#10d9a0"), Color.parseColor("#fbbf24"), (k - 0.48f) / 0.30f)
            else -> lerpColor(Color.parseColor("#fbbf24"), Color.parseColor("#f43f5e"), (k - 0.78f) / 0.22f)
        }
    }

    private fun lerpColor(c1: Int, c2: Int, f: Float): Int {
        val k = f.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).toInt(),
            (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).toInt(),
            (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).toInt()
        )
    }

    fun updateLevel(linear: Float, muted: Boolean = false) {
        val prevLevel = displayLevel
        val prevHold = holdLevel
        val prevMuted = isMutedState
        isMutedState = muted

        if (muted) {
            displayLevel = 0f
            holdLevel = 0f
            holdFrames = 0
            if (prevLevel > 0.001f || prevHold > 0.001f || !prevMuted) invalidate()
            return
        }

        val target = if (linear <= 1e-4f) 0f else {
            val db = (20.0 * log10(linear.toDouble())).toFloat()
            ((db + 54f) / 54f).coerceIn(0f, 1f)
        }

        // Silky studio ballistics (fast attack, smooth glide decay)
        displayLevel = if (target >= displayLevel) {
            displayLevel + (target - displayLevel) * 0.68f
        } else {
            displayLevel * 0.86f + target * 0.14f
        }
        if (displayLevel < 0.005f && target == 0f) displayLevel = 0f

        if (displayLevel >= holdLevel) {
            holdLevel = displayLevel
            holdFrames = 20
        } else if (holdFrames > 0) {
            holdFrames--
        } else {
            holdLevel = (holdLevel - 0.015f).coerceAtLeast(displayLevel)
            if (holdLevel < 0.008f) holdLevel = 0f
        }

        if (abs(displayLevel - prevLevel) > 0.0018f || abs(holdLevel - prevHold) > 0.0018f || prevMuted) {
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 2f || h <= 2f) return
        val density = resources.displayMetrics.density

        val padX = (w * 0.14f).coerceAtLeast(1.2f * density)
        val padY = 2f * density
        val radius = ((w - padX * 2f) * 0.45f).coerceAtLeast(2.5f * density)

        trackRect.set(padX, padY, w - padX, h - padY)
        canvas.drawRoundRect(trackRect, radius, radius, bgPaint)
        borderPaint.strokeWidth = 0.9f * density
        canvas.drawRoundRect(trackRect, radius, radius, borderPaint)

        if (isMutedState) {
            // Subtle dim center rail when muted
            val cx = w * 0.5f
            mutedLinePaint.strokeWidth = 1.2f * density
            canvas.drawLine(cx, padY + 6f * density, cx, h - padY - 6f * density, mutedLinePaint)
            return
        }

        val innerPad = 1.4f * density
        val barLeft = trackRect.left + innerPad
        val barRight = trackRect.right - innerPad
        val barBottom = trackRect.bottom - innerPad
        val barTopLimit = trackRect.top + innerPad
        val usableH = (barBottom - barTopLimit).coerceAtLeast(4f)
        val barR = ((barRight - barLeft) * 0.48f).coerceAtLeast(1.8f * density)

        if (barShader == null || abs(h - lastShaderH) > 1f) {
            lastShaderH = h
            barShader = LinearGradient(
                0f, barBottom, 0f, barTopLimit,
                intArrayOf(
                    Color.parseColor("#0284c7"),
                    Color.parseColor("#0ea5e9"),
                    Color.parseColor("#10d9a0"),
                    Color.parseColor("#fbbf24"),
                    Color.parseColor("#f43f5e")
                ),
                floatArrayOf(0f, 0.25f, 0.55f, 0.80f, 1f),
                Shader.TileMode.CLAMP
            )
            barPaint.shader = barShader
        }

        if (displayLevel > 0.004f) {
            val fillTop = barBottom - displayLevel * usableH
            val topCol = colorAt(displayLevel)

            // Soft outer plasma glow halo
            glowPaint.color = Color.argb(64, Color.red(topCol), Color.green(topCol), Color.blue(topCol))
            val gp = 1.8f * density
            glowRect.set(barLeft - gp, fillTop - gp * 0.5f, barRight + gp, barBottom + gp * 0.2f)
            canvas.drawRoundRect(glowRect, barR + gp, barR + gp, glowPaint)

            // Continuous luminous gradient bar
            fillRect.set(barLeft, fillTop, barRight, barBottom)
            canvas.drawRoundRect(fillRect, barR, barR, barPaint)

            // Bright crisp crest tip at the live top
            val crestH = (2.2f * density).coerceAtMost(barBottom - fillTop)
            crestPaint.color = Color.argb(215, 255, 255, 255)
            glowRect.set(barLeft + 0.6f * density, fillTop, barRight - 0.6f * density, fillTop + crestH)
            canvas.drawRoundRect(glowRect, barR, barR, crestPaint)
        }

        // Ultra-subtle translucent micro-scale lines (keeps OLED look clean & readable)
        gridPaint.strokeWidth = 0.8f * density
        val ticks = 12
        for (i in 1 until ticks) {
            val y = barBottom - (i.toFloat() / ticks) * usableH
            canvas.drawLine(barLeft, y, barRight, y, gridPaint)
        }

        // Gliding peak-hold glowing hairline marker
        if (holdLevel > 0.03f) {
            val holdY = (barBottom - holdLevel * usableH).coerceIn(barTopLimit, barBottom - 2f * density)
            val holdCol = colorAt(holdLevel)
            holdPaint.color = Color.argb(95, Color.red(holdCol), Color.green(holdCol), Color.blue(holdCol))
            glowRect.set(barLeft - 1.2f * density, holdY - 1.6f * density, barRight + 1.2f * density, holdY + 2.4f * density)
            canvas.drawRoundRect(glowRect, barR, barR, holdPaint)

            holdPaint.color = holdCol
            glowRect.set(barLeft, holdY, barRight, holdY + 1.8f * density)
            canvas.drawRoundRect(glowRect, barR, barR, holdPaint)
        }
    }
}
