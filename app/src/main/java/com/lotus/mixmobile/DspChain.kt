package com.lotus.mixmobile

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Transparent soft limiter: linear below 0.85, smoothly asymptotic to +/-1.0.
 */
fun softLimitSample(x: Float): Float {
    val ax = abs(x)
    if (ax <= 0.85f) return x
    val excess = (ax - 0.85f) / 0.15f
    val lim = 0.85f + 0.15f * tanh(excess.toDouble()).toFloat()
    return if (x >= 0f) lim else -lim
}

/**
 * Second-order IIR biquad filter (RBJ Audio EQ Cookbook).
 * Thread-safe coefficient updates via volatile fields; zero allocations in process().
 * Also supports exact magnitude-response evaluation for ParametricEqView.
 */
class BiquadFilter {
    @Volatile var b0 = 1.0f
        private set
    @Volatile var b1 = 0.0f
        private set
    @Volatile var b2 = 0.0f
        private set
    @Volatile var a1 = 0.0f
        private set
    @Volatile var a2 = 0.0f
        private set

    private var z1 = 0.0f
    private var z2 = 0.0f

    fun reset() {
        z1 = 0.0f
        z2 = 0.0f
    }

    fun setBypass() {
        b0 = 1.0f; b1 = 0.0f; b2 = 0.0f; a1 = 0.0f; a2 = 0.0f
    }

    fun setHighPass(sampleRate: Float, freqHz: Float, q: Float = 0.707f) {
        val omega = 2.0 * PI * freqHz.coerceIn(20f, sampleRate * 0.45f) / sampleRate
        val sn = sin(omega)
        val cs = cos(omega)
        val alpha = sn / (2.0 * q.coerceAtLeast(0.25f))
        val invA0 = 1.0 / (1.0 + alpha)
        b0 = (((1.0 + cs) * 0.5) * invA0).toFloat()
        b1 = (-(1.0 + cs) * invA0).toFloat()
        b2 = (((1.0 + cs) * 0.5) * invA0).toFloat()
        a1 = ((-2.0 * cs) * invA0).toFloat()
        a2 = ((1.0 - alpha) * invA0).toFloat()
    }

    fun setLowPass(sampleRate: Float, freqHz: Float, q: Float = 0.707f) {
        val omega = 2.0 * PI * freqHz.coerceIn(40f, sampleRate * 0.46f) / sampleRate
        val sn = sin(omega)
        val cs = cos(omega)
        val alpha = sn / (2.0 * q.coerceAtLeast(0.25f))
        val invA0 = 1.0 / (1.0 + alpha)
        b0 = (((1.0 - cs) * 0.5) * invA0).toFloat()
        b1 = ((1.0 - cs) * invA0).toFloat()
        b2 = (((1.0 - cs) * 0.5) * invA0).toFloat()
        a1 = ((-2.0 * cs) * invA0).toFloat()
        a2 = ((1.0 - alpha) * invA0).toFloat()
    }

    fun setLowShelf(sampleRate: Float, freqHz: Float, gainDb: Float, q: Float = 0.707f) {
        if (abs(gainDb) < 0.01f) {
            setBypass()
            return
        }
        val a = 10.0.pow(gainDb.coerceIn(-18f, 18f) / 40.0)
        val omega = 2.0 * PI * freqHz.coerceIn(25f, sampleRate * 0.45f) / sampleRate
        val sn = sin(omega)
        val cs = cos(omega)
        val alpha = sn / (2.0 * q.coerceIn(0.35f, 2.5f))
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
        val invA0 = 1.0 / ((a + 1.0) + (a - 1.0) * cs + twoSqrtAAlpha)
        b0 = (a * ((a + 1.0) - (a - 1.0) * cs + twoSqrtAAlpha) * invA0).toFloat()
        b1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * cs) * invA0).toFloat()
        b2 = (a * ((a + 1.0) - (a - 1.0) * cs - twoSqrtAAlpha) * invA0).toFloat()
        a1 = (-2.0 * ((a - 1.0) + (a + 1.0) * cs) * invA0).toFloat()
        a2 = (((a + 1.0) + (a - 1.0) * cs - twoSqrtAAlpha) * invA0).toFloat()
    }

    fun setHighShelf(sampleRate: Float, freqHz: Float, gainDb: Float, q: Float = 0.707f) {
        if (abs(gainDb) < 0.01f) {
            setBypass()
            return
        }
        val a = 10.0.pow(gainDb.coerceIn(-18f, 18f) / 40.0)
        val omega = 2.0 * PI * freqHz.coerceIn(1000f, sampleRate * 0.45f) / sampleRate
        val sn = sin(omega)
        val cs = cos(omega)
        val alpha = sn / (2.0 * q.coerceIn(0.35f, 2.5f))
        val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
        val invA0 = 1.0 / ((a + 1.0) - (a - 1.0) * cs + twoSqrtAAlpha)
        b0 = (a * ((a + 1.0) + (a - 1.0) * cs + twoSqrtAAlpha) * invA0).toFloat()
        b1 = (-2.0 * a * ((a - 1.0) + (a + 1.0) * cs) * invA0).toFloat()
        b2 = (a * ((a + 1.0) + (a - 1.0) * cs - twoSqrtAAlpha) * invA0).toFloat()
        a1 = (2.0 * ((a - 1.0) - (a + 1.0) * cs) * invA0).toFloat()
        a2 = (((a + 1.0) - (a - 1.0) * cs - twoSqrtAAlpha) * invA0).toFloat()
    }

    fun setPeaking(sampleRate: Float, freqHz: Float, gainDb: Float, q: Float = 1.0f) {
        if (abs(gainDb) < 0.01f) {
            setBypass()
            return
        }
        val a = 10.0.pow(gainDb.coerceIn(-18f, 18f) / 40.0)
        val omega = 2.0 * PI * freqHz.coerceIn(20f, sampleRate * 0.45f) / sampleRate
        val sn = sin(omega)
        val cs = cos(omega)
        val alpha = sn / (2.0 * q.coerceIn(0.25f, 8.0f))
        val invA0 = 1.0 / (1.0 + alpha / a)
        b0 = ((1.0 + alpha * a) * invA0).toFloat()
        b1 = (-2.0 * cs * invA0).toFloat()
        b2 = ((1.0 - alpha * a) * invA0).toFloat()
        a1 = (-2.0 * cs * invA0).toFloat()
        a2 = ((1.0 - alpha / a) * invA0).toFloat()
    }

    /**
     * Exact biquad magnitude response in dB at frequency `freqHz`.
     * Matches native C++ and Kotlin biquad output identically.
     */
    fun getMagnitudeDb(freqHz: Float, sampleRate: Float): Float {
        val w = 2.0 * PI * freqHz / sampleRate
        val c1 = cos(w)
        val s1 = sin(w)
        val c2 = cos(2.0 * w)
        val s2 = sin(2.0 * w)

        val numRe = b0 + b1 * c1 + b2 * c2
        val numIm = -(b1 * s1 + b2 * s2)
        val denRe = 1.0 + a1 * c1 + a2 * c2
        val denIm = -(a1 * s1 + a2 * s2)

        val numMag2 = numRe * numRe + numIm * numIm
        val denMag2 = max(1e-12, denRe * denRe + denIm * denIm)
        val mag = sqrt(numMag2 / denMag2)
        return (20.0 * log10(max(1e-6, mag))).toFloat()
    }

    fun process(input: Float): Float {
        val out = b0 * input + z1
        z1 = b1 * input - a1 * out + z2
        z2 = b2 * input - a2 * out
        if (!out.isFinite()) {
            z1 = 0f
            z2 = 0f
            return 0f
        }
        return out
    }
}

/**
 * Envelope-smoothed noise gate with hysteresis and hold timer to eliminate chattering/clicks.
 */
class SmoothNoiseGate(private val sampleRate: Float) {
    private var env = 0.0f
    private var gateGain = 1.0f
    private var gateOpen = true
    private var holdRemaining = 0
    @Volatile var isClosed: Boolean = false
        private set
    private val attackCoeff = exp(-1.0 / (0.0018 * sampleRate)).toFloat()
    private val releaseCoeff = exp(-1.0 / (0.090 * sampleRate)).toFloat()
    private val gainAtt = exp(-1.0 / (0.002 * sampleRate)).toFloat()
    private val gainRel = exp(-1.0 / (0.075 * sampleRate)).toFloat()
    private val holdSamples = (0.055f * sampleRate).toInt()

    fun reset() {
        env = 0.0f
        gateGain = 1.0f
        gateOpen = true
        holdRemaining = 0
        isClosed = false
    }

    fun process(input: Float, thresholdLinear: Float): Float {
        if (thresholdLinear <= 0.0001f) {
            gateOpen = true
            isClosed = false
            return input
        }
        val level = abs(input)
        env = if (level > env) {
            attackCoeff * env + (1f - attackCoeff) * level
        } else {
            releaseCoeff * env + (1f - releaseCoeff) * level
        }
        val closeThr = thresholdLinear * 0.62f
        if (env >= thresholdLinear) {
            gateOpen = true
            holdRemaining = holdSamples
        } else if (gateOpen && env < closeThr) {
            if (holdRemaining > 0) holdRemaining-- else gateOpen = false
        }
        isClosed = !gateOpen
        val target = if (gateOpen) 1.0f else 0.025f
        val coeff = if (target > gateGain) gainAtt else gainRel
        gateGain = coeff * gateGain + (1f - coeff) * target
        return input * gateGain
    }
}

/**
 * Feed-forward soft-knee (6 dB knee) vocal compressor with GR readout.
 */
class VocalCompressor(private val sampleRate: Float) {
    private var env = 0.0f
    private var grLinSmooth = 1.0f
    @Volatile var lastGainReductionDb: Float = 0.0f
        private set

    fun reset() {
        env = 0.0f
        grLinSmooth = 1.0f
        lastGainReductionDb = 0.0f
    }

    fun process(
        input: Float,
        thresholdDb: Float,
        ratio: Float,
        attackMs: Float = 6f,
        releaseMs: Float = 115f,
        makeupDb: Float = 0f
    ): Float {
        if (ratio <= 1.01f) {
            lastGainReductionDb = 0.0f
            grLinSmooth = 1.0f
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
        val knee = 6.0f
        val over = envDb - thresholdDb
        val slope = 1.0f - (1.0f / ratio)
        val grDb = when {
            2f * over < -knee -> 0f
            2f * abs(over) <= knee -> {
                val y = over + knee * 0.5f
                -slope * (y * y) / (2f * knee)
            }
            else -> -over * slope
        }.coerceIn(-24f, 0f)

        lastGainReductionDb = grDb
        val targetGr = dbToLinear(grDb)
        val c = if (targetGr < grLinSmooth) attackCoeff else releaseCoeff
        grLinSmooth = c * grLinSmooth + (1f - c) * targetGr
        return input * grLinSmooth * dbToLinear(makeupDb)
    }

    private fun linearToDb(value: Float): Float =
        if (value <= 1e-6f) -120f else (20.0 * log10(value.toDouble())).toFloat()

    private fun dbToLinear(db: Float): Float =
        10.0.pow(db / 20.0).toFloat()
}

/**
 * Fallback Kotlin Stereo Vocal Harmony using 4-point Cubic Hermite interpolation
 * & pre-bandlimiting (145 Hz HPF + 6.2 kHz LPF). Primary high-speed engine runs in native C++.
 */
class VocalHarmony(sampleRate: Int) {
    private val bufSize = 8192
    private val bufMask = bufSize - 1
    private val baseWindow = (sampleRate * 0.038f).coerceIn(640f, 2600f)
    private val ring = FloatArray(bufSize)
    private var writeIdx = 0

    private val preHp = BiquadFilter().apply { setHighPass(sampleRate.toFloat(), 145f, 0.707f) }
    private val preLp = BiquadFilter().apply { setLowPass(sampleRate.toFloat(), 6200f, 0.707f) }

    private val ph1 = floatArrayOf(0f, 0.17f, 0.33f)
    private val ph2 = floatArrayOf(0.5f, 0.67f, 0.83f)

    fun reset() {
        ring.fill(0f)
        preHp.reset()
        preLp.reset()
        writeIdx = 0
        ph1[0] = 0f; ph2[0] = 0.5f
        ph1[1] = 0.17f; ph2[1] = 0.67f
        ph1[2] = 0.33f; ph2[2] = 0.83f
    }

    private fun readHermite(delaySamples: Float): Float {
        var r = writeIdx.toFloat() - delaySamples
        while (r < 0f) r += bufSize
        val i1 = floor(r.toDouble()).toInt() and bufMask
        val t = r - floor(r.toDouble()).toFloat()
        val y0 = ring[(i1 - 1) and bufMask]
        val y1 = ring[i1]
        val y2 = ring[(i1 + 1) and bufMask]
        val y3 = ring[(i1 + 2) and bufMask]
        val c0 = y1
        val c1 = 0.5f * (y2 - y0)
        val c2 = y0 - 2.5f * y1 + 2.0f * y2 - 0.5f * y3
        val c3 = 0.5f * (y3 - y0) + 1.5f * (y1 - y2)
        return ((c3 * t + c2) * t + c1) * t + c0
    }

    private fun hannWeight(phase: Float): Float =
        0.5f - 0.5f * cos((2.0 * PI * phase).toFloat())

    private fun stepVoice(v: Int, ratio: Float): Float {
        val win = when {
            ratio >= 1.6f -> baseWindow * 0.80f
            ratio <= 0.65f -> baseWindow * 1.25f
            else -> baseWindow
        }
        val w1 = hannWeight(ph1[v])
        val w2 = hannWeight(ph2[v])
        val d1 = ph1[v] * win + 24f
        val d2 = ph2[v] * win + 24f
        val out = readHermite(d1) * w1 + readHermite(d2) * w2
        val inc = (1f - ratio) / win
        ph1[v] = wrapPhase(ph1[v] + inc)
        ph2[v] = wrapPhase(ph2[v] + inc)
        return out
    }

    fun processStereo(input: Float, mode: Int, spread: Float, outPair: FloatArray) {
        val dry = preLp.process(preHp.process(input))
        ring[writeIdx] = dry
        val sp = spread.coerceIn(0f, 1f)

        val l: Float
        val r: Float
        when (mode) {
            0 -> { val v = stepVoice(0, semitonesToRatio(4f)); l = v; r = v }
            1 -> { val v = stepVoice(0, semitonesToRatio(-3f)); l = v; r = v }
            2 -> { val v = stepVoice(0, semitonesToRatio(7f)); l = v; r = v }
            3 -> { val v = stepVoice(0, semitonesToRatio(12f)); l = v; r = v }
            4 -> {
                val v0 = stepVoice(0, semitonesToRatio(4f))
                val v1 = stepVoice(1, semitonesToRatio(7f))
                val m = (v0 + v1) * 0.5f
                l = (m + (v0 - m) * sp) * 0.72f
                r = (m + (v1 - m) * sp) * 0.72f
            }
            5 -> { val v = stepVoice(0, semitonesToRatio(-12f)); l = v; r = v }
            6 -> {
                val v0 = stepVoice(0, semitonesToRatio(0.08f))
                val v1 = stepVoice(1, semitonesToRatio(-0.08f))
                val m = (v0 + v1) * 0.5f
                l = (m + (v0 - m) * sp) * 0.65f
                r = (m + (v1 - m) * sp) * 0.65f
            }
            7 -> {
                val v0 = stepVoice(0, semitonesToRatio(4f))
                val v1 = stepVoice(1, semitonesToRatio(7f))
                val v2 = stepVoice(2, semitonesToRatio(-12f)) * 0.42f
                val m = (v0 + v1) * 0.5f
                l = (m + (v0 - m) * sp + v2) * 0.62f
                r = (m + (v1 - m) * sp + v2) * 0.62f
            }
            else -> {
                val v0 = stepVoice(0, semitonesToRatio(7f))
                val v1 = stepVoice(1, semitonesToRatio(-5f))
                val m = (v0 + v1) * 0.5f
                l = (m + (v0 - m) * sp) * 0.72f
                r = (m + (v1 - m) * sp) * 0.72f
            }
        }

        writeIdx = (writeIdx + 1) and bufMask
        outPair[0] = softLimitSample(l)
        outPair[1] = softLimitSample(r)
    }

    private fun wrapPhase(p: Float): Float {
        var v = p
        if (v < 0f) v += 1f
        if (v >= 1f) v -= 1f
        if (v < 0f || v >= 1f) v -= floor(v.toDouble()).toFloat()
        return v
    }

    private fun semitonesToRatio(semitones: Float): Float =
        2.0.pow(semitones / 12.0).toFloat()

    companion object {
        val MODE_LABELS = arrayOf("+3rd", "-3rd", "+5th", "OCT+", "DUO", "OCT-", "DBL", "CHOIR", "WIDE5")
        val MODE_DESCRIPTIONS = arrayOf(
            "3rd Atas (Harmoni Cerah)",
            "3rd Bawah (Harmoni Lembut)",
            "5th Atas (Power Duet)",
            "Oktaf Atas (+12 st)",
            "Stereo Duet (+3rd L & +5th R)",
            "Oktaf Bawah (-12 st Bariton)",
            "Vocal Doubler (Tebal Stereo)",
            "Choir 3-Suara (L+R+Oktaf Bawah)",
            "Wide 5th (+5th L & -4th R)"
        )
        val KEY_LABELS = arrayOf("OFF", "C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
        val SCALE_LABELS = arrayOf("MAJ", "MIN")

        fun hzToNoteName(hz: Float): String {
            if (hz < 70f || hz > 1200f) return "--"
            val midi = kotlin.math.round(69.0 + 12.0 * kotlin.math.ln(hz / 440.0) / kotlin.math.ln(2.0)).toInt()
            val names = arrayOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
            val n = ((midi % 12) + 12) % 12
            val oct = (midi / 12) - 1
            return "${names[n]}$oct"
        }
    }
}

/**
 * Upgraded studio Freeverb-style vocal reverb:
 * - 22 ms pre-delay so the dry lead vocal stays clear and upfront
 * - 6 parallel low-pass damped comb filters with explicit stereo spread offset
 * - 3 series all-pass diffusers for silky, non-metallic tail density
 * - Tail HPF (~180 Hz) prevents low-end muddiness
 */
class VocalReverb(private val sampleRate: Int, stereoSpreadSamples: Int = 0) {
    companion object {
        val MODE_LABELS = arrayOf("ROOM", "HALL", "PLATE", "CRYSTAL AIR")
        val MODE_SHORT = arrayOf("ROOM", "HALL", "PLATE", "AIR")
    }
    private val scale = sampleRate / 44100.0f
    private val preDelayBuf = FloatArray((sampleRate * 0.085f).toInt().coerceAtLeast(512))
    private var preIdx = 0
    private val tailHp = BiquadFilter().apply { setHighPass(sampleRate.toFloat(), 260f, 0.707f) }
    private val tailAir = BiquadFilter().apply { setHighShelf(sampleRate.toFloat(), 4600f, 3.2f, 0.707f) }
    private val tailSparkle = BiquadFilter().apply { setPeaking(sampleRate.toFloat(), 8800f, 1.8f, 0.9f) }
    private val preSizzleHp = BiquadFilter().apply { setHighPass(sampleRate.toFloat(), 4200f, 0.707f) }
    private var lastMode = 0

    private class Comb(size: Int) {
        val buffer = FloatArray(size.coerceAtLeast(32))
        var idx = 0
        var dampState = 0f

        fun process(input: Float, feedback: Float, damp: Float): Float {
            val out = buffer[idx]
            dampState = out * (1f - damp) + dampState * damp
            buffer[idx] = input + dampState * feedback
            if (++idx >= buffer.size) idx = 0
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
            if (++idx >= buffer.size) idx = 0
            return out
        }

        fun clear() {
            buffer.fill(0f)
            idx = 0
        }
    }

    private val combs = arrayOf(
        Comb((1116 * scale).toInt() + stereoSpreadSamples),
        Comb((1188 * scale).toInt() + stereoSpreadSamples),
        Comb((1277 * scale).toInt() + stereoSpreadSamples),
        Comb((1356 * scale).toInt() + stereoSpreadSamples),
        Comb((1422 * scale).toInt() + stereoSpreadSamples),
        Comb((1491 * scale).toInt() + stereoSpreadSamples)
    )
    private val allPasses = arrayOf(
        AllPass((556 * scale).toInt() + stereoSpreadSamples),
        AllPass((441 * scale).toInt() + stereoSpreadSamples),
        AllPass((341 * scale).toInt() + stereoSpreadSamples)
    )

    fun reset() {
        preDelayBuf.fill(0f)
        preIdx = 0
        tailHp.reset()
        tailAir.reset()
        tailSparkle.reset()
        preSizzleHp.reset()
        combs.forEach { it.clear() }
        allPasses.forEach { it.clear() }
    }

    fun process(input: Float, roomSize: Float, mode: Int = 0): Float {
        val m = mode.coerceIn(0, 3)
        if (m != lastMode) {
            lastMode = m
            when (m) {
                0 -> { // ROOM — crisp airy studio room (krenyes halus)
                    tailHp.setHighPass(sampleRate.toFloat(), 260f, 0.707f)
                    tailAir.setHighShelf(sampleRate.toFloat(), 4600f, 3.2f, 0.707f)
                    tailSparkle.setPeaking(sampleRate.toFloat(), 8800f, 1.8f, 0.9f)
                }
                1 -> { // HALL — wide sparkling concert hall
                    tailHp.setHighPass(sampleRate.toFloat(), 240f, 0.707f)
                    tailAir.setHighShelf(sampleRate.toFloat(), 5000f, 2.8f, 0.707f)
                    tailSparkle.setPeaking(sampleRate.toFloat(), 9200f, 1.6f, 0.85f)
                }
                2 -> { // PLATE — silky bright studio plate
                    tailHp.setHighPass(sampleRate.toFloat(), 300f, 0.707f)
                    tailAir.setHighShelf(sampleRate.toFloat(), 4600f, 5.5f, 0.707f)
                    tailSparkle.setPeaking(sampleRate.toFloat(), 9000f, 2.6f, 0.9f)
                }
                else -> { // CRYSTAL AIR — bright crystalline shimmer ("krenyes-krenyes")
                    tailHp.setHighPass(sampleRate.toFloat(), 320f, 0.707f)
                    tailAir.setHighShelf(sampleRate.toFloat(), 4400f, 7.2f, 0.65f)
                    tailSparkle.setPeaking(sampleRate.toFloat(), 8600f, 3.6f, 0.85f)
                }
            }
        }

        val preDelayMs = when (m) {
            0 -> 18f
            1 -> 44f
            2 -> 12f
            else -> 28f
        }
        val preDelaySamples = (sampleRate * (preDelayMs / 1000f)).toInt().coerceIn(1, preDelayBuf.size - 1)
        var rd = preIdx - preDelaySamples
        if (rd < 0) rd += preDelayBuf.size
        val preOut = preDelayBuf[rd]
        preDelayBuf[preIdx] = input
        if (++preIdx >= preDelayBuf.size) preIdx = 0

        val rs = roomSize.coerceIn(0f, 1f)
        val feedback = when (m) {
            0 -> (0.58f + rs * 0.26f).coerceIn(0.45f, 0.86f)
            1 -> (0.72f + rs * 0.23f).coerceIn(0.60f, 0.95f)
            2 -> (0.68f + rs * 0.24f).coerceIn(0.55f, 0.93f)
            else -> (0.60f + rs * 0.26f).coerceIn(0.48f, 0.88f)
        }
        val damp = when (m) {
            0 -> (0.26f - rs * 0.10f).coerceIn(0.12f, 0.30f)
            1 -> (0.22f - rs * 0.08f).coerceIn(0.10f, 0.26f)
            2 -> (0.14f - rs * 0.06f).coerceIn(0.06f, 0.18f)
            else -> (0.09f - rs * 0.05f).coerceIn(0.03f, 0.12f)
        }
        val inputGain = when (m) {
            1 -> 0.13f
            2 -> 0.18f
            3 -> 0.17f
            else -> 0.16f
        }
        val scaledIn = preOut * inputGain
        var acc = 0f
        for (comb in combs) {
            acc += comb.process(scaledIn, feedback, damp)
        }
        var out = acc
        val apCoeff = when (m) {
            2 -> 0.62f
            3 -> 0.64f
            else -> 0.56f
        }
        for (ap in allPasses) {
            out = ap.process(out, apCoeff)
        }
        val hpOut = tailHp.process(out)
        val airOut = tailSparkle.process(tailAir.process(hpOut))
        // Subtle Crystal-bright high-air harmonic sheen ("krenyes-krenyes")
        val sheenAmt = if (m == 3) 0.28f else if (m == 2) 0.18f else 0.10f
        val hi = preSizzleHp.process(airOut)
        val sheen = tanh((hi * 2.2f).toDouble()).toFloat() * sheenAmt
        return softLimitSample(airOut + sheen)
    }
}

/**
 * Real-time Dynamic EQ band (sidechain peaking suppressor):
 * Measures energy in a target frequency band and smoothly cuts harsh/muddy peaks
 * only when they exceed thresholdDb — zero latency, low CPU, zipper-free.
 */
class DynamicEqBand(private val sampleRate: Int) {
    private val sidechain = BiquadFilter()
    private val eqFilter = BiquadFilter()
    private var env = 0f
    private var currentCutDb = 0f
    private var lastFreq = -1f
    private var lastQ = -1f
    private var blockCounter = 0
    private val attackCoeff = kotlin.math.exp(-1.0 / (0.004 * sampleRate)).toFloat()
    private val releaseCoeff = kotlin.math.exp(-1.0 / (0.075 * sampleRate)).toFloat()

    fun reset() {
        sidechain.reset()
        eqFilter.reset()
        env = 0f
        currentCutDb = 0f
        blockCounter = 0
    }

    fun process(input: Float, freqHz: Float, thresholdDb: Float, maxCutDb: Float, q: Float): Float {
        val f = freqHz.coerceIn(120f, 6500f)
        val qv = q.coerceIn(0.7f, 4.0f)
        if (kotlin.math.abs(f - lastFreq) > 1.0f || kotlin.math.abs(qv - lastQ) > 0.05f) {
            lastFreq = f
            lastQ = qv
            // Band-pass approximation using high-pass + low-pass behavior via peaking focus
            sidechain.setPeaking(sampleRate.toFloat(), f, 12f, qv)
            eqFilter.setPeaking(sampleRate.toFloat(), f, currentCutDb, qv)
        }

        val det = kotlin.math.abs(sidechain.process(input) - input)
        env = if (det > env) {
            attackCoeff * env + (1f - attackCoeff) * det
        } else {
            releaseCoeff * env + (1f - releaseCoeff) * det
        }

        if (++blockCounter >= 8) {
            blockCounter = 0
            val envDb = if (env > 1e-6f) 20f * kotlin.math.log10(env) else -96f
            val over = (envDb - thresholdDb).coerceAtLeast(0f)
            val targetCut = -(over * 0.65f).coerceIn(0f, maxCutDb.coerceIn(1f, 14f))
            currentCutDb += (targetCut - currentCutDb) * 0.25f
            eqFilter.setPeaking(sampleRate.toFloat(), f, currentCutDb, qv)
        }

        return eqFilter.process(input)
    }
}

/**
 * Analog-voiced Delay/Echo line with smoothed fractional delay time (no clicks on BPM changes)
 * and band-limited feedback (HPF ~210 Hz + LPF ~4.4 kHz).
 */
class EchoDelay(private val sampleRate: Int, maxDelayMs: Int = 650) {
    private val buffer = FloatArray((sampleRate * maxDelayMs / 1000).coerceAtLeast(1024))
    private var writeIndex = 0
    private var lpState = 0f
    private var hpState = 0f
    private var smoothDelaySamples = (260f * sampleRate / 1000f)
    private val lpCoeff = exp(-2.0 * PI * 4400.0 / sampleRate).toFloat()
    private val hpCoeff = exp(-2.0 * PI * 210.0 / sampleRate).toFloat()

    fun reset() {
        buffer.fill(0f)
        writeIndex = 0
        lpState = 0f
        hpState = 0f
    }

    fun process(input: Float, delayMs: Int, feedback: Float): Float {
        val targetSamples = (delayMs.coerceIn(60, 600) * sampleRate / 1000f)
            .coerceIn(2f, (buffer.size - 2).toFloat())
        smoothDelaySamples += (targetSamples - smoothDelaySamples) * 0.0025f

        var readPos = writeIndex - smoothDelaySamples
        while (readPos < 0f) readPos += buffer.size
        val i0 = readPos.toInt() % buffer.size
        val i1 = (i0 + 1) % buffer.size
        val frac = readPos - floor(readPos.toDouble()).toFloat()
        val delayed = buffer[i0] + (buffer[i1] - buffer[i0]) * frac

        // Warm band-limited feedback (analog tape/BBD feel)
        lpState = lpState * lpCoeff + delayed * (1f - lpCoeff)
        hpState = hpState * hpCoeff + lpState * (1f - hpCoeff)
        val filtered = lpState - hpState

        val fb = feedback.coerceIn(0f, 0.78f)
        buffer[writeIndex] = softLimitSample(input + filtered * fb)

        if (++writeIndex >= buffer.size) writeIndex = 0
        return delayed
    }
}

/**
 * Complementary split-band vocal De-Esser (~6.6 kHz sibilance detector).
 * Reduces harsh "s/sh/t" bursts with zero phase distortion when idle.
 */
class VocalDeEsser(sampleRate: Float) {
    private val detHp = BiquadFilter()
    private val lpCoeff = exp(-2.0 * PI * 5200.0 / sampleRate).toFloat()
    private var lpState = 0f
    private var env = 0f
    private var grSmooth = 1f
    private val atk = exp(-1.0 / (0.0012 * sampleRate)).toFloat()
    private val rel = exp(-1.0 / (0.042 * sampleRate)).toFloat()

    init {
        detHp.setHighPass(sampleRate, 6200f, 0.9f)
    }

    fun reset() {
        detHp.reset()
        lpState = 0f
        env = 0f
        grSmooth = 1f
    }

    fun process(input: Float, amount: Float): Float {
        if (amount <= 0.01f) return input
        val amt = amount.coerceIn(0f, 1f)
        val sib = detHp.process(input)
        val lvl = abs(sib)
        env = if (lvl > env) atk * env + (1f - atk) * lvl else rel * env + (1f - rel) * lvl
        val threshold = 0.068f * (1.12f - amt * 0.80f)
        val targetGr = if (env > threshold) {
            val over = (env - threshold) / (threshold + 1e-4f)
            (1f / (1f + over * (1.2f + amt * 2.6f))).coerceIn(0.25f, 1f)
        } else 1f
        val c = if (targetGr < grSmooth) atk else rel
        grSmooth = c * grSmooth + (1f - c) * targetGr

        lpState = lpState * lpCoeff + input * (1f - lpCoeff)
        val hiBand = input - lpState
        return lpState + hiBand * grSmooth
    }
}

/**
 * Transparent vocal Clarity & Air Exciter (~3.5 kHz high-passed subtle harmonic enhancer).
 */
class VocalClarityExciter(sampleRate: Float) {
    private val hp = BiquadFilter()
    init {
        hp.setHighPass(sampleRate, 3500f, 0.707f)
    }
    fun reset() { hp.reset() }
    fun process(input: Float, amount: Float): Float {
        if (amount <= 0.01f) return input
        val amt = amount.coerceIn(0f, 1f)
        val hi = hp.process(input)
        val drive = 1.15f + amt * 1.9f
        val sat = tanh((hi * drive).toDouble()).toFloat() * (0.58f / (0.65f + amt * 0.35f))
        return input + (sat - hi * 0.25f) * (amt * 0.48f)
    }
}

/**
 * Stereo cross-feedback Ping-Pong Delay with smoothed fractional delay time
 * and band-limited analog feedback (HPF ~210 Hz + LPF ~4.4 kHz).
 */
class PingPongDelay(private val sampleRate: Int, maxDelayMs: Int = 950) {
    private val maxSamples = (sampleRate * maxDelayMs / 1000).coerceAtLeast(1024)
    private val bufL = FloatArray(maxSamples)
    private val bufR = FloatArray(maxSamples)
    private var writeIdx = 0
    private var lpL = 0f
    private var lpR = 0f
    private var hpL = 0f
    private var hpR = 0f
    private var smoothDelaySamples = (320f * sampleRate / 1000f)
    private val lpCoeff = exp(-2.0 * PI * 4400.0 / sampleRate).toFloat()
    private val hpCoeff = exp(-2.0 * PI * 210.0 / sampleRate).toFloat()

    fun reset() {
        bufL.fill(0f)
        bufR.fill(0f)
        writeIdx = 0
        lpL = 0f; lpR = 0f; hpL = 0f; hpR = 0f
    }

    fun processStereo(input: Float, delayMs: Int, feedback: Float, spread: Float, outPair: FloatArray) {
        val targetSamples = (delayMs.coerceIn(60, 900) * sampleRate / 1000f)
            .coerceIn(2f, (maxSamples - 2).toFloat())
        smoothDelaySamples += (targetSamples - smoothDelaySamples) * 0.0025f

        var readPos = writeIdx - smoothDelaySamples
        while (readPos < 0f) readPos += maxSamples
        val i0 = readPos.toInt() % maxSamples
        val i1 = (i0 + 1) % maxSamples
        val frac = readPos - floor(readPos.toDouble()).toFloat()

        val dL = bufL[i0] + (bufL[i1] - bufL[i0]) * frac
        val dR = bufR[i0] + (bufR[i1] - bufR[i0]) * frac

        lpL = lpL * lpCoeff + dL * (1f - lpCoeff)
        hpL = hpL * hpCoeff + lpL * (1f - hpCoeff)
        lpR = lpR * lpCoeff + dR * (1f - lpCoeff)
        hpR = hpR * hpCoeff + lpR * (1f - hpCoeff)

        val fb = feedback.coerceIn(0f, 0.80f)
        bufL[writeIdx] = softLimitSample(input + (lpR - hpR) * fb)
        bufR[writeIdx] = softLimitSample((lpL - hpL) * fb)

        if (++writeIdx >= maxSamples) writeIdx = 0

        val sp = spread.coerceIn(0f, 1f)
        val mono = (dL + dR) * 0.5f
        outPair[0] = mono + (dL - mono) * sp
        outPair[1] = mono + (dR - mono) * sp
    }
}

/**
 * Lush stereo vocal Chorus (dual quadrature LFO modulated delay lines).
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

        val sL = sin(phase.toDouble()).toFloat()
        val sR = cos(phase.toDouble()).toFloat()
        val dL = ((baseDelayMs + sL * modMs) * sampleRate / 1000f).coerceIn(2f, (maxSamples - 2).toFloat())
        val dR = ((baseDelayMs + sR * modMs) * sampleRate / 1000f).coerceIn(2f, (maxSamples - 2).toFloat())

        outPair[0] = readInterp(dL)
        outPair[1] = readInterp(dR)

        if (++writeIdx >= maxSamples) writeIdx = 0
        phase += (2.0 * PI * r / sampleRate).toFloat()
        val twoPi = (2.0 * PI).toFloat()
        if (phase >= twoPi) phase -= twoPi
    }

    private fun readInterp(delaySamples: Float): Float {
        var idx = writeIdx - delaySamples
        while (idx < 0f) idx += maxSamples
        val i0 = idx.toInt() % maxSamples
        val i1 = (i0 + 1) % maxSamples
        val frac = idx - floor(idx.toDouble()).toFloat()
        return buf[i0] + (buf[i1] - buf[i0]) * frac
    }
}

/**
 * Stereo Widener using micro-Haas stereo decorrelation + Mid/Side matrix.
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
        if (++idx >= haasSize) idx = 0

        val pseudoSide = (delayed - mid) * 0.42f
        val side = sideBase + pseudoSide * (min(w, 1.6f) * 0.55f)
        outPair[0] = softLimitSample(mid + side * w)
        outPair[1] = softLimitSample(mid - side * w)
    }
}
