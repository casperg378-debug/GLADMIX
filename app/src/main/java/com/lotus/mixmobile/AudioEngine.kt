package com.lotus.mixmobile

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Process
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * GLADMIX MOBILE v0.3.0 Real-Time Vocal + YouTube Digital Mixer Engine.
 * - Adaptive native sample rate (48 kHz preferred, falls back safely to device rate such as 44.1 kHz).
 * - Channel 1 (VOCAL): live hardware/USB mic through HPF -> 3-Band EQ -> Gate -> Compressor
 *   plus parallel sends to Harmony (pitch shifter), Reverb (stereo Schroeder), and Delay (feedback-safe).
 * - Channel 2 (YOUTUBE): controls embedded YouTube WebView player level/mute/solo in sync with mixer.
 * - Soft limiter (tanh) prevents clipping on Android speakers/headphones.
 */
class AudioEngine(private val context: Context) {

    val sampleRate: Int = detectOptimalSampleRate(context)

    val channels = Array(3) { i ->
        when (i) {
            0 -> ChannelState(
                index = 0,
                name = "VOCAL",
                gain = 1.12f,
                pan = 0.0f,
                hpfEnabled = false,
                eqLowDb = 0.0f,
                eqMidDb = 0.0f,
                eqHighDb = 0.0f,
                gateThreshold = 0.012f,
                compThresholdDb = -18.0f,
                compRatio = 3.5f,
                compMakeupDb = 3.0f,
                reverbSend = 0.26f,
                echoSend = 0.14f,
                harmonySend = 0.28f
            )
            1 -> ChannelState(
                index = 1,
                name = "MUSIC ST",
                gain = 0.85f,
                pan = 0.0f,
                hpfEnabled = false,
                eqLowDb = 0.0f,
                eqMidDb = 0.0f,
                eqHighDb = 0.0f,
                gateThreshold = 0.0f,
                compThresholdDb = 0.0f,
                compRatio = 1.0f,
                compMakeupDb = 0.0f,
                reverbSend = 0.0f,
                echoSend = 0.0f,
                harmonySend = 0.0f
            )
            else -> ChannelState(
                index = 2,
                name = "FX SEND",
                gain = 1.0f,
                pan = 0.0f,
                hpfEnabled = false,
                eqLowDb = 0.0f,
                eqMidDb = 0.0f,
                eqHighDb = 0.0f,
                gateThreshold = 0.0f,
                compThresholdDb = 0.0f,
                compRatio = 1.0f,
                compMakeupDb = 0.0f,
                reverbSend = 0.65f,
                echoSend = 0.45f,
                harmonySend = 0.50f
            )
        }
    }

    // Master & FX bus controls
    @Volatile var masterGainL: Float = 1.0f
    @Volatile var masterGainR: Float = 1.0f
    var masterGain: Float
        get() = (masterGainL + masterGainR) * 0.5f
        set(v) { masterGainL = v; masterGainR = v }
    @Volatile var reverbMix: Float = 0.28f
    @Volatile var reverbRoomSize: Float = 0.55f
    @Volatile var echoMix: Float = 0.20f
    @Volatile var echoFeedback: Float = 0.32f
    @Volatile var echoDelayMs: Int = 260
    @Volatile var pingPongMix: Float = 0.26f
    @Volatile var pingPongFeedback: Float = 0.40f
    @Volatile var pingPongDelayMs: Int = 320
    @Volatile var pingPongSpread: Float = 0.85f
    @Volatile var chorusMix: Float = 0.25f
    @Volatile var chorusRateHz: Float = 1.2f
    @Volatile var chorusDepth: Float = 0.55f
    @Volatile var widenerWidth: Float = 1.25f
    @Volatile var harmonyMix: Float = 0.35f
    @Volatile var harmonyMode: Int = 0 // 0=+3rd, 1=-3rd, 2=+5th, 3=OCT+, 4=DUO
    @Volatile var bufferMode: Int = 1  // 0=ULTRA, 1=LOW, 2=SAFE
    @Volatile var estimatedLatencyMs: Int = 0
        private set
    val rtaLevels = FloatArray(7)

    // Live metering values read by UI thread
    @Volatile var outputPeakL: Float = 0.0f
        private set
    @Volatile var outputPeakR: Float = 0.0f
        private set
    @Volatile var compGainReductionDb: Float = 0.0f
        private set
    @Volatile var vocalGateClosed: Boolean = false
        private set

    // Preferred USB/external device selection
    @Volatile var preferredInputDevice: AudioDeviceInfo? = null
    @Volatile var preferredOutputDevice: AudioDeviceInfo? = null

    private val running = AtomicBoolean(false)
    val isRunning: Boolean
        get() = running.get()

    private var worker: Thread? = null
    private var recorder: AudioRecord? = null
    private var player: AudioTrack? = null

    // Vocal DSP blocks
    private val hpf = BiquadFilter()
    private val eqSub = BiquadFilter()
    private val eqLow = BiquadFilter()
    private val eqLowMid = BiquadFilter()
    private val eqMid = BiquadFilter()
    private val eqUpperMid = BiquadFilter()
    private val eqPres = BiquadFilter()
    private val eqHigh = BiquadFilter()
    private val clarityExciter = VocalClarityExciter(sampleRate.toFloat())
    private val gate = SmoothNoiseGate(sampleRate.toFloat())
    private val comp = VocalCompressor(sampleRate.toFloat())
    private val deEsser = VocalDeEsser(sampleRate.toFloat())

    // Shared FX buses
    private val harmony = VocalHarmony(sampleRate)
    private val reverbL = VocalReverb(sampleRate)
    private val reverbR = VocalReverb(sampleRate + 37)
    private val echo = EchoDelay(sampleRate, maxDelayMs = 650)
    private val pingPong = PingPongDelay(sampleRate, maxDelayMs = 950)
    private val ppOutPair = FloatArray(2)
    private val chorus = VocalChorus(sampleRate)
    private val chOutPair = FloatArray(2)
    private val widener = StereoWidener(sampleRate)
    private val wdOutPair = FloatArray(2)

    private var vocalNativeBuf = FloatArray(1024)
    val isNativeDspActive: Boolean get() = NativeDsp.isLoaded

    init {
        NativeDsp.init(sampleRate)
        syncFilters(0)
    }

    private fun detectOptimalSampleRate(ctx: Context): Int {
        return try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val prop = am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
            if (prop == 44100 || prop == 48000) prop else 48000
        } catch (_: Exception) {
            48000
        }
    }

    fun syncFilters(channelIndex: Int) {
        if (channelIndex != 0) return
        val ch = channels[0]
        val sr = sampleRate.toFloat()
        hpf.setHighPass(sr, ch.hpfFreq.coerceIn(40f, 220f), 0.707f)
        eqSub.setLowShelf(sr, ch.eqSubFreq.coerceIn(30f, 120f), ch.eqSubDb, 0.707f)
        eqLow.setPeaking(sr, ch.eqLowFreq.coerceIn(70f, 280f), ch.eqLowDb, 1.1f)
        eqLowMid.setPeaking(sr, ch.eqLowMidFreq.coerceIn(180f, 750f), ch.eqLowMidDb, 1.35f)
        eqMid.setPeaking(sr, ch.eqMidFreq.coerceIn(550f, 2000f), ch.eqMidDb, 1.1f)
        eqUpperMid.setPeaking(sr, ch.eqUpperMidFreq.coerceIn(1300f, 4000f), ch.eqUpperMidDb, 1.3f)
        eqPres.setPeaking(sr, ch.eqPresFreq.coerceIn(2400f, 7500f), ch.eqPresenceDb, 1.25f)
        eqHigh.setHighShelf(sr, ch.eqHighFreq.coerceIn(6000f, 16500f), ch.eqHighDb, 0.707f)
        NativeDsp.syncFilters(ch)
    }

    fun getAvailableInputDevices(): List<AudioDeviceInfo> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return am.getDevices(AudioManager.GET_DEVICES_INPUTS).toList()
    }

    fun getAvailableOutputDevices(): List<AudioDeviceInfo> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
    }

    fun applyPreferredInputDevice(device: AudioDeviceInfo?) {
        preferredInputDevice = device
        try {
            recorder?.preferredDevice = device
        } catch (_: Throwable) {
            // Safe fallback if recorder is not yet initialized or released
        }
    }

    fun applyPreferredOutputDevice(device: AudioDeviceInfo?) {
        preferredOutputDevice = device
        try {
            player?.preferredDevice = device
        } catch (_: Throwable) {
            // Safe fallback if output player is not yet initialized or released
        }
    }

    private fun buildBestAudioRecord(inBufBytes: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.UNPROCESSED,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (src in sources) {
            try {
                val rec = AudioRecord.Builder()
                    .setAudioSource(src)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(inBufBytes)
                    .build()
                if (rec.state == AudioRecord.STATE_INITIALIZED) {
                    return rec
                }
                rec.release()
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun start(): Boolean {
        if (running.get()) return true

        val inMin = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val outMin = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (inMin <= 0 || outMin <= 0) return false

        val (inBufBytes, outBufBytes, activeBlockSize) = when (bufferMode) {
            0 -> Triple(max(inMin, 512), max(outMin, 1024), 128)        // ULTRA
            1 -> Triple(max(inMin, 1024), max(outMin, 2048), 256)       // LOW
            else -> Triple(max(inMin, 2048) * 2, max(outMin, 4096) * 2, 512) // SAFE
        }
        val inMs = (inBufBytes / 2f) * 1000f / sampleRate
        val outMs = (outBufBytes / 4f) * 1000f / sampleRate
        estimatedLatencyMs = (inMs + outMs).toInt()

        return try {
            val effectiveInput = buildBestAudioRecord(inBufBytes) ?: return false

            val output = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(outBufBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()

            if (output.state != AudioTrack.STATE_INITIALIZED) {
                effectiveInput.release()
                output.release()
                return false
            }

            preferredInputDevice?.let { effectiveInput.preferredDevice = it }
            preferredOutputDevice?.let { output.preferredDevice = it }

            resetDspStates()

            recorder = effectiveInput
            player = output
            running.set(true)

            effectiveInput.startRecording()
            output.play()

            worker = Thread({
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
                val blockSize = activeBlockSize
                val inSamples = ShortArray(blockSize)
                val outStereo = ShortArray(blockSize * 2)

                while (running.get()) {
                    val count = effectiveInput.read(inSamples, 0, blockSize)
                    if (count <= 0) continue

                    val anySolo = channels.any { it.solo }
                    var blockPeakL = 0f
                    var blockPeakR = 0f
                    var ch0Peak = 0f

                    val ch0 = channels[0]
                    val ch0Audible = !ch0.muted && (!anySolo || ch0.solo)
                    val angle0 = (ch0.pan.coerceIn(-1f, 1f) + 1f) * (PI.toFloat() * 0.25f)
                    val panL0 = cos(angle0)
                    val panR0 = sin(angle0)

                    val mGainL = masterGainL
                    val mGainR = masterGainR
                    val preampLin = 10.0.pow((ch0.inputGainDb / 20.0)).toFloat()
                    val revMix = reverbMix
                    val revRoom = reverbRoomSize
                    val dlyMix = echoMix
                    val dlyFb = echoFeedback
                    val dlyMs = echoDelayMs
                    val ppMix = pingPongMix
                    val ppFb = pingPongFeedback
                    val ppMs = pingPongDelayMs
                    val ppSpread = pingPongSpread
                    val chMix = chorusMix
                    val chRate = chorusRateHz
                    val chDepth = chorusDepth
                    val wdWidth = widenerWidth
                    val hrmMix = harmonyMix
                    val hrmMode = harmonyMode

                    val useNativeVocal = NativeDsp.isLoaded
                    if (useNativeVocal) {
                        if (vocalNativeBuf.size < count) vocalNativeBuf = FloatArray(count)
                        for (i in 0 until count) {
                            vocalNativeBuf[i] = inSamples[i] / 32768f
                        }
                        NativeDsp.processVocalBlock(vocalNativeBuf, count, preampLin * ch0.gain, ch0)
                    }

                    for (i in 0 until count) {
                        var dry = if (useNativeVocal) vocalNativeBuf[i] else inSamples[i] / 32768f

                        if (!useNativeVocal) {
                            // Kotlin fallback DSP chain
                            dry *= preampLin * ch0.gain
                            if (ch0.hpfEnabled) dry = hpf.process(dry)
                            if (ch0.eqEnabled) {
                                dry = eqSub.process(dry)
                                dry = eqLow.process(dry)
                                dry = eqLowMid.process(dry)
                                dry = eqMid.process(dry)
                                dry = eqUpperMid.process(dry)
                                dry = eqPres.process(dry)
                                dry = eqHigh.process(dry)
                            }
                            if (ch0.clarityEnabled) dry = clarityExciter.process(dry, ch0.clarityAmount)
                            if (ch0.gateEnabled) dry = gate.process(dry, ch0.gateThreshold)
                            if (ch0.deEsserEnabled) dry = deEsser.process(dry, ch0.deEsserAmount)
                            if (ch0.compEnabled) {
                                dry = comp.process(
                                    dry,
                                    thresholdDb = ch0.compThresholdDb,
                                    ratio = ch0.compRatio,
                                    makeupDb = ch0.compMakeupDb
                                )
                            }
                        }

                        if (ch0Audible) {
                            val ch0Abs = abs(dry)
                            if (ch0Abs > ch0Peak) ch0Peak = ch0Abs
                        }

                        var mixL = 0f
                        var mixR = 0f
                        var revSendSum = 0f
                        var dlySendSum = 0f
                        var ppSendSum = 0f
                        var hrmOut = 0f

                        val fxBus = channels[2]
                        val fxAudible = !fxBus.muted && (!anySolo || fxBus.solo)
                        val fxGain = if (fxAudible) fxBus.gain else 0f

                        if (ch0Audible) {
                            // Real-time vocal harmony bus controlled by FX SEND strip
                            if (ch0.harmonyEnabled && fxBus.harmonyEnabled && fxGain > 0.001f && hrmMix > 0.001f && fxBus.harmonySend > 0.001f) {
                                hrmOut = harmony.process(dry * fxBus.harmonySend, hrmMode) * hrmMix * fxGain
                            }
                            val vocalCombined = dry + hrmOut * 0.85f
                            mixL += vocalCombined * panL0
                            mixR += vocalCombined * panR0
                            val chFxScale = ch0.aux2FxSend.coerceIn(0f, 1.5f)
                            revSendSum += vocalCombined * fxBus.reverbSend * fxGain * chFxScale
                            dlySendSum += dry * fxBus.echoSend * fxGain * chFxScale
                            ppSendSum += dry * fxBus.pingPongSend * fxGain * chFxScale
                        }

                        // Shared FX Return Buses (Reverb & Delay)
                        val revOutL = if (fxBus.reverbEnabled && revMix > 0.001f) reverbL.process(revSendSum, revRoom) * revMix else 0f
                        val revOutR = if (fxBus.reverbEnabled && revMix > 0.001f) reverbR.process(revSendSum, revRoom) * revMix else 0f
                        val dlyOut = if ((ch0.delayEnabled || fxBus.delayEnabled) && dlyMix > 0.001f) echo.process(dlySendSum, dlyMs, dlyFb) * dlyMix else 0f
                        var ppL = 0f
                        var ppR = 0f
                        if ((ch0.pingPongEnabled || fxBus.pingPongEnabled) && ppMix > 0.001f) {
                            pingPong.processStereo(ppSendSum, ppMs, ppFb, ppSpread, ppOutPair)
                            ppL = ppOutPair[0] * ppMix
                            ppR = ppOutPair[1] * ppMix
                        }

                        // Vocal Stereo Chorus (vocal only)
                        var chL = 0f
                        var chR = 0f
                        if (ch0Audible && (ch0.chorusEnabled || fxBus.chorusEnabled) && chMix > 0.001f) {
                            chorus.processStereo(dry, chRate, chDepth, chOutPair)
                            chL = chOutPair[0] * chMix
                            chR = chOutPair[1] * chMix
                        }

                        var sumL = mixL + revOutL + dlyOut + ppL + chL
                        var sumR = mixR + revOutR + dlyOut + ppR + chR

                        // Stereo Widener (vocal bus only)
                        if (ch0Audible && (ch0.widenerEnabled || fxBus.widenerEnabled)) {
                            widener.processStereo(sumL, sumR, wdWidth, wdOutPair)
                            sumL = wdOutPair[0]
                            sumR = wdOutPair[1]
                        }

                        // Master Gain + Soft Limiter
                        val finalL = tanh((sumL * mGainL).toDouble()).toFloat()
                        val finalR = tanh((sumR * mGainR).toDouble()).toFloat()

                        val absL = abs(finalL)
                        val absR = abs(finalR)
                        if (absL > blockPeakL) blockPeakL = absL
                        if (absR > blockPeakR) blockPeakR = absR

                        val outIdx = i * 2
                        outStereo[outIdx] = (finalL * 32767f).toInt().toShort()
                        outStereo[outIdx + 1] = (finalR * 32767f).toInt().toShort()
                    }

                    val vLvl = if (ch0Audible) max(ch0Peak, channels[0].peakLevel * 0.76f) else 0f
                    channels[0].peakLevel = vLvl
                    if (ch0Audible && vLvl > 0.005f) {
                        val bW = floatArrayOf(0.55f, 0.78f, 0.85f, 1.0f, 0.92f, 0.80f, 0.62f)
                        val bG = floatArrayOf(ch0.eqSubDb, ch0.eqLowDb, ch0.eqLowMidDb, ch0.eqMidDb, ch0.eqUpperMidDb, ch0.eqPresenceDb, ch0.eqHighDb)
                        for (b in 0..6) {
                            val gainBoost = 10.0.pow((bG[b] * 0.025).toDouble()).toFloat()
                            val target = (vLvl * bW[b] * gainBoost * 1.35f).coerceIn(0f, 1f)
                            rtaLevels[b] = if (target > rtaLevels[b]) rtaLevels[b] * 0.35f + target * 0.65f else rtaLevels[b] * 0.80f + target * 0.20f
                        }
                    } else {
                        for (b in 0..6) rtaLevels[b] = rtaLevels[b] * 0.72f
                    }
                    outputPeakL = max(blockPeakL, outputPeakL * 0.75f)
                    outputPeakR = max(blockPeakR, outputPeakR * 0.75f)
                    compGainReductionDb = comp.lastGainReductionDb
                    vocalGateClosed = gate.isClosed

                    output.write(outStereo, 0, count * 2, AudioTrack.WRITE_BLOCKING)
                }
            }, "GladmixAudioEngine").apply { start() }

            true
        } catch (_: Exception) {
            stop()
            false
        }
    }

    fun getEffectiveYoutubeVolumePercent(): Int {
        val anySolo = channels.any { it.solo }
        val yt = channels[1]
        if (yt.muted || (anySolo && !yt.solo)) return 0
        return ((yt.gain * masterGain).coerceIn(0f, 1.0f) * 100f).toInt()
    }

    fun applyLiveDeviceRouting() {
        recorder?.let { it.preferredDevice = preferredInputDevice }
        player?.let { it.preferredDevice = preferredOutputDevice }
    }

    fun stop() {
        running.set(false)
        try {
            worker?.join(600)
        } catch (_: InterruptedException) {
        }
        worker = null
        try {
            recorder?.stop()
        } catch (_: Exception) {
        }
        try {
            player?.pause()
            player?.flush()
            player?.stop()
        } catch (_: Exception) {
        }
        recorder?.release()
        player?.release()
        recorder = null
        player = null
        outputPeakL = 0f
        outputPeakR = 0f
        compGainReductionDb = 0f
        channels.forEach { it.peakLevel = 0f }
    }

    private fun resetDspStates() {
        hpf.reset()
        eqSub.reset()
        eqLow.reset()
        eqLowMid.reset()
        eqMid.reset()
        eqUpperMid.reset()
        eqPres.reset()
        eqHigh.reset()
        clarityExciter.reset()
        gate.reset()
        comp.reset()
        deEsser.reset()
        harmony.reset()
        NativeDsp.reset()
        reverbL.reset()
        reverbR.reset()
        echo.reset()
        pingPong.reset()
        chorus.reset()
        widener.reset()
    }
}
