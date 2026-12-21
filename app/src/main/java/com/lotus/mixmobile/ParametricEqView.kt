package com.lotus.mixmobile

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Interactive visual parametric EQ curve view with draggable frequency/gain nodes.
 * Maps smoothly onto GLADMIX's live 3-band EQ (Low Shelf, Mid Bell, High Shelf) + HPF slope.
 */
class ParametricEqView(
    context: Context,
    private var hpfEnabled: Boolean = true,
    private var lowFreq: Float = 120f,
    private var lowDb: Float = 0f,
    private var midFreq: Float = 1200f,
    private var midDb: Float = 0f,
    private var highFreq: Float = 8000f,
    private var highDb: Float = 0f,
    private val onChanged: (lowDb: Float, midDb: Float, highDb: Float) -> Unit
) : View(context) {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0e1621") }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2d435a"); style = Paint.Style.STROKE; strokeWidth = 2f
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1e2e40"); style = Paint.Style.STROKE; strokeWidth = 1.2f
    }
    private val zeroLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#355270"); style = Paint.Style.STROKE; strokeWidth = 1.8f
        pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6f8da8"); textSize = 20f; textAlign = Paint.Align.CENTER
    }
    private val dbLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6f8da8"); textSize = 18f; textAlign = Paint.Align.RIGHT
    }
    private val curvePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#57c7ff"); style = Paint.Style.STROKE; strokeWidth = 4.2f
        strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val nodeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val nodeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val nodeRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2.6f
    }
    private val nodeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#08121c"); textSize = 20f; isFakeBoldText = true; textAlign = Paint.Align.CENTER
    }
    private val readoutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#d8effe"); textSize = 21f; isFakeBoldText = true; textAlign = Paint.Align.LEFT
    }

    private val curvePath = Path()
    private val fillPath = Path()
    private var activeNode = -1 // 0=LOW, 1=MID, 2=HIGH

    private val padL = 52f
    private val padR = 20f
    private val padT = 34f
    private val padB = 34f
    private val minFreq = 20f
    private val maxFreq = 20000f
    private val minDb = -15f
    private val maxDb = 15f

    private val nodeColors = intArrayOf(
        Color.parseColor("#38c9e0"), // LOW cyan
        Color.parseColor("#36c98e"), // MID emerald
        Color.parseColor("#f5c56b")  // HIGH amber
    )

    fun setBands(hpf: Boolean, lDb: Float, mDb: Float, hDb: Float) {
        hpfEnabled = hpf
        lowDb = lDb.coerceIn(-12f, 12f)
        midDb = mDb.coerceIn(-12f, 12f)
        highDb = hDb.coerceIn(-12f, 12f)
        invalidate()
    }

    private fun freqToX(freq: Float): Float {
        val w = (width - padL - padR).coerceAtLeast(1f)
        val norm = (log10(freq.coerceIn(minFreq, maxFreq)) - log10(minFreq)) / (log10(maxFreq) - log10(minFreq))
        return padL + norm * w
    }

    private fun xToFreq(x: Float): Float {
        val w = (width - padL - padR).coerceAtLeast(1f)
        val norm = ((x - padL) / w).coerceIn(0f, 1f)
        val expVal = log10(minFreq) + norm * (log10(maxFreq) - log10(minFreq))
        return 10f.pow(expVal)
    }

    private fun dbToY(db: Float): Float {
        val h = (height - padT - padB).coerceAtLeast(1f)
        val norm = (maxDb - db.coerceIn(minDb, maxDb)) / (maxDb - minDb)
        return padT + norm * h
    }

    private fun yToDb(y: Float): Float {
        val h = (height - padT - padB).coerceAtLeast(1f)
        val norm = ((y - padT) / h).coerceIn(0f, 1f)
        return (maxDb - norm * (maxDb - minDb)).coerceIn(-12f, 12f)
    }

    private fun responseDbAt(freq: Float): Float {
        val lf = ln(freq.coerceAtLeast(10f))
        // HPF 85Hz visual roll-off
        var total = 0f
        if (hpfEnabled && freq < 160f) {
            val ratio = (85f / freq.coerceAtLeast(15f))
            total -= (ratio * ratio * 2.2f).coerceAtMost(14.5f)
        }
        // Smooth low shelf curve
        val lowSlope = 1f / (1f + exp((lf - ln(lowFreq * 1.4f)) * 2.2f))
        total += lowDb * lowSlope
        // Mid bell peaking curve
        val midDist = (lf - ln(midFreq)) / 0.85f
        total += midDb * exp(-midDist * midDist)
        // Smooth high shelf curve
        val highSlope = 1f / (1f + exp((ln(highFreq * 0.65f) - lf) * 2.2f))
        total += highDb * highSlope
        return total.coerceIn(minDb, maxDb)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val wf = width.toFloat()
        val hf = height.toFloat()
        canvas.drawRoundRect(1f, 1f, wf - 1f, hf - 1f, 18f, 18f, bgPaint)
        canvas.drawRoundRect(1f, 1f, wf - 1f, hf - 1f, 18f, 18f, borderPaint)

        // Frequency grid lines
        val freqs = floatArrayOf(30f, 50f, 100f, 200f, 500f, 1000f, 2000f, 5000f, 10000f)
        val fLabels = arrayOf("30", "50", "100", "200", "500", "1k", "2k", "5k", "10k")
        freqs.forEachIndexed { idx, f ->
            val x = freqToX(f)
            canvas.drawLine(x, padT, x, hf - padB, gridPaint)
            canvas.drawText(fLabels[idx], x, hf - 10f, labelPaint)
        }

        // dB grid lines
        val dbs = floatArrayOf(-12f, -6f, 0f, 6f, 12f)
        dbs.forEach { d ->
            val y = dbToY(d)
            canvas.drawLine(padL, y, wf - padR, y, if (d == 0f) zeroLinePaint else gridPaint)
            val txt = if (d > 0f) "+${d.toInt()}" else "${d.toInt()}"
            canvas.drawText(txt, padL - 8f, y + 6f, dbLabelPaint)
        }

        // Build smooth EQ response curve
        val steps = 110
        val startX = padL
        val endX = wf - padR
        val zeroY = dbToY(0f)
        curvePath.reset()
        fillPath.reset()
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = startX + t * (endX - startX)
            val db = responseDbAt(xToFreq(x))
            val y = dbToY(db)
            if (i == 0) {
                curvePath.moveTo(x, y)
                fillPath.moveTo(x, zeroY)
                fillPath.lineTo(x, y)
            } else {
                curvePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(endX, zeroY)
        fillPath.close()

        fillPaint.shader = LinearGradient(
            0f, padT, 0f, hf - padB,
            intArrayOf(Color.argb(95, 56, 201, 224), Color.argb(18, 56, 201, 224), Color.argb(75, 54, 201, 142)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(curvePath, curvePaint)

        // Draw 3 interactive band nodes
        val nodeFreqs = floatArrayOf(lowFreq, midFreq, highFreq)
        val nodeDbs = floatArrayOf(lowDb, midDb, highDb)
        for (i in 0..2) {
            val nx = freqToX(nodeFreqs[i])
            val ny = dbToY(nodeDbs[i])
            val c = nodeColors[i]
            val r = if (activeNode == i) 22f else 17f
            nodeGlowPaint.color = Color.argb(if (activeNode == i) 120 else 65, Color.red(c), Color.green(c), Color.blue(c))
            canvas.drawCircle(nx, ny, r + 10f, nodeGlowPaint)
            nodeFillPaint.color = c
            canvas.drawCircle(nx, ny, r, nodeFillPaint)
            canvas.drawCircle(nx, ny, r, nodeRingPaint)
            canvas.drawText("${i + 1}", nx, ny + 7f, nodeTextPaint)
        }

        // Top readout
        val readout = "L ${fmtDb(lowDb)}  •  M ${fmtDb(midDb)}  •  H ${fmtDb(highDb)}" + if (hpfEnabled) "  •  HPF 85Hz" else ""
        canvas.drawText(readout, padL, 24f, readoutPaint)
    }

    private fun fmtDb(v: Float): String {
        val r = v.roundToInt()
        return if (r > 0) "+${r}dB" else "${r}dB"
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                val xs = floatArrayOf(freqToX(lowFreq), freqToX(midFreq), freqToX(highFreq))
                val ys = floatArrayOf(dbToY(lowDb), dbToY(midDb), dbToY(highDb))
                var best = -1
                var bestDist = 72f
                for (i in 0..2) {
                    val d = abs(x - xs[i]) + abs(y - ys[i])
                    if (d < bestDist) {
                        bestDist = d
                        best = i
                    }
                }
                if (best != -1) {
                    activeNode = best
                    parent?.requestDisallowInterceptTouchEvent(true)
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (activeNode != -1) {
                    val newDb = yToDb(y)
                    val newFreq = xToFreq(x)
                    when (activeNode) {
                        0 -> { lowDb = newDb; lowFreq = newFreq.coerceIn(55f, 380f) }
                        1 -> { midDb = newDb; midFreq = newFreq.coerceIn(320f, 3800f) }
                        2 -> { highDb = newDb; highFreq = newFreq.coerceIn(2200f, 14000f) }
                    }
                    onChanged(lowDb, midDb, highDb)
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (activeNode != -1) {
                    activeNode = -1
                    parent?.requestDisallowInterceptTouchEvent(false)
                    invalidate()
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }
}
