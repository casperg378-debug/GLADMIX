package com.lotus.mixmobile

/**
 * JNI bridge for GLADMIX's upgraded native C++17 DSP, 7-Band EQ, RTA,
 * Stereo Smart Diatonic Vocal Harmony, and Stereo Music Karaoke DSP (`libgladmix_dsp.so`).
 * Falls back safely to Kotlin DSP if the native library cannot be loaded on a device ABI.
 */
object NativeDsp {
    val isLoaded: Boolean = try {
        System.loadLibrary("gladmix_dsp")
        true
    } catch (_: Throwable) {
        false
    }

    fun init(sampleRate: Int) {
        if (!isLoaded) return
        try { nativeInit(sampleRate) } catch (_: Throwable) {}
    }

    fun reset() {
        if (!isLoaded) return
        try { nativeReset() } catch (_: Throwable) {}
    }

    fun syncFilters(ch: ChannelState) {
        if (!isLoaded) return
        try {
            nativeSyncFilters(
                ch.hpfFreq,
                ch.eqSubFreq, ch.eqSubDb,
                ch.eqLowFreq, ch.eqLowDb,
                ch.eqLowMidFreq, ch.eqLowMidDb,
                ch.eqMidFreq, ch.eqMidDb,
                ch.eqUpperMidFreq, ch.eqUpperMidDb,
                ch.eqPresFreq, ch.eqPresenceDb,
                ch.eqHighFreq, ch.eqHighDb
            )
            nativeSyncFilterQ(
                ch.eqSubQ, ch.eqLowQ, ch.eqLowMidQ, ch.eqMidQ,
                ch.eqUpperMidQ, ch.eqPresQ, ch.eqHighQ
            )
        } catch (_: Throwable) {}
    }

    fun processVocalBlock(
        buffer: FloatArray,
        count: Int,
        preampGainLin: Float,
        ch: ChannelState
    ) {
        if (!isLoaded || count <= 0) return
        nativeProcessVocalBlock(
            buffer, count, preampGainLin,
            ch.hpfEnabled, ch.eqEnabled,
            ch.clarityEnabled, ch.clarityAmount,
            ch.gateEnabled, ch.gateThreshold,
            ch.deEsserEnabled, ch.deEsserAmount,
            ch.compEnabled, ch.compThresholdDb, ch.compRatio, ch.compMakeupDb
        )
    }

    fun getCompGrDb(): Float {
        if (!isLoaded) return 0f
        return try { nativeGetCompGrDb() } catch (_: Throwable) { 0f }
    }

    fun isGateClosed(): Boolean {
        if (!isLoaded) return false
        return try { nativeIsGateClosed() } catch (_: Throwable) { false }
    }

    fun getRtaLevels(out: FloatArray) {
        if (!isLoaded || out.size < 7) return
        try { nativeGetRtaLevels(out) } catch (_: Throwable) {}
    }

    // ==================== NATIVE SMART HARMONY ====================
    fun resetHarmony() {
        if (!isLoaded) return
        try { nativeHarmonyReset() } catch (_: Throwable) {}
    }

    fun processHarmonyBlock(
        inMono: FloatArray,
        outL: FloatArray,
        outR: FloatArray,
        count: Int,
        mode: Int,
        keyRoot: Int,
        scaleType: Int,
        tone01: Float,
        spread01: Float,
        humanize01: Float
    ) {
        if (!isLoaded || count <= 0) return
        nativeHarmonyProcessBlock(
            inMono, outL, outR, count,
            mode, keyRoot, scaleType,
            tone01, spread01, humanize01
        )
    }

    fun getHarmonyDetectedHz(): Float {
        if (!isLoaded) return 0f
        return try { nativeGetHarmonyDetectedHz() } catch (_: Throwable) { 0f }
    }

    fun getHarmonyTargetSemi(): Int {
        if (!isLoaded) return 0
        return try { nativeGetHarmonyTargetSemi() } catch (_: Throwable) { 0 }
    }

    // ==================== NATIVE STEREO MUSIC EQ ====================
    fun initMusic(sampleRate: Int) {
        if (!isLoaded) return
        try { nativeMusicInit(sampleRate) } catch (_: Throwable) {}
    }

    fun resetMusic() {
        if (!isLoaded) return
        try { nativeMusicReset() } catch (_: Throwable) {}
    }

    fun syncMusicEq(ch: ChannelState) {
        if (!isLoaded) return
        try {
            nativeMusicSyncEq(
                ch.eqSubFreq, ch.eqSubDb,
                ch.eqLowFreq, ch.eqLowDb,
                ch.eqLowMidFreq, ch.eqLowMidDb,
                ch.eqMidFreq, ch.eqMidDb,
                ch.eqUpperMidFreq, ch.eqUpperMidDb,
                ch.eqPresFreq, ch.eqPresenceDb,
                ch.eqHighFreq, ch.eqHighDb
            )
            nativeMusicSyncEqQ(
                ch.eqSubQ, ch.eqLowQ, ch.eqLowMidQ, ch.eqMidQ,
                ch.eqUpperMidQ, ch.eqPresQ, ch.eqHighQ
            )
        } catch (_: Throwable) {}
    }

    fun processMusicStereo(
        interleaved: FloatArray,
        frames: Int,
        gainLin: Float,
        eqEnabled: Boolean,
        vocalCut01: Float = 0f,
        bassPunch01: Float = 0f,
        stereoWidth: Float = 1.0f
    ) {
        if (!isLoaded || frames <= 0) return
        if (vocalCut01 > 0.01f || bassPunch01 > 0.01f || kotlin.math.abs(stereoWidth - 1.0f) > 0.01f) {
            nativeMusicProcessStereoEx(interleaved, frames, gainLin, eqEnabled, vocalCut01, bassPunch01, stereoWidth)
        } else {
            nativeMusicProcessStereo(interleaved, frames, gainLin, eqEnabled)
        }
    }

    private external fun nativeInit(sampleRate: Int)
    private external fun nativeReset()
    private external fun nativeSyncFilters(
        hpfFreq: Float,
        subF: Float, subDb: Float,
        lowF: Float, lowDb: Float,
        lmF: Float, lmDb: Float,
        midF: Float, midDb: Float,
        umF: Float, umDb: Float,
        prF: Float, prDb: Float,
        hiF: Float, hiDb: Float
    )
    private external fun nativeSyncFilterQ(
        q0: Float, q1: Float, q2: Float, q3: Float, q4: Float, q5: Float, q6: Float
    )
    private external fun nativeProcessVocalBlock(
        buffer: FloatArray,
        count: Int,
        gainLin: Float,
        hpfEn: Boolean,
        eqEn: Boolean,
        clarityEn: Boolean, clarityAmt: Float,
        gateEn: Boolean, gateThr: Float,
        deEssEn: Boolean, deEssAmt: Float,
        compEn: Boolean, compThrDb: Float, compRatio: Float, compMakeupDb: Float
    )
    private external fun nativeGetCompGrDb(): Float
    private external fun nativeIsGateClosed(): Boolean
    private external fun nativeGetRtaLevels(outArr: FloatArray)

    private external fun nativeHarmonyReset()
    private external fun nativeHarmonyProcessBlock(
        inMono: FloatArray,
        outL: FloatArray,
        outR: FloatArray,
        count: Int,
        mode: Int,
        keyRoot: Int,
        scaleType: Int,
        tone01: Float,
        spread01: Float,
        humanize01: Float
    )
    private external fun nativeGetHarmonyDetectedHz(): Float
    private external fun nativeGetHarmonyTargetSemi(): Int

    private external fun nativeMusicInit(sampleRate: Int)
    private external fun nativeMusicReset()
    private external fun nativeMusicSyncEq(
        subF: Float, subDb: Float,
        lowF: Float, lowDb: Float,
        lmF: Float, lmDb: Float,
        midF: Float, midDb: Float,
        umF: Float, umDb: Float,
        prF: Float, prDb: Float,
        hiF: Float, hiDb: Float
    )
    private external fun nativeMusicSyncEqQ(
        q0: Float, q1: Float, q2: Float, q3: Float, q4: Float, q5: Float, q6: Float
    )
    private external fun nativeMusicProcessStereo(
        interleaved: FloatArray,
        frames: Int,
        gainLin: Float,
        eqEn: Boolean
    )
    private external fun nativeMusicProcessStereoEx(
        interleaved: FloatArray,
        frames: Int,
        gainLin: Float,
        eqEn: Boolean,
        vocalCut01: Float,
        bassPunch01: Float,
        stereoWidth: Float
    )

    // ---- Native C++ AAudio Full-Duplex Low-Latency Engine (v1.2.0) ----
    fun aaudioStart(sampleRate: Int, bufferMode: Int, inputDeviceId: Int, outputDeviceId: Int): Boolean {
        if (!isLoaded) return false
        return try { nativeAaudioStart(sampleRate, bufferMode, inputDeviceId, outputDeviceId) } catch (_: Throwable) { false }
    }

    fun aaudioStop() {
        if (!isLoaded) return
        try { nativeAaudioStop() } catch (_: Throwable) {}
    }

    fun aaudioSyncParams(
        gainLin: Float,
        ch: ChannelState,
        masterGainL: Float,
        masterGainR: Float,
        reverbMix: Float,
        reverbRoom: Float,
        echoMix: Float,
        echoFeedback: Float,
        echoDelayMs: Float
    ) {
        if (!isLoaded) return
        try {
            nativeAaudioSyncParams(
                gainLin,
                ch.hpfEnabled, ch.eqEnabled,
                ch.clarityEnabled, ch.clarityAmount,
                ch.gateEnabled, ch.gateThreshold,
                ch.deEsserEnabled, ch.deEsserAmount,
                ch.compEnabled, ch.compThresholdDb, ch.compRatio, ch.compMakeupDb,
                ch.gain, ch.pan,
                masterGainL, masterGainR,
                ch.aux2FxSend, reverbMix, reverbRoom,
                ch.aux1Send, echoMix, echoFeedback, echoDelayMs
            )
        } catch (_: Throwable) {}
    }

    fun aaudioGetTelemetry(out: FloatArray) {
        if (!isLoaded || out.size < 4) return
        try { nativeAaudioGetTelemetry(out) } catch (_: Throwable) {}
    }

    private external fun nativeAaudioStart(sampleRate: Int, bufferMode: Int, inputDeviceId: Int, outputDeviceId: Int): Boolean
    private external fun nativeAaudioStop()
    private external fun nativeAaudioSyncParams(
        gainLin: Float,
        hpfEn: Boolean, eqEn: Boolean,
        clarityEn: Boolean, clarityAmt: Float,
        gateEn: Boolean, gateThr: Float,
        deEssEn: Boolean, deEssAmt: Float,
        compEn: Boolean, compThrDb: Float, compRatio: Float, compMakeupDb: Float,
        vocalGain: Float, vocalPan: Float,
        masterGainL: Float, masterGainR: Float,
        reverbSend: Float, reverbMix: Float, reverbRoom: Float,
        echoSend: Float, echoMix: Float, echoFeedback: Float, echoDelayMs: Float
    )
    private external fun nativeAaudioGetTelemetry(outArr: FloatArray)
}
