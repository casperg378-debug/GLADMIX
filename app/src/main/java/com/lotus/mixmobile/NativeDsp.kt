package com.lotus.mixmobile

/**
 * JNI bridge for GLADMIX's native C++17 DSP & 7-Band EQ engine (`libgladmix_dsp.so`).
 * Provides both mono vocal DSP chain AND stereo 7-band Music EQ for local audio files.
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
        } catch (_: Throwable) {}
    }

    fun processVocalBlock(
        buffer: FloatArray,
        count: Int,
        gainLin: Float,
        ch: ChannelState
    ) {
        if (!isLoaded || count <= 0) return
        nativeProcessVocalBlock(
            buffer, count, gainLin,
            ch.hpfEnabled, ch.eqEnabled,
            ch.clarityEnabled, ch.clarityAmount,
            ch.gateEnabled, ch.gateThreshold,
            ch.deEsserEnabled, ch.deEsserAmount,
            ch.compEnabled, ch.compThresholdDb, ch.compRatio, ch.compMakeupDb
        )
    }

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
        } catch (_: Throwable) {}
    }

    fun processMusicStereo(
        interleaved: FloatArray,
        frames: Int,
        gainLin: Float,
        eqEnabled: Boolean
    ) {
        if (!isLoaded || frames <= 0) return
        nativeMusicProcessStereo(interleaved, frames, gainLin, eqEnabled)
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
    private external fun nativeMusicProcessStereo(
        interleaved: FloatArray,
        frames: Int,
        gainLin: Float,
        eqEn: Boolean
    )
}
