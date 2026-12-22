package com.lotus.mixmobile

/**
 * Lock-free parameter model for GLADMIX mixer strips:
 * - Index 0: VOCAL (live microphone / USB audio input; plugins toggleable freely)
 * - Index 1: MUSIC ST (YouTube & Local audio stereo strip with 7-band EQ, Vocal Cut, Bass Punch, Width)
 * - Index 2: FX SEND (master FX return bus)
 */
class ChannelState(
    val index: Int,
    var name: String,
    @Volatile var inputGainDb: Float = 0.0f,     // -12 .. +36 dB (preamp GAIN trim)
    @Volatile var aux1Send: Float = 0.20f,       // 0.0 .. 1.0
    @Volatile var aux2FxSend: Float = 0.35f,     // 0.0 .. 1.0
    @Volatile var gain: Float = 1.0f,            // 0.0 .. 1.8 (channel fader, post-DSP)
    @Volatile var pan: Float = 0.0f,             // -1.0 (L) .. 0.0 (C) .. +1.0 (R)
    @Volatile var muted: Boolean = false,
    @Volatile var solo: Boolean = false,
    // DSP modules
    @Volatile var hpfEnabled: Boolean = false,
    @Volatile var hpfFreq: Float = 85.0f,        // 40 .. 220 Hz
    @Volatile var gateEnabled: Boolean = false,
    @Volatile var eqEnabled: Boolean = false,
    @Volatile var compEnabled: Boolean = false,
    @Volatile var deEsserEnabled: Boolean = false,
    @Volatile var deEsserAmount: Float = 0.35f,  // 0.0 .. 1.0
    @Volatile var clarityEnabled: Boolean = false,
    @Volatile var clarityAmount: Float = 0.30f,  // 0.0 .. 1.0 (studio presence/air exciter)
    @Volatile var harmonyEnabled: Boolean = false,
    @Volatile var reverbEnabled: Boolean = false,
    @Volatile var delayEnabled: Boolean = false,
    @Volatile var pingPongEnabled: Boolean = false,
    @Volatile var chorusEnabled: Boolean = false,
    @Volatile var widenerEnabled: Boolean = false,
    // Dynamic EQ (band-specific real-time suppressor/tamer)
    @Volatile var dynEqEnabled: Boolean = false,
    @Volatile var dynEqFreqHz: Float = 320.0f,     // 120 .. 6500 Hz
    @Volatile var dynEqThresholdDb: Float = -18.0f,// -40 .. 0 dB
    @Volatile var dynEqMaxCutDb: Float = 6.0f,     // 1 .. 14 dB max cut
    @Volatile var dynEqQ: Float = 1.8f,            // 0.7 .. 4.0
    // 7-Band Pro Parametric EQ (Gains, Center Frequencies, and Q factors)
    @Volatile var eqSubDb: Float = 0.0f,         // -15 .. +15 dB (low-shelf)
    @Volatile var eqLowDb: Float = 0.0f,         // -15 .. +15 dB (warmth bell)
    @Volatile var eqLowMidDb: Float = 0.0f,      // -15 .. +15 dB (anti-mud bell)
    @Volatile var eqMidDb: Float = 0.0f,         // -15 .. +15 dB (body bell)
    @Volatile var eqUpperMidDb: Float = 0.0f,    // -15 .. +15 dB (articulation bell)
    @Volatile var eqPresenceDb: Float = 0.0f,    // -15 .. +15 dB (clarity bell)
    @Volatile var eqHighDb: Float = 0.0f,        // -15 .. +15 dB (air high-shelf)
    @Volatile var eqSubFreq: Float = 60.0f,
    @Volatile var eqLowFreq: Float = 140.0f,
    @Volatile var eqLowMidFreq: Float = 380.0f,
    @Volatile var eqMidFreq: Float = 1000.0f,
    @Volatile var eqUpperMidFreq: Float = 2400.0f,
    @Volatile var eqPresFreq: Float = 4500.0f,
    @Volatile var eqHighFreq: Float = 10000.0f,
    @Volatile var eqSubQ: Float = 0.707f,
    @Volatile var eqLowQ: Float = 1.1f,
    @Volatile var eqLowMidQ: Float = 1.35f,
    @Volatile var eqMidQ: Float = 1.1f,
    @Volatile var eqUpperMidQ: Float = 1.3f,
    @Volatile var eqPresQ: Float = 1.25f,
    @Volatile var eqHighQ: Float = 0.707f,
    // Music strip enhancements (used on CH 2 / MUSIC ST)
    @Volatile var musicVocalCut: Float = 0.0f,   // 0.0 .. 1.0 (karaoke M/S vocal suppressor)
    @Volatile var musicBassPunch: Float = 0.0f,  // 0.0 .. 1.0 (dynamic sub-bass enhancer)
    @Volatile var musicStereoWidth: Float = 1.0f,// 0.0 .. 1.8 (M/S width matrix)
    // Dynamics & FX sends
    @Volatile var gateThreshold: Float = 0.004f, // 0.0 .. 0.05 linear
    @Volatile var compThresholdDb: Float = -18.0f, // -36 .. 0 dB
    @Volatile var compRatio: Float = 3.0f,       // 1.0 .. 8.0
    @Volatile var compMakeupDb: Float = 2.0f,    // 0 .. 12 dB
    @Volatile var reverbSend: Float = 0.24f,     // 0.0 .. 1.0
    @Volatile var echoSend: Float = 0.16f,       // 0.0 .. 1.0
    @Volatile var pingPongSend: Float = 0.20f,   // 0.0 .. 1.0
    @Volatile var harmonySend: Float = 0.0f,     // 0.0 .. 1.0
    @Volatile var peakLevel: Float = 0.0f        // Meter output (0.0 .. 1.0+)
) {
    fun getEqGains(): FloatArray = floatArrayOf(
        eqSubDb, eqLowDb, eqLowMidDb, eqMidDb, eqUpperMidDb, eqPresenceDb, eqHighDb
    )

    fun getEqFreqs(): FloatArray = floatArrayOf(
        eqSubFreq, eqLowFreq, eqLowMidFreq, eqMidFreq, eqUpperMidFreq, eqPresFreq, eqHighFreq
    )

    fun getEqQs(): FloatArray = floatArrayOf(
        eqSubQ, eqLowQ, eqLowMidQ, eqMidQ, eqUpperMidQ, eqPresQ, eqHighQ
    )

    fun setEqArrays(gains: FloatArray, freqs: FloatArray? = null, qs: FloatArray? = null) {
        if (gains.size >= 7) {
            eqSubDb = gains[0].coerceIn(-15f, 15f)
            eqLowDb = gains[1].coerceIn(-15f, 15f)
            eqLowMidDb = gains[2].coerceIn(-15f, 15f)
            eqMidDb = gains[3].coerceIn(-15f, 15f)
            eqUpperMidDb = gains[4].coerceIn(-15f, 15f)
            eqPresenceDb = gains[5].coerceIn(-15f, 15f)
            eqHighDb = gains[6].coerceIn(-15f, 15f)
        }
        if (freqs != null && freqs.size >= 7) {
            eqSubFreq = freqs[0].coerceIn(30f, 160f)
            eqLowFreq = freqs[1].coerceIn(70f, 320f)
            eqLowMidFreq = freqs[2].coerceIn(180f, 800f)
            eqMidFreq = freqs[3].coerceIn(500f, 2200f)
            eqUpperMidFreq = freqs[4].coerceIn(1200f, 4500f)
            eqPresFreq = freqs[5].coerceIn(2400f, 8500f)
            eqHighFreq = freqs[6].coerceIn(5500f, 16500f)
        }
        if (qs != null && qs.size >= 7) {
            eqSubQ = qs[0].coerceIn(0.4f, 1.8f)
            eqLowQ = qs[1].coerceIn(0.4f, 5.0f)
            eqLowMidQ = qs[2].coerceIn(0.4f, 5.0f)
            eqMidQ = qs[3].coerceIn(0.4f, 5.0f)
            eqUpperMidQ = qs[4].coerceIn(0.4f, 5.0f)
            eqPresQ = qs[5].coerceIn(0.4f, 5.0f)
            eqHighQ = qs[6].coerceIn(0.4f, 1.8f)
        }
    }
}
