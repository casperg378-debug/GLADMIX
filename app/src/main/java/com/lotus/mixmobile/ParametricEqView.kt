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
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Interactive 7-Band Visual Pro Parametric EQ.
 * - Renders the EXACT RBJ biquad magnitude response (matching native C++ and Kotlin DSP identically!).
 * - Shows subtle individual band curves for the selected node.
 * - Supports real-time 7-band RTA spectrum bars behind the curve.
 * - Supports drag-to-adjust Freq & Gain, plus tap selection to adjust Q in the dialog toolbar.
 */
class ParametricEqView(
    context: Context,
    private var hpfEnabled: Boolean = false,
    private var hpfFreq: Float = 85f,
    private var subFreq: Float = 60f,
    private var subDb: Float = 0f,
    private var lowFreq: Float = 140f,
    private var lowDb: Float = 0f,
    private var lowMidFreq: Float = 380f,
    private var lowMidDb: Float = 0f,
    private var midFreq: Float = 1000f,
    private var midDb: Float = 0f,
    private var upperMidFreq: Float = 2400f,
    private var upperMidDb: Float = 0f,
    private var presFreq: Float = 4500f,
    private var presDb: Float = 0f,
    private var highFreq: Float = 10000f,
    private var highDb: Float = 0f,
    private val qs: FloatArray = floatArrayOf(0.707f, 1.1f, 1.35f, 1.1f, 1.3f, 1.25f, 0.707f),
    private val onBandSelected: ((index: Int, freq: Float, gainDb: Float, q: Float) -> Unit)? = null,
    private val onChanged: (gains: FloatArray, freqs: FloatArray) -> Unit
) : View(context) {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0c141e") }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2d435a"); style = Paint.Style.STROKE; strokeWidth = 2f
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1a293a"); style = Paint.Style.STROKE; strokeWidth = 1.2f
    }
    private val zeroLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#355270"); style = Paint.Style.STROKE; strokeWidth = 1.8f
        pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6f8da8"); textSize = 18f; textAlign = Paint.Align.CENTER
    }
    private val dbLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6f8da8"); textSize = 17f; textAlign = Paint.Align.RIGHT
    }
    private val curvePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#57c7ff"); style = Paint.Style.STROKE; strokeWidth = 4.2f
        strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val singleBandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2.4f
        pathEffect = DashPathEffect(floatArrayOf(6f, 5f), 0f)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val nodeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val nodeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val nodeRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2.4f
    }
    private val nodeNameBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(210, 17, 23, 33)
    }
    private val nodeNameTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(218, 228, 240)
        textSize = 20f
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private val nodeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#08121c"); textSize = 17f; isFakeBoldText = true; textAlign = Paint.Align.CENTER
    }
    private val readoutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#d8effe"); textSize = 18.5f; isFakeBoldText = true; textAlign = Paint.Align.LEFT
    }
    private val rtaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rtaBars = FloatArray(7)

    // Real RBJ biquad evaluators for exact graph accuracy
    private val evalSr = 48000f
    private val evalHpf = BiquadFilter()
    private val evalBands = Array(7) { BiquadFilter() }
    private var coeffsDirty = true

    private val curvePath = Path()
    private val bandPath = Path()
    private val fillPath = Path()
    private var activeNode = -1
    var selectedNode = -1
        private set

    private val padL = 48f
    private val padR = 18f
    private val padT = 34f
    private val padB = 34f
    private val minFreq = 20f
    private val maxFreq = 20000f
    private val minDb = -15f
    private val maxDb = 15f

    private val bandCount = 7
    private val nodeColors = intArrayOf(
        Color.parseColor("#22d3ee"), // 1 SUB cyan
        Color.parseColor("#38bdf8"), // 2 LOW sky
        Color.parseColor("#60a5fa"), // 3 L-MID blue
        Color.parseColor("#36c98e"), // 4 MID emerald
        Color.parseColor("#84cc16"), // 5 U-MID lime
        Color.parseColor("#f59e0b"), // 6 PRES amber
        Color.parseColor("#a78bfa")  // 7 AIR violet
    )
    private val bandNames = arrayOf("SUB", "LOW", "L-MID", "MID", "U-MID", "PRES", "AIR")
    private val bandFreqMin = floatArrayOf(30f, 70f, 180f, 500f, 1200f, 2400f, 5500f)
    private val bandFreqMax = floatArrayOf(160f, 320f, 800f, 2200f, 4500f, 8500f, 16500f)

    fun getBandName(i: Int): String = bandNames.getOrElse(i) { "BAND" }
    fun getBandQ(i: Int): Float = qs.getOrElse(i) { 1.0f }

    fun setRtaLevels(levels: FloatArray) {
        if (levels.size >= 7) {
            for (i in 0..6) rtaBars[i] = levels[i].coerceIn(0f, 1f)
            invalidate()
        }
    }

    fun setParams(
        hpfOn: Boolean,
        hpfF: Float,
        gains: FloatArray,
        freqs: FloatArray? = null,
        bandQs: FloatArray? = null
    ) {
        hpfEnabled = hpfOn
        hpfFreq = hpfF
        if (gains.size >= 7) {
            subDb = gains[0].coerceIn(minDb, maxDb)
            lowDb = gains[1].coerceIn(minDb, maxDb)
            lowMidDb = gains[2].coerceIn(minDb, maxDb)
            midDb = gains[3].coerceIn(minDb, maxDb)
            upperMidDb = gains[4].coerceIn(minDb, maxDb)
            presDb = gains[5].coerceIn(minDb, maxDb)
            highDb = gains[6].coerceIn(minDb, maxDb)
        }
        if (freqs != null && freqs.size >= 7) {
            subFreq = freqs[0].coerceIn(bandFreqMin[0], bandFreqMax[0])
            lowFreq = freqs[1].coerceIn(bandFreqMin[1], bandFreqMax[1])
            lowMidFreq = freqs[2].coerceIn(bandFreqMin[2], bandFreqMax[2])
            midFreq = freqs[3].coerceIn(bandFreqMin[3], bandFreqMax[3])
            upperMidFreq = freqs[4].coerceIn(bandFreqMin[4], bandFreqMax[4])
            presFreq = freqs[5].coerceIn(bandFreqMin[5], bandFreqMax[5])
            highFreq = freqs[6].coerceIn(bandFreqMin[6], bandFreqMax[6])
        }
        if (bandQs != null && bandQs.size >= 7) {
            for (i in 0..6) qs[i] = bandQs[i].coerceIn(0.4f, 5.0f)
        }
        coeffsDirty = true
        invalidate()
    }

    fun setBandQ(i: Int, q: Float) {
        if (i in 0..6) {
            qs[i] = q.coerceIn(0.4f, if (i == 0 || i == 6) 1.8f else 5.0f)
            coeffsDirty = true
            invalidate()
        }
    }

    private fun rebuildEvalFilters() {
        evalHpf.setHighPass(evalSr, hpfFreq.coerceIn(40f, 220f), 0.707f)
        evalBands[0].setLowShelf(evalSr, subFreq, subDb, qs[0])
        evalBands[1].setPeaking(evalSr, lowFreq, lowDb, qs[1])
        evalBands[2].setPeaking(evalSr, lowMidFreq, lowMidDb, qs[2])
        evalBands[3].setPeaking(evalSr, midFreq, midDb, qs[3])
        evalBands[4].setPeaking(evalSr, upperMidFreq, upperMidDb, qs[4])
        evalBands[5].setPeaking(evalSr, presFreq, presDb, qs[5])
        evalBands[6].setHighShelf(evalSr, highFreq, highDb, qs[6])
        coeffsDirty = false
    }

    private fun getFreq(i: Int): Float = when (i) {
        0 -> subFreq; 1 -> lowFreq; 2 -> lowMidFreq; 3 -> midFreq
        4 -> upperMidFreq; 5 -> presFreq; else -> highFreq
    }

    private fun getDb(i: Int): Float = when (i) {
        0 -> subDb; 1 -> lowDb; 2 -> lowMidDb; 3 -> midDb
        4 -> upperMidDb; 5 -> presDb; else -> highDb
    }

    private fun setNode(i: Int, f: Float, d: Float) {
        val cf = f.coerceIn(bandFreqMin[i], bandFreqMax[i])
        val cd = d.coerceIn(minDb, maxDb)
        when (i) {
            0 -> { subFreq = cf; subDb = cd }
            1 -> { lowFreq = cf; lowDb = cd }
            2 -> { lowMidFreq = cf; lowMidDb = cd }
            3 -> { midFreq = cf; midDb = cd }
            4 -> { upperMidFreq = cf; upperMidDb = cd }
            5 -> { presFreq = cf; presDb = cd }
            else -> { highFreq = cf; highDb = cd }
        }
        coeffsDirty = true
    }

    private fun freqToX(freq: Float, w: Float): Float {
        val t = (ln(freq.coerceIn(minFreq, maxFreq) / minFreq) / ln(maxFreq / minFreq))
        return padL + t * (w - padL - padR)
    }

    private fun xToFreq(x: Float, w: Float): Float {
        val t = ((x - padL) / (w - padL - padR)).coerceIn(0f, 1f)
        return minFreq * (maxFreq / minFreq).pow(t)
    }

    private fun dbToY(db: Float, h: Float): Float {
        val t = (maxDb - db.coerceIn(minDb, maxDb)) / (maxDb - minDb)
        return padT + t * (h - padT - padB)
    }

    private fun yToDb(y: Float, h: Float): Float {
        val t = ((y - padT) / (h - padT - padB)).coerceIn(0f, 1f)
        return maxDb - t * (maxDb - minDb)
    }

    private fun evalResponseDb(f: Float): Float {
        var total = 0f
        for (i in 0..6) total += evalBands[i].getMagnitudeDb(f, evalSr)
        if (hpfEnabled) total += evalHpf.getMagnitudeDb(f, evalSr).coerceAtLeast(-24f)
        return total.coerceIn(-18f, 18f)
    }

    private fun formatFreq(f: Float): String =
        if (f >= 1000f) String.format("%.1fk", f / 1000f) else "${f.roundToInt()}Hz"

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 80f || h < 80f) return
        if (coeffsDirty) rebuildEvalFilters()

        canvas.drawRoundRect(0f, 0f, w, h, 14f, 14f, bgPaint)
        canvas.drawRoundRect(1f, 1f, w - 1f, h - 1f, 14f, 14f, borderPaint)

        // Vertical logarithmic frequency grid
        val freqs = floatArrayOf(50f, 100f, 200f, 500f, 1000f, 2000f, 5000f, 10000f)
        val fLabels = arrayOf("50", "100", "200", "500", "1k", "2k", "5k", "10k")
        freqs.forEachIndexed { idx, f ->
            val x = freqToX(f, w)
            canvas.drawLine(x, padT, x, h - padB, gridPaint)
            canvas.drawText(fLabels[idx], x, h - 10f, labelPaint)
        }

        // Horizontal dB grid
        val dbs = floatArrayOf(-12f, -6f, 0f, 6f, 12f)
        dbs.forEach { d ->
            val y = dbToY(d, h)
            canvas.drawLine(padL, y, w - padR, y, if (d == 0f) zeroLinePaint else gridPaint)
            val txt = if (d > 0f) "+${d.toInt()}" else "${d.toInt()}"
            canvas.drawText(txt, padL - 8f, y + 6f, dbLabelPaint)
        }

        // Header readout
        val focusIdx = if (activeNode in 0 until bandCount) activeNode else selectedNode
        val rTxt = if (focusIdx in 0 until bandCount) {
            val d = getDb(focusIdx)
            val sign = if (d > 0f) "+" else ""
            "${focusIdx + 1}:${bandNames[focusIdx]}  ${formatFreq(getFreq(focusIdx))}  $sign${String.format("%.1f", d)} dB  Q=${String.format("%.2f", qs[focusIdx])}"
        } else {
            val hpfTxt = if (hpfEnabled) "HPF ${hpfFreq.toInt()}Hz ON" else "HPF OFF"
            "7-Band RBJ EQ  •  $hpfTxt  •  Geser titik 1–7"
        }
        canvas.drawText(rTxt, padL, 23f, readoutPaint)

        // Live real 7-band RTA spectrum bars
        val chartH = h - padT - padB
        for (i in 0 until bandCount) {
            val lvl = rtaBars[i]
            if (lvl > 0.015f) {
                val cx = freqToX(getFreq(i), w)
                val barW = ((w - padL - padR) / 14f).coerceIn(14f, 44f)
                val barTop = (h - padB) - (lvl * chartH * 0.85f)
                val c = nodeColors[i]
                rtaPaint.color = Color.argb((42 + (lvl * 72f).toInt()).coerceIn(0, 120), Color.red(c), Color.green(c), Color.blue(c))
                canvas.drawRoundRect(cx - barW * 0.5f, barTop, cx + barW * 0.5f, h - padB, 6f, 6f, rtaPaint)
            }
        }

        // Subtle dashed single-band response preview for selected node
        val steps = 116
        if (focusIdx in 0 until bandCount && abs(getDb(focusIdx)) > 0.1f) {
            val bc = nodeColors[focusIdx]
            singleBandPaint.color = Color.argb(165, Color.red(bc), Color.green(bc), Color.blue(bc))
            bandPath.reset()
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                val x = padL + t * (w - padL - padR)
                val f = minFreq * (maxFreq / minFreq).pow(t)
                val y = dbToY(evalBands[focusIdx].getMagnitudeDb(f, evalSr).coerceIn(-18f, 18f), h)
                if (i == 0) bandPath.moveTo(x, y) else bandPath.lineTo(x, y)
            }
            canvas.drawPath(bandPath, singleBandPaint)
        }

        // Total exact RBJ filled EQ curve
        val zeroY = dbToY(0f, h)
        curvePath.reset()
        fillPath.reset()
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = padL + t * (w - padL - padR)
            val f = minFreq * (maxFreq / minFreq).pow(t)
            val y = dbToY(evalResponseDb(f), h)
            if (i == 0) {
                curvePath.moveTo(x, y)
                fillPath.moveTo(x, zeroY)
                fillPath.lineTo(x, y)
            } else {
                curvePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w - padR, zeroY)
        fillPath.close()

        fillPaint.shader = LinearGradient(
            0f, padT, 0f, h - padB,
            intArrayOf(Color.argb(95, 56, 201, 224), Color.argb(18, 56, 201, 224), Color.argb(72, 167, 139, 250)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(curvePath, curvePaint)

        // Draw 7 draggable nodes
        for (i in 0 until bandCount) {
            val nx = freqToX(getFreq(i), w)
            val ny = dbToY(getDb(i), h)
            val col = nodeColors[i]
            val isHi = (i == activeNode || i == selectedNode)
            val r = if (i == activeNode) 20f else if (isHi) 17.5f else 15f
            nodeGlowPaint.color = Color.argb(if (isHi) 120 else 60, Color.red(col), Color.green(col), Color.blue(col))
            canvas.drawCircle(nx, ny, r + 9f, nodeGlowPaint)
            nodeFillPaint.color = col
            canvas.drawCircle(nx, ny, r, nodeFillPaint)
            canvas.drawCircle(nx, ny, r, nodeRingPaint)
            canvas.drawText("${i + 1}", nx, ny + 6f, nodeTextPaint)
            // Crisp band name badge (SUB, LOW, L-MID, MID, U-MID, PRES, AIR)
            val bName = bandNames.getOrElse(i) { "" }
            if (bName.isNotEmpty()) {
                val tw = nodeNameTextPaint.measureText(bName)
                val pw = tw + 14f
                val ph = 24f
                val placeBelow = (ny - r - ph - 8f < padT + 20f)
                val by = if (placeBelow) ny + r + 8f else ny - r - ph - 8f
                val bx = (nx - pw * 0.5f).coerceIn(padL + 2f, w - padR - pw - 2f)
                canvas.drawRoundRect(bx, by, bx + pw, by + ph, 7f, 7f, nodeNameBgPaint)
                nodeNameTextPaint.color = if (isHi) col else Color.rgb(214, 224, 236)
                canvas.drawText(bName, bx + pw * 0.5f, by + 17f, nodeNameTextPaint)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val w = width.toFloat()
        val h = height.toFloat()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                var bestIdx = -1
                var bestDist = Float.MAX_VALUE
                for (i in 0 until bandCount) {
                    val dx = event.x - freqToX(getFreq(i), w)
                    val dy = event.y - dbToY(getDb(i), h)
                    val dist = sqrt(dx * dx + dy * dy)
                    if (dist < bestDist) {
                        bestDist = dist
                        bestIdx = i
                    }
                }
                if (bestIdx >= 0 && bestDist <= 72f) {
                    activeNode = bestIdx
                    selectedNode = bestIdx
                    onBandSelected?.invoke(bestIdx, getFreq(bestIdx), getDb(bestIdx), qs[bestIdx])
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (activeNode in 0 until bandCount) {
                    val nf = xToFreq(event.x, w)
                    val nd = yToDb(event.y, h)
                    setNode(activeNode, nf, nd)
                    onBandSelected?.invoke(activeNode, getFreq(activeNode), getDb(activeNode), qs[activeNode])
                    onChanged(
                        floatArrayOf(subDb, lowDb, lowMidDb, midDb, upperMidDb, presDb, highDb),
                        floatArrayOf(subFreq, lowFreq, lowMidFreq, midFreq, upperMidFreq, presFreq, highFreq)
                    )
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (activeNode >= 0) {
                    activeNode = -1
                    invalidate()
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }
}
