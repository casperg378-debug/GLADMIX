package com.lotus.mixmobile

/**
 * Lock-free parameter model for GLADMIX v0.3.0 mixer strips:
 * - Index 0: VOCAL (live microphone / USB audio input with full DSP + Harmony/Reverb/Delay sends)
 * - Index 1: YOUTUBE (YouTube music / karaoke WebView player level & mute/solo control)
 */
class ChannelState(
    val index: Int,
    var name: String,
    @Volatile var inputGainDb: Float = 0.0f,     // -12 .. +18 dB (preamp GAIN trim)
    @Volatile var aux1Send: Float = 0.20f,       // 0.0 .. 1.0 (AUX 1 monitor/sub)
    @Volatile var aux2FxSend: Float = 0.35f,     // 0.0 .. 1.0 (AUX 2 / FX send)
    @Volatile var gain: Float = 1.0f,            // 0.0 .. 1.8 (channel fader)
    @Volatile var pan: Float = 0.0f,             // -1.0 (L) .. 0.0 (C) .. +1.0 (R)
    @Volatile var muted: Boolean = false,
    @Volatile var solo: Boolean = false,
    @Volatile var hpfEnabled: Boolean = true,
    @Volatile var gateEnabled: Boolean = true,
    @Volatile var eqEnabled: Boolean = true,
    @Volatile var compEnabled: Boolean = true,
    @Volatile var deEsserEnabled: Boolean = true,
    @Volatile var deEsserAmount: Float = 0.35f,  // 0.0 .. 1.0
    @Volatile var harmonyEnabled: Boolean = true,
    @Volatile var reverbEnabled: Boolean = true,
    @Volatile var delayEnabled: Boolean = true,
    @Volatile var eqLowDb: Float = 0.0f,         // -12 .. +12 dB (120 Hz low-shelf)
    @Volatile var eqMidDb: Float = 0.0f,         // -12 .. +12 dB (1.2 kHz peaking)
    @Volatile var eqHighDb: Float = 0.0f,        // -12 .. +12 dB (8 kHz high-shelf)
    @Volatile var gateThreshold: Float = 0.003f, // 0.0 .. 0.05 linear
    @Volatile var compThresholdDb: Float = -18.0f, // -36 .. 0 dB
    @Volatile var compRatio: Float = 3.0f,       // 1.0 .. 8.0
    @Volatile var compMakeupDb: Float = 2.0f,    // 0 .. 12 dB
    @Volatile var reverbSend: Float = 0.24f,     // 0.0 .. 1.0
    @Volatile var echoSend: Float = 0.14f,       // 0.0 .. 1.0
    @Volatile var harmonySend: Float = 0.0f,     // 0.0 .. 1.0 (VOCAL harmony send)
    @Volatile var peakLevel: Float = 0.0f        // Meter output (0.0 .. 1.0+)
)
