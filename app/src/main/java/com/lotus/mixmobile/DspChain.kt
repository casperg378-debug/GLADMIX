package com.lotus.mixmobile

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Second-order IIR biquad filter (RBJ Audio EQ Cookbook).
 * Thread-safe coefficient updates via volatile fields; zero allocations in process().
 */
class BiquadFilter {
    @Volatile private var b0 = 1.0f
    @Volatile private var b1 = 0.0f
    @Volatile private var b2 = 0.0f
    @Volatile private var a1 = 0.0f
    @Volatile private var a2 = 0.0f

    private var z1 = 0.0f
    private var z2 = 0.0f

    fun reset() {
        z1 = 0.0f
        z2 = 0.0f
    }

    fun setHighPass(sampleRate: Float, freqHz: Float, q: Float = 0.707f) {
        val omega = 2.0 * PI * freqHz.coerceIn(20f, sampleRate * 0.45f) / sampleRate
        val sn = sin(omega)
        val cs = cos(omega)
        val alpha = sn / (2.0 * q)
        val a0 = 1.0 + alpha
        b0 = ((1.0 + cs) * 0.5 / a0).toFloat()
        b1 = (-(1.0 + cs) / a0).toFloat()
        b2 = ((1.0 + cs) * 0.5 / a0).toFloat()
        a1 = (-2.0 * cs / a0).toFloat()
        a2 = ((1.0 - alpha) / a0).toFloat()
    }

    fun setLowShelf(sampleRate: Float, freqHz: Float, gainDb: Float, slope: Float = 0.707f) {
        val a = 10.0.pow(gainDb.coerceIn(-15f, 15f) / 40.0)
        val omega = 2.0 * PI * freqHz.coerceIn(30f, sampleRate * 0.45f) / sampleRate
        val sn = sin(omega)
        val cs = cos(omega)
        val alpha = sn / 2.0 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
        val a0 = (a + 1.0) + (a - 1.0) * cs + twoSqrtAAlpha
        b0 = (a * ((a + 1.0) - (a - 1.0) * cs + twoSqrtAAlpha) / a0).toFloat()
        b1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * cs) / a0).toFloat()
        b2 = (a * ((a + 1.0) - (a - 1.0) * cs - twoSqrtAAlpha) / a0).toFloat()
        a1 = (-2.0 * ((a - 1.0) + (a + 1.0) * cs) / a0).toFloat()
        a2 = (((a + 1.0) + (a - 1.0) * cs - twoSqrtAAlpha) / a0).toFloat()
    }

    fun setHighShelf(sampleRate: Float, freqHz: Float, gainDb: Float, slope: Float = 0.707f) {
        val a = 10.0.pow(gainDb.coerceIn(-15f, 15f) / 40.0)
        val omega = 2.0 * PI * freqHz.coerceIn(1000f, sampleRate * 0.45f) / sampleRate
        val sn = sin(omega)
        val cs = cos(omega)
        val alpha = sn / 2.0 * sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
        val a0 = (a + 1.0) - (a - 1.0) * cs + twoSqrtAAlpha
        b0 = (a * ((a + 1.0) + (a - 1.0) * cs + twoSqrtAAlpha) / a0).toFloat()
        b1 = (-2.0 * a * ((a - 1.0) + (a + 1.0) * cs) / a0).toFloat()
        b2 = (a * ((a + 1.0) + (a - 1.0) * cs - twoSqrtAAlpha) / a0).toFloat()
        a1 = (2.0 * ((a - 1.0) - (a + 1.0) * cs) / a0).toFloat()
        a2 = (((a + 1.0) - (a - 1.0) * cs - twoSqrtAAlpha) / a0).toFloat()
    }

    fun setPeaking(sampleRate: Float, freqHz: Float, gainDb: Float, q: Float = 1.0f) {
        val a = 10.0.pow(gainDb.coerceIn(-15f, 15f) / 40.0)
        val omega = 2.0 * PI * freqHz.coerceIn(80f, sampleRate * 0.45f) / sampleRate
        val sn = sin(omega)
        val cs = cos(omega)
        val alpha = sn / (2.0 * q)
        val a0 = 1.0 + alpha / a
        b0 = ((1.0 + alpha * a) / a0).toFloat()
        b1 = (-2.0 * cs / a0).toFloat()
        b2 = ((1.0 - alpha * a) / a0).toFloat()
        a1 = (-2.0 * cs / a0).toFloat()
        a2 = ((1.0 - alpha / a) / a0).toFloat()
    }

    fun process(input: Float): Float {
        val out = b0 * input + z1
        z1 = b1 * input - a1 * out + z2
        z2 = b2 * input - a2 * out
        return out
    }
}

/**
 * Envelope-smoothed noise gate to eliminate harsh clicks.
 */
class SmoothNoiseGate(private val sampleRate: Float) {
    private var env = 0.0f
    private var gateGain = 1.0f
    @Volatile var isClosed: Boolean = false
        private set
    private val attackCoeff = exp(-1.0 / (0.002 * sampleRate)).toFloat()
    private val releaseCoeff = exp(-1.0 / (0.080 * sampleRate)).toFloat()

    fun reset() {
        env = 0.0f
        gateGain = 1.0f
        isClosed = false
    }

    fun process(input: Float, thresholdLinear: Float): Float {
        if (thresholdLinear <= 0.0001f) {
            isClosed = false
            return input
        }
        val level = abs(input)
        env = if (level > env) {
            attackCoeff * env + (1f - attackCoeff) * level
        } else {
            releaseCoeff * env + (1f - releaseCoeff) * level
        }
        val open = env >= thresholdLinear
        isClosed = !open
        val target = if (open) 1.0f else 0.02f
        val coeff = if (target > gateGain) attackCoeff else releaseCoeff
        gateGain = coeff * gateGain + (1f - coeff) * target
        return input * gateGain
    }
}

/**
 * Feed-forward vocal compressor with attack/release smoothing and GR readout.
 */
class VocalCompressor(private val sampleRate: Float) {
    private var env = 0.0f
    @Volatile var lastGainReductionDb: Float = 0.0f
        private set

    fun reset() {
        env = 0.0f
        lastGainReductionDb = 0.0f
    }

    fun process(
        input: Float,
        thresholdDb: Float,
        ratio: Float,
        attackMs: Float = 8f,
        releaseMs: Float = 120f,
        makeupDb: Float = 0f
    ): Float {
        if (ratio <= 1.01f) {
            lastGainReductionDb = 0.0f
            return input * dbToLinear(makeupDb)
        }
        val level = abs(input)
        val attackCoeff = exp(-1.0 / (max(attackMs, 0.5f) * 0.001f * sampleRate)).toFloat()
        val releaseCoeff = exp(-1.0 / (max(releaseMs, 5f) * 0.001f * sampleRate)).toFloat()

        env = if (level > env) {
            attackCoeff * env + (1f - attackCoeff) * level
        } else {
            releaseCoeff * env + (1f - releaseCoeff) * level
        }

        val envDb = linearToDb(env)
        val grDb = if (envDb > thresholdDb) {
            (thresholdDb + (envDb - thresholdDb) / ratio) - envDb
        } else {
            0.0f
        }
        lastGainReductionDb = grDb
        return input * dbToLinear(grDb + makeupDb)
    }

    private fun linearToDb(value: Float): Float =
        if (value <= 1e-6f) -120f else (20.0 * log10(value.toDouble())).toFloat()

    private fun dbToLinear(db: Float): Float =
        10.0.pow(db / 20.0).toFloat()
}

/**
 * Real-time zero-allocation dual-grain Hann-window pitch shifter for Vocal Harmony.
 * Supports single harmony voice (+3rd, -3rd, +5th, OCT+) or dual choir (+3rd & +5th).
 */
class VocalHarmony(sampleRate: Int) {
    private val bufSize = 4096
    private val bufMask = bufSize - 1
    private val windowSamples = (sampleRate * 0.036f).coerceIn(512f, 2048f)
    private val ring = FloatArray(bufSize)
    private var writeIdx = 0

    private var phaseA1 = 0f
    private var phaseA2 = 0.5f
    private var phaseB1 = 0.25f
    private var phaseB2 = 0.75f

    fun reset() {
        ring.fill(0f)
        writeIdx = 0
        phaseA1 = 0f
        phaseA2 = 0.5f
        phaseB1 = 0.25f
        phaseB2 = 0.75f
    }

    private fun readLinear(delaySamples: Float): Float {
        var r = writeIdx.toFloat() - delaySamples
        while (r < 0f) r += bufSize
        val i0 = floor(r.toDouble()).toInt() and bufMask
        val i1 = (i0 + 1) and bufMask
        val frac = r - floor(r.toDouble()).toFloat()
        return ring[i0] + (ring[i1] - ring[i0]) * frac
    }

    private fun hannWeight(phase: Float): Float {
        return 0.5f - 0.5f * cos((2.0 * PI * phase).toFloat())
    }

    private fun stepVoice(phase1: Float, phase2: Float, ratio: Float): Float {
        val w1 = hannWeight(phase1)
        val w2 = hannWeight(phase2)
        val d1 = phase1 * windowSamples + 16f
        val d2 = phase2 * windowSamples + 16f
        return readLinear(d1) * w1 + readLinear(d2) * w2
    }

    /**
     * @param mode 0 = +3rd (+4 st), 1 = -3rd (-3 st), 2 = +5th (+7 st), 3 = OCT+ (+12 st), 4 = DUO (+4 & +7 st)
     */
    fun process(input: Float, mode: Int): Float {
        ring[writeIdx] = input

        val out = when (mode) {
            0 -> processSingle(semitonesToRatio(4f))
            1 -> processSingle(semitonesToRatio(-3f))
            2 -> processSingle(semitonesToRatio(7f))
            3 -> processSingle(semitonesToRatio(12f))
            else -> {
                val r1 = semitonesToRatio(4f)
                val r2 = semitonesToRatio(7f)
                val v1 = stepVoice(phaseA1, phaseA2, r1)
                val v2 = stepVoice(phaseB1, phaseB2, r2)
                advancePhasesA(r1)
                advancePhasesB(r2)
                (v1 + v2) * 0.62f
            }
        }

        writeIdx = (writeIdx + 1) and bufMask
        return out.coerceIn(-1f, 1f)
    }

    private fun processSingle(ratio: Float): Float {
        val v = stepVoice(phaseA1, phaseA2, ratio)
        advancePhasesA(ratio)
        return v
    }

    private fun advancePhasesA(ratio: Float) {
        val inc = (1f - ratio) / windowSamples
        phaseA1 = wrapPhase(phaseA1 + inc)
        phaseA2 = wrapPhase(phaseA2 + inc)
    }

    private fun advancePhasesB(ratio: Float) {
        val inc = (1f - ratio) / windowSamples
        phaseB1 = wrapPhase(phaseB1 + inc)
        phaseB2 = wrapPhase(phaseB2 + inc)
    }

    private fun wrapPhase(p: Float): Float {
        var v = p
        while (v < 0f) v += 1f
        while (v >= 1f) v -= 1f
        return v
    }

    private fun semitonesToRatio(semitones: Float): Float =
        2.0.pow(semitones / 12.0).toFloat()

    companion object {
        val MODE_LABELS = arrayOf("+3rd", "-3rd", "+5th", "OCT+", "DUO")
    }
}

/**
 * Lightweight stereo Schroeder-style vocal reverb (4 parallel comb + 2 series all-pass).
 * Pre-allocated buffers — zero GC in real-time audio loop.
 */
class VocalReverb(sampleRate: Int) {
    private val scale = sampleRate / 44100.0f

    private class Comb(size: Int) {
        val buffer = FloatArray(size.coerceAtLeast(16))
        var idx = 0
        var dampState = 0f

        fun process(input: Float, feedback: Float, damp: Float): Float {
            val out = buffer[idx]
            dampState = out * (1f - damp) + dampState * damp
            buffer[idx] = input + dampState * feedback
            idx++
            if (idx >= buffer.size) idx = 0
            return out
        }

        fun clear() {
            buffer.fill(0f)
            idx = 0
            dampState = 0f
        }
    }

    private class AllPass(size: Int) {
        val buffer = FloatArray(size.coerceAtLeast(16))
        var idx = 0

        fun process(input: Float, coeff: Float = 0.5f): Float {
            val bufOut = buffer[idx]
            val out = -input + bufOut
            buffer[idx] = input + bufOut * coeff
            idx++
            if (idx >= buffer.size) idx = 0
            return out
        }

        fun clear() {
            buffer.fill(0f)
            idx = 0
        }
    }

    private val combs = arrayOf(
        Comb((1557 * scale).toInt()),
        Comb((1617 * scale).toInt()),
        Comb((1491 * scale).toInt()),
        Comb((1422 * scale).toInt())
    )
    private val allPasses = arrayOf(
        AllPass((225 * scale).toInt()),
        AllPass((556 * scale).toInt())
    )

    fun reset() {
        combs.forEach { it.clear() }
        allPasses.forEach { it.clear() }
    }

    fun process(input: Float, roomSize: Float): Float {
        val feedback = (0.55f + roomSize.coerceIn(0f, 1f) * 0.34f).coerceIn(0.4f, 0.89f)
        val damp = 0.35f
        val scaledIn = input * 0.25f
        var acc = 0f
        for (comb in combs) {
            acc += comb.process(scaledIn, feedback, damp)
        }
        var out = acc
        for (ap in allPasses) {
            out = ap.process(out)
        }
        return out.coerceIn(-1f, 1f)
    }
}

/**
 * Feedback-safe mono delay/echo line with high-frequency damping.
 * Separates input send from feedback so the delay never runs away.
 */
class EchoDelay(private val sampleRate: Int, maxDelayMs: Int = 650) {
    private val buffer = FloatArray((sampleRate * maxDelayMs / 1000).coerceAtLeast(1024))
    private var writeIndex = 0
    private var lpState = 0f

    fun reset() {
        buffer.fill(0f)
        writeIndex = 0
        lpState = 0f
    }

    fun process(input: Float, delayMs: Int, feedback: Float): Float {
        val delaySamples = (delayMs.coerceIn(60, 600) * sampleRate / 1000)
            .coerceIn(1, buffer.size - 1)
        var readIndex = writeIndex - delaySamples
        if (readIndex < 0) readIndex += buffer.size
        val delayed = buffer[readIndex]

        lpState = delayed * 0.72f + lpState * 0.28f
        val fb = feedback.coerceIn(0f, 0.78f)
        buffer[writeIndex] = (input + lpState * fb).coerceIn(-1.2f, 1.2f)

        writeIndex++
        if (writeIndex >= buffer.size) writeIndex = 0
        return delayed
    }
}


/**
 * Lightweight split-band vocal De-Esser (~6.5 kHz sibilance detector).
 * Reduces harsh "s/sh/t" bursts transparently with zero GC in process().
 */
class VocalDeEsser(sampleRate: Float) {
    private val hp = BiquadFilter()
    private var env = 0f
    private val atk = exp(-1.0 / (0.0015 * sampleRate)).toFloat()
    private val rel = exp(-1.0 / (0.045 * sampleRate)).toFloat()

    init {
        hp.setHighPass(sampleRate, 6200f, 0.9f)
    }

    fun reset() {
        hp.reset()
        env = 0f
    }

    /**
     * @param amount 0.0 (off) .. 1.0 (strong de-essing)
     */
    fun process(input: Float, amount: Float): Float {
        if (amount <= 0.01f) return input
        val sib = hp.process(input)
        val lvl = abs(sib)
        env = if (lvl > env) atk * env + (1f - atk) * lvl else rel * env + (1f - rel) * lvl
        val threshold = 0.055f - amount.coerceIn(0f, 1f) * 0.035f
        val gain = if (env > threshold) {
            (threshold / (env + 1e-5f)).coerceIn(0.28f, 1f)
        } else {
            1f
        }
        return (input - sib) + sib * gain
    }
}

/**
 * Transparent vocal Clarity & Air Exciter (~3.2 kHz high-passed subtle harmonic enhancer).
 * Adds studio openness and articulation without harshness; zero GC in process().
 */
class VocalClarityExciter(sampleRate: Float) {
    private val hp = BiquadFilter()
    init {
        hp.setHighPass(sampleRate, 3200f, 0.707f)
    }
    fun reset() { hp.reset() }
    fun process(input: Float, amount: Float): Float {
        if (amount <= 0.01f) return input
        val hi = hp.process(input)
        val excited = kotlin.math.tanh((hi * (1.4f + amount * 2.1f)).toDouble()).toFloat() * 0.55f
        return input + (excited - hi) * (amount.coerceIn(0f, 1f) * 0.52f)
    }
}

/**
 * Stereo cross-feedback Ping-Pong Delay with analog-style HF damping.
 * Pre-allocated buffers — zero GC in real-time audio loop.
 */
class PingPongDelay(private val sampleRate: Int, maxDelayMs: Int = 950) {
    private val maxSamples = (sampleRate * maxDelayMs / 1000).coerceAtLeast(1024)
    private val bufL = FloatArray(maxSamples)
    private val bufR = FloatArray(maxSamples)
    private var writeIdx = 0
    private var lpL = 0f
    private var lpR = 0f

    fun reset() {
        bufL.fill(0f)
        bufR.fill(0f)
        writeIdx = 0
        lpL = 0f
        lpR = 0f
    }

    /**
     * Writes stereo ping-pong output into outPair[0] (L) and outPair[1] (R).
     */
    fun processStereo(input: Float, delayMs: Int, feedback: Float, spread: Float, outPair: FloatArray) {
        val delaySamples = (delayMs.coerceIn(60, 900) * sampleRate / 1000)
            .coerceIn(1, maxSamples - 1)
        var readIdx = writeIdx - delaySamples
        if (readIdx < 0) readIdx += maxSamples

        val dL = bufL[readIdx]
        val dR = bufR[readIdx]

        // HF damping inside feedback loop for warm, musical tails
        lpL = dL * 0.70f + lpL * 0.30f
        lpR = dR * 0.70f + lpR * 0.30f

        val fb = feedback.coerceIn(0f, 0.80f)
        // Cross-feed: Left feeds Right, Right feeds Left
        bufL[writeIdx] = (input + lpR * fb).coerceIn(-1.2f, 1.2f)
        bufR[writeIdx] = (lpL * fb).coerceIn(-1.2f, 1.2f)

        writeIdx++
        if (writeIdx >= maxSamples) writeIdx = 0

        val sp = spread.coerceIn(0f, 1f)
        val mono = (dL + dR) * 0.5f
        outPair[0] = mono + (dL - mono) * sp
        outPair[1] = mono + (dR - mono) * sp
    }
}

/**
 * Lush stereo vocal Chorus (dual quadrature LFO modulated delay lines).
 * Pre-allocated buffers — zero GC in real-time audio loop.
 */
class VocalChorus(private val sampleRate: Int) {
    private val maxSamples = (sampleRate * 0.06f).toInt().coerceAtLeast(1024)
    private val buf = FloatArray(maxSamples)
    private var writeIdx = 0
    private var phase = 0f

    fun reset() {
        buf.fill(0f)
        writeIdx = 0
        phase = 0f
    }

    fun processStereo(input: Float, rateHz: Float, depth: Float, outPair: FloatArray) {
        buf[writeIdx] = input
        val r = rateHz.coerceIn(0.2f, 4.5f)
        val d = depth.coerceIn(0.05f, 1.0f)
        val baseDelayMs = 14f
        val modMs = 6.5f * d

        val sL = kotlin.math.sin(phase.toDouble()).toFloat()
        val sR = kotlin.math.cos(phase.toDouble()).toFloat()
        val dL = ((baseDelayMs + sL * modMs) * sampleRate / 1000f).coerceIn(2f, (maxSamples - 2).toFloat())
        val dR = ((baseDelayMs + sR * modMs) * sampleRate / 1000f).coerceIn(2f, (maxSamples - 2).toFloat())

        outPair[0] = readInterp(dL)
        outPair[1] = readInterp(dR)

        writeIdx++
        if (writeIdx >= maxSamples) writeIdx = 0
        phase += (2.0 * kotlin.math.PI * r / sampleRate).toFloat()
        if (phase >= (2.0 * kotlin.math.PI).toFloat()) phase -= (2.0 * kotlin.math.PI).toFloat()
    }

    private fun readInterp(delaySamples: Float): Float {
        var idx = writeIdx - delaySamples
        while (idx < 0f) idx += maxSamples
        val i0 = idx.toInt() % maxSamples
        val i1 = (i0 + 1) % maxSamples
        val frac = idx - idx.toInt()
        return buf[i0] + (buf[i1] - buf[i0]) * frac
    }
}

/**
 * Stereo Widener using micro-Haas stereo decorrelation + Mid/Side matrix.
 * Pre-allocated buffer — zero GC in real-time audio loop.
 */
class StereoWidener(private val sampleRate: Int) {
    private val haasSize = (sampleRate * 0.025f).toInt().coerceAtLeast(256)
    private val haasBuf = FloatArray(haasSize)
    private var idx = 0

    fun reset() {
        haasBuf.fill(0f)
        idx = 0
    }

    fun processStereo(inL: Float, inR: Float, width: Float, outPair: FloatArray) {
        val w = width.coerceIn(0f, 1.8f)
        val mid = (inL + inR) * 0.5f
        val sideBase = (inL - inR) * 0.5f

        val delayed = haasBuf[idx]
        haasBuf[idx] = mid
        idx++
        if (idx >= haasSize) idx = 0

        val pseudoSide = (delayed - mid) * 0.45f
        val side = sideBase + pseudoSide * (w * 0.65f)
        outPair[0] = (mid + side * w).coerceIn(-1.2f, 1.2f)
        outPair[1] = (mid - side * w).coerceIn(-1.2f, 1.2f)
    }
}
