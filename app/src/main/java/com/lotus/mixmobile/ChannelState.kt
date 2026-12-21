package com.lotus.mixmobile

/**
 * Lock-free parameter model for GLADMIX v0.8.0 mixer strips:
 * - Index 0: VOCAL (live microphone / USB audio input; all plugins start OFF/empty for user selection)
 * - Index 1: MUSIC ST (music/karaoke strip)
 * - Index 2: FX SEND (master FX return bus)
 */
class ChannelState(
    val index: Int,
    var name: String,
    @Volatile var inputGainDb: Float = 0.0f,     // -12 .. +18 dB (preamp GAIN trim)
    @Volatile var aux1Send: Float = 0.20f,       // 0.0 .. 1.0
    @Volatile var aux2FxSend: Float = 0.35f,     // 0.0 .. 1.0
    @Volatile var gain: Float = 1.0f,            // 0.0 .. 1.8 (channel fader)
    @Volatile var pan: Float = 0.0f,             // -1.0 (L) .. 0.0 (C) .. +1.0 (R)
    @Volatile var muted: Boolean = false,
    @Volatile var solo: Boolean = false,
    // All DSP modules start disabled (empty plugin rack) so user chooses EQ & FX freely
    @Volatile var hpfEnabled: Boolean = false,
    @Volatile var hpfFreq: Float = 85.0f,        // 60 / 85 / 110 / 140 Hz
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
    // 7-Band Pro EQ (Flat by default until user shapes or picks a preset)
    @Volatile var eqSubDb: Float = 0.0f,         // -15 .. +15 dB (60 Hz sub low-shelf)
    @Volatile var eqLowDb: Float = 0.0f,         // -15 .. +15 dB (140 Hz warmth bell)
    @Volatile var eqLowMidDb: Float = 0.0f,      // -15 .. +15 dB (380 Hz anti-mud bell)
    @Volatile var eqMidDb: Float = 0.0f,         // -15 .. +15 dB (1.0 kHz body bell)
    @Volatile var eqUpperMidDb: Float = 0.0f,    // -15 .. +15 dB (2.4 kHz articulation bell)
    @Volatile var eqPresenceDb: Float = 0.0f,    // -15 .. +15 dB (4.5 kHz clarity bell)
    @Volatile var eqHighDb: Float = 0.0f,        // -15 .. +15 dB (10.0 kHz air high-shelf)
    @Volatile var eqSubFreq: Float = 60.0f,
    @Volatile var eqLowFreq: Float = 140.0f,
    @Volatile var eqLowMidFreq: Float = 380.0f,
    @Volatile var eqMidFreq: Float = 1000.0f,
    @Volatile var eqUpperMidFreq: Float = 2400.0f,
    @Volatile var eqPresFreq: Float = 4500.0f,
    @Volatile var eqHighFreq: Float = 10000.0f,
    @Volatile var gateThreshold: Float = 0.004f, // 0.0 .. 0.05 linear
    @Volatile var compThresholdDb: Float = -18.0f, // -36 .. 0 dB
    @Volatile var compRatio: Float = 3.0f,       // 1.0 .. 8.0
    @Volatile var compMakeupDb: Float = 2.0f,    // 0 .. 12 dB
    @Volatile var reverbSend: Float = 0.24f,     // 0.0 .. 1.0
    @Volatile var echoSend: Float = 0.16f,       // 0.0 .. 1.0
    @Volatile var pingPongSend: Float = 0.20f,   // 0.0 .. 1.0
    @Volatile var harmonySend: Float = 0.0f,     // 0.0 .. 1.0
    @Volatile var peakLevel: Float = 0.0f        // Meter output (0.0 .. 1.0+)
)
