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
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * GLADMIX MOBILE v1.1.0 Real-Time Vocal + Music Digital Mixer Engine.
 * - Adaptive native sample rate (48 kHz preferred, falls back safely to 44.1 kHz).
 * - Channel 1 (VOCAL): Pre-fader DSP chain in Native C++17:
 *     Preamp Gain -> DC Blocker -> HPF -> Hysteresis Noise Gate -> 7-Band Parametric EQ (Freq/Gain/Q)
 *     -> Split-Band De-Esser -> Clarity/Air Exciter -> Soft-Knee Compressor -> Soft Limiter
 *   followed by Channel Fader, Stereo Smart Diatonic Vocal Harmony, Stereo Freeverb Reverb,
 *   Fractional-Delay Echo & Ping-Pong, Stereo Chorus, and Stereo Widener.
 * - Channel 2 (MUSIC ST): Synced YouTube WebView + Local MP3/WAV player through Native Stereo 7-Band EQ,
 *   Karaoke Vocal Cut (M/S), Dynamic Sub-Bass Punch, and M/S Stereo Width.
 * - Real 7-Band RTA spectrum, accurate GR dB readout, live Gate LED, and Harmony pitch telemetry.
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
                inputGainDb = 6.0f,
                compMakeupDb = 5.0f,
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
                harmonySend = 0.55f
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
    @Volatile var reverbMode: Int = 0 // 0=ROOM, 1=HALL, 2=PLATE, 3=BRIGHT ROOM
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

    // Upgraded Smart Stereo Vocal Harmony controls
    @Volatile var harmonyMix: Float = 0.35f
    @Volatile var harmonyMode: Int = 0        // 0..8 (+3rd,-3rd,+5th,OCT+,DUO,OCT-,DBL,CHOIR,WIDE5)
    @Volatile var harmonyKeyRoot: Int = -1    // -1=Fixed Chromatic, 0..11=C..B (Auto Diatonic Scale!)
    @Volatile var harmonyScaleType: Int = 0   // 0=Major, 1=Minor
    @Volatile var harmonyTone: Float = 0.50f  // 0.0=Warm .. 1.0=Bright
    @Volatile var harmonySpread: Float = 0.78f // 0.0=Mono .. 1.0=Wide Stereo
    @Volatile var harmonyHumanize: Float = 0.38f // 0.0=Tight .. 1.0=Lush detune & Haas

    @Volatile var bufferMode: Int = 1  // 0=ULTRA, 1=LOW, 2=SAFE
    @Volatile var estimatedLatencyMs: Int = 0
        private set
    val rtaLevels = FloatArray(7)

    // Live metering & telemetry values read by UI thread
    @Volatile var outputPeakL: Float = 0.0f
        private set
    @Volatile var outputPeakR: Float = 0.0f
        private set
    @Volatile var compGainReductionDb: Float = 0.0f
        private set
    @Volatile var vocalGateClosed: Boolean = false
        private set
    @Volatile var harmonyDetectedHz: Float = 0.0f
        private set
    @Volatile var harmonyTargetSemi: Int = 4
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

    // Vocal DSP blocks (Kotlin fallback when native library is unavailable)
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
    private val dynEqVocal = DynamicEqBand(sampleRate)

    // Shared FX buses
    private val harmonyFallback = VocalHarmony(sampleRate)
    private val hrmFallbackPair = FloatArray(2)
    private val reverbL = VocalReverb(sampleRate, stereoSpreadSamples = 0)
    private val reverbR = VocalReverb(sampleRate, stereoSpreadSamples = 23)
    private val echo = EchoDelay(sampleRate, maxDelayMs = 650)
    private val pingPong = PingPongDelay(sampleRate, maxDelayMs = 950)
    private val ppOutPair = FloatArray(2)
    private val chorus = VocalChorus(sampleRate)
    private val chOutPair = FloatArray(2)
    private val widener = StereoWidener(sampleRate)
    private val wdOutPair = FloatArray(2)

    // Pre-allocated native DSP buffers (zero GC on audio thread)
    private var vocalNativeBuf = FloatArray(1024)
    private var harmonyOutL = FloatArray(1024)
    private var harmonyOutR = FloatArray(1024)
    private val nativeRtaBuf = FloatArray(7)

    val isNativeDspActive: Boolean get() = NativeDsp.isLoaded
    @Volatile var useAaudio: Boolean = false
    @Volatile var directMonitorWetOnly: Boolean = false
    @Volatile var autoDuckEnabled: Boolean = false
    @Volatile var autoDuckDepthDb: Float = 6f
    @Volatile var autoDuckMultiplier: Float = 1.0f

    // Live Stereo 16-bit WAV Recorder (zero-blocking queue writer)
    @Volatile var isRecording: Boolean = false
    @Volatile var recordedBytes: Long = 0L
    private var recFile: File? = null
    private val recQueue = ConcurrentLinkedQueue<ByteArray>()
    private var recThread: Thread? = null
    @Volatile private var playbackCapture: AudioRecord? = null
    private var pbBuf = ShortArray(2048)
    @Volatile var isAaudioActive: Boolean = false
        private set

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
        eqSub.setLowShelf(sr, ch.eqSubFreq.coerceIn(30f, 160f), ch.eqSubDb, ch.eqSubQ.coerceIn(0.4f, 1.8f))
        eqLow.setPeaking(sr, ch.eqLowFreq.coerceIn(70f, 320f), ch.eqLowDb, ch.eqLowQ.coerceIn(0.4f, 5.0f))
        eqLowMid.setPeaking(sr, ch.eqLowMidFreq.coerceIn(180f, 800f), ch.eqLowMidDb, ch.eqLowMidQ.coerceIn(0.4f, 5.0f))
        eqMid.setPeaking(sr, ch.eqMidFreq.coerceIn(500f, 2200f), ch.eqMidDb, ch.eqMidQ.coerceIn(0.4f, 5.0f))
        eqUpperMid.setPeaking(sr, ch.eqUpperMidFreq.coerceIn(1200f, 4500f), ch.eqUpperMidDb, ch.eqUpperMidQ.coerceIn(0.4f, 5.0f))
        eqPres.setPeaking(sr, ch.eqPresFreq.coerceIn(2400f, 8500f), ch.eqPresenceDb, ch.eqPresQ.coerceIn(0.4f, 5.0f))
        eqHigh.setHighShelf(sr, ch.eqHighFreq.coerceIn(5500f, 16500f), ch.eqHighDb, ch.eqHighQ.coerceIn(0.4f, 1.8f))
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
        try { recorder?.preferredDevice = device } catch (_: Throwable) {}
    }

    fun applyPreferredOutputDevice(device: AudioDeviceInfo?) {
        preferredOutputDevice = device
        try { player?.preferredDevice = device } catch (_: Throwable) {}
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

        // v1.2.0: Try Native C++ AAudio exclusive low-latency full-duplex first
        if (useAaudio && NativeDsp.isLoaded) {
            val inDevId = preferredInputDevice?.id ?: -1
            val outDevId = preferredOutputDevice?.id ?: -1
            syncFilters(0)
            if (NativeDsp.aaudioStart(sampleRate, bufferMode, inDevId, outDevId)) {
                isAaudioActive = true
                running.set(true)
                val tele = FloatArray(4)
                worker = Thread({
                    while (running.get()) {
                        val ch0 = channels[0]
                        val fxBus = channels[2]
                        val anySolo = channels.any { it.solo }
                        val ch0Aud = !ch0.muted && (!anySolo || ch0.solo)
                        val preampLin = if (ch0Aud) 10.0.pow((ch0.inputGainDb / 20.0)).toFloat() else 0f
                        val fxAud = !fxBus.muted && (!anySolo || fxBus.solo)
                        val effRevMix = if (fxAud && fxBus.reverbEnabled) reverbMix * fxBus.gain * fxBus.reverbSend else 0f
                        val effDlyMix = if (fxAud && fxBus.delayEnabled) echoMix * fxBus.gain * fxBus.echoSend else 0f
                        NativeDsp.aaudioSyncParams(
                            preampLin, ch0,
                            masterGainL, masterGainR,
                            effRevMix, reverbRoomSize,
                            effDlyMix, echoFeedback, echoDelayMs.toFloat()
                        )
                        NativeDsp.aaudioGetTelemetry(tele)
                        outputPeakL = max(tele[0], outputPeakL * 0.72f)
                        outputPeakR = max(tele[1], outputPeakR * 0.72f)
                        ch0.peakLevel = max(if (ch0Aud) tele[2] else 0f, ch0.peakLevel * 0.72f)
                        if (tele[3] > 0.5f) estimatedLatencyMs = tele[3].toInt()
                        compGainReductionDb = NativeDsp.getCompGrDb()
                        vocalGateClosed = NativeDsp.isGateClosed()
                        NativeDsp.getRtaLevels(rtaLevels)
                        try { Thread.sleep(16) } catch (_: InterruptedException) { break }
                    }
                }, "GladmixAaudioSync").apply { start() }
                return true
            }
        }
        isAaudioActive = false

        val inMin = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val outMin = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (inMin <= 0 || outMin <= 0) return false

        val (inBufBytes, outBufBytes, activeBlockSize) = when (bufferMode) {
            0 -> Triple(inMin, outMin, 96)                                 // ULTRA (tightest safe)
            1 -> Triple(max(inMin, 1024), max(outMin, 2048), 256)            // LOW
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
                    val fxBus = channels[2]
                    val ch0Audible = !ch0.muted && (!anySolo || ch0.solo)
                    val fxAudible = !fxBus.muted && (!anySolo || fxBus.solo)
                    val fxGain = if (fxAudible) fxBus.gain else 0f

                    val angle0 = (ch0.pan.coerceIn(-1f, 1f) + 1f) * (PI.toFloat() * 0.25f)
                    val panL0 = cos(angle0)
                    val panR0 = sin(angle0)

                    val mGainL = masterGainL
                    val mGainR = masterGainR
                    val preampLin = 10.0.pow((ch0.inputGainDb / 20.0)).toFloat()
                    val faderGain0 = ch0.gain
                    val revMix = reverbMix
                    val revRoom = reverbRoomSize
                    val revMode = reverbMode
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
                    val hrmKey = harmonyKeyRoot
                    val hrmScale = harmonyScaleType
                    val hrmTone = harmonyTone
                    val hrmSpread = harmonySpread
                    val hrmHum = harmonyHumanize
                    val hrmActive = ch0Audible && (ch0.harmonyEnabled || fxBus.harmonyEnabled) &&
                        fxGain > 0.001f && hrmMix > 0.001f && fxBus.harmonySend > 0.001f

                    val useNativeVocal = NativeDsp.isLoaded
                    if (vocalNativeBuf.size < count) {
                        vocalNativeBuf = FloatArray(count)
                        harmonyOutL = FloatArray(count)
                        harmonyOutR = FloatArray(count)
                    }

                    if (useNativeVocal) {
                        for (i in 0 until count) {
                            vocalNativeBuf[i] = inSamples[i] / 32768f
                        }
                        // Pre-fader DSP chain: moving fader NEVER shifts Gate/De-Esser/Comp thresholds!
                        NativeDsp.processVocalBlock(vocalNativeBuf, count, preampLin, ch0)

                        // Native C++ Stereo Smart Diatonic Vocal Harmony (pre-fader input scaled by send)
                        if (hrmActive) {
                            NativeDsp.processHarmonyBlock(
                                vocalNativeBuf, harmonyOutL, harmonyOutR, count,
                                hrmMode, hrmKey, hrmScale, hrmTone, hrmSpread, hrmHum
                            )
                            harmonyDetectedHz = NativeDsp.getHarmonyDetectedHz()
                            harmonyTargetSemi = NativeDsp.getHarmonyTargetSemi()
                        } else {
                            harmonyDetectedHz = 0f
                        }
                    }

                    val hrmScaleFactor = hrmMix * fxGain * fxBus.harmonySend * 0.90f * faderGain0

                    for (i in 0 until count) {
                        var dryPre = if (useNativeVocal) vocalNativeBuf[i] else inSamples[i] / 32768f

                        if (!useNativeVocal) {
                            // Kotlin fallback pre-fader DSP chain
                            dryPre *= preampLin
                            if (ch0.hpfEnabled) dryPre = hpf.process(dryPre)
                            if (ch0.gateEnabled) dryPre = gate.process(dryPre, ch0.gateThreshold)
                            if (ch0.eqEnabled) {
                                dryPre = eqSub.process(dryPre)
                                dryPre = eqLow.process(dryPre)
                                dryPre = eqLowMid.process(dryPre)
                                dryPre = eqMid.process(dryPre)
                                dryPre = eqUpperMid.process(dryPre)
                                dryPre = eqPres.process(dryPre)
                                dryPre = eqHigh.process(dryPre)
                            }
                            if (ch0.deEsserEnabled) dryPre = deEsser.process(dryPre, ch0.deEsserAmount)
                            if (ch0.clarityEnabled) dryPre = clarityExciter.process(dryPre, ch0.clarityAmount)
                            if (ch0.compEnabled) {
                                dryPre = comp.process(
                                    dryPre,
                                    thresholdDb = ch0.compThresholdDb,
                                    ratio = ch0.compRatio,
                                    makeupDb = ch0.compMakeupDb
                                )
                            }
                            dryPre = softLimitSample(dryPre)
                        }

                        // Dynamic EQ (real-time muddy/harsh frequency suppressor — active on both Native & Kotlin paths)
                        if (ch0.dynEqEnabled) {
                            dryPre = dynEqVocal.process(dryPre, ch0.dynEqFreqHz, ch0.dynEqThresholdDb, ch0.dynEqMaxCutDb, ch0.dynEqQ)
                        }

                        // Apply channel fader POST-DSP (true console signal flow!)
                        val dry = dryPre * faderGain0

                        if (ch0Audible) {
                            val ch0Abs = abs(dry)
                            if (ch0Abs > ch0Peak) ch0Peak = ch0Abs
                        }

                        var mixL = 0f
                        var mixR = 0f
                        var revSendSumL = 0f
                        var revSendSumR = 0f
                        var dlySendSum = 0f
                        var ppSendSum = 0f

                        if (ch0Audible) {
                            var hrmL = 0f
                            var hrmR = 0f
                            if (hrmActive) {
                                if (useNativeVocal) {
                                    hrmL = harmonyOutL[i] * hrmScaleFactor
                                    hrmR = harmonyOutR[i] * hrmScaleFactor
                                } else {
                                    harmonyFallback.processStereo(dryPre, hrmMode, hrmSpread, hrmFallbackPair)
                                    hrmL = hrmFallbackPair[0] * hrmScaleFactor
                                    hrmR = hrmFallbackPair[1] * hrmScaleFactor
                                }
                            }

                            val dryOut = if (directMonitorWetOnly) 0f else dry
                            val vocalL = dryOut * panL0 + hrmL
                            val vocalR = dryOut * panR0 + hrmR
                            mixL += vocalL
                            mixR += vocalR

                            val chFxScale = ch0.aux2FxSend.coerceIn(0f, 1.5f)
                            // Send dry + stereo harmony gently to reverb for lush vocal glue!
                            revSendSumL += (dry + hrmL * 0.55f) * fxBus.reverbSend * fxGain * chFxScale
                            revSendSumR += (dry + hrmR * 0.55f) * fxBus.reverbSend * fxGain * chFxScale
                            dlySendSum += dry * fxBus.echoSend * fxGain * chFxScale
                            ppSendSum += dry * fxBus.pingPongSend * fxGain * chFxScale
                        }

                        // Shared Stereo FX Return Buses
                        val revOn = (ch0.reverbEnabled || fxBus.reverbEnabled) && revMix > 0.001f
                        val revOutL = if (revOn) reverbL.process(revSendSumL, revRoom, revMode) * revMix else 0f
                        val revOutR = if (revOn) reverbR.process(revSendSumR, revRoom, revMode) * revMix else 0f
                        val dlyOut = if ((ch0.delayEnabled || fxBus.delayEnabled) && dlyMix > 0.001f) echo.process(dlySendSum, dlyMs, dlyFb) * dlyMix else 0f
                        var ppL = 0f
                        var ppR = 0f
                        if ((ch0.pingPongEnabled || fxBus.pingPongEnabled) && ppMix > 0.001f) {
                            pingPong.processStereo(ppSendSum, ppMs, ppFb, ppSpread, ppOutPair)
                            ppL = ppOutPair[0] * ppMix
                            ppR = ppOutPair[1] * ppMix
                        }

                        // Vocal Stereo Chorus
                        var chL = 0f
                        var chR = 0f
                        if (ch0Audible && (ch0.chorusEnabled || fxBus.chorusEnabled) && chMix > 0.001f) {
                            chorus.processStereo(dry, chRate, chDepth, chOutPair)
                            chL = chOutPair[0] * chMix
                            chR = chOutPair[1] * chMix
                        }

                        var sumL = mixL + revOutL + dlyOut + ppL + chL
                        var sumR = mixR + revOutR + dlyOut + ppR + chR

                        // Stereo Widener
                        if (ch0Audible && (ch0.widenerEnabled || fxBus.widenerEnabled)) {
                            widener.processStereo(sumL, sumR, wdWidth, wdOutPair)
                            sumL = wdOutPair[0]
                            sumR = wdOutPair[1]
                        }

                        // Master Gain + Transparent Soft Limiter
                        val finalL = softLimitSample(sumL * mGainL)
                        val finalR = softLimitSample(sumR * mGainR)

                        val absL = abs(finalL)
                        val absR = abs(finalR)
                        if (absL > blockPeakL) blockPeakL = absL
                        if (absR > blockPeakR) blockPeakR = absR

                        val outIdx = i * 2
                        outStereo[outIdx] = (finalL * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                        outStereo[outIdx + 1] = (finalR * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                    }

                    // Update live meters & REAL DSP telemetry
                    val vLvl = if (ch0Audible) max(ch0Peak, channels[0].peakLevel * 0.76f) else 0f
                    channels[0].peakLevel = vLvl

                    if (useNativeVocal) {
                        compGainReductionDb = NativeDsp.getCompGrDb()
                        vocalGateClosed = NativeDsp.isGateClosed()
                        NativeDsp.getRtaLevels(nativeRtaBuf)
                        for (b in 0..6) {
                            val target = if (ch0Audible) nativeRtaBuf[b] else 0f
                            rtaLevels[b] = if (target > rtaLevels[b]) rtaLevels[b] * 0.30f + target * 0.70f else rtaLevels[b] * 0.78f + target * 0.22f
                        }
                    } else {
                        compGainReductionDb = comp.lastGainReductionDb
                        vocalGateClosed = gate.isClosed
                        if (ch0Audible && vLvl > 0.005f) {
                            val bW = floatArrayOf(0.55f, 0.78f, 0.85f, 1.0f, 0.92f, 0.80f, 0.62f)
                            val bG = ch0.getEqGains()
                            for (b in 0..6) {
                                val gainBoost = 10.0.pow((bG[b] * 0.025).toDouble()).toFloat()
                                val target = (vLvl * bW[b] * gainBoost * 1.35f).coerceIn(0f, 1f)
                                rtaLevels[b] = if (target > rtaLevels[b]) rtaLevels[b] * 0.35f + target * 0.65f else rtaLevels[b] * 0.80f + target * 0.20f
                            }
                        } else {
                            for (b in 0..6) rtaLevels[b] *= 0.72f
                        }
                    }

                    outputPeakL = max(blockPeakL, outputPeakL * 0.75f)
                    outputPeakR = max(blockPeakR, outputPeakR * 0.75f)

                    // Auto-Ducking Musik (Sidechain from vocal energy)
                    val duckTarget = if (autoDuckEnabled && ch0Audible && ch0Peak > 0.04f) {
                        10.0.pow((-autoDuckDepthDb / 20f).toDouble()).toFloat().coerceIn(0.15f, 1.0f)
                    } else {
                        1.0f
                    }
                    autoDuckMultiplier = if (duckTarget < autoDuckMultiplier) {
                        autoDuckMultiplier * 0.45f + duckTarget * 0.55f
                    } else {
                        autoDuckMultiplier * 0.90f + duckTarget * 0.10f
                    }

                    // Live WAV Recorder enqueue (vocal+FX + optional YouTube/Media playback capture)
                    if (isRecording && count > 0) {
                        val needSamples = count * 2
                        if (pbBuf.size < needSamples) pbBuf = ShortArray(needSamples)
                        val pbRec = playbackCapture
                        var pbRead = 0
                        if (pbRec != null) {
                            pbRead = try {
                                pbRec.read(pbBuf, 0, needSamples, AudioRecord.READ_NON_BLOCKING)
                            } catch (_: Throwable) { 0 }
                            if (pbRead < 0) pbRead = 0
                        }
                        val pcm = ByteArray(count * 4)
                        var bi = 0
                        for (j in 0 until needSamples) {
                            val pbVal = if (j < pbRead) pbBuf[j].toInt() else 0
                            val s = (outStereo[j].toInt() + pbVal).coerceIn(-32768, 32767)
                            pcm[bi++] = (s and 0xFF).toByte()
                            pcm[bi++] = ((s shr 8) and 0xFF).toByte()
                        }
                        if (recQueue.size < 256) {
                            recQueue.offer(pcm)
                            recordedBytes += pcm.size.toLong()
                        }
                    }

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
        return ((yt.gain * masterGain * autoDuckMultiplier).coerceIn(0f, 1.0f) * 100f).toInt()
    }

    fun applyLiveDeviceRouting() {
        recorder?.let { it.preferredDevice = preferredInputDevice }
        player?.let { it.preferredDevice = preferredOutputDevice }
    }

    fun getRecordedSeconds(): Int {
        val bps = (sampleRate.coerceAtLeast(8000) * 4L)
        return (recordedBytes / bps).toInt()
    }

    fun startRecording(targetFile: File, pbCapture: AudioRecord? = null): Boolean {
        if (isRecording) return true
        return try {
            targetFile.parentFile?.mkdirs()
            val fos = FileOutputStream(targetFile)
            val bos = BufferedOutputStream(fos, 16384)
            writeWavHeader(bos, sampleRate, 2, 16, 0L)
            bos.flush()
            playbackCapture = pbCapture
            try { pbCapture?.startRecording() } catch (_: Throwable) {}
            recQueue.clear()
            recFile = targetFile
            recordedBytes = 0L
            isRecording = true
            recThread = Thread({
                try {
                    while (isRecording || recQueue.isNotEmpty()) {
                        val chunk = recQueue.poll()
                        if (chunk != null) {
                            bos.write(chunk)
                        } else {
                            Thread.sleep(10)
                        }
                    }
                    bos.flush()
                } catch (_: Throwable) {
                } finally {
                    try { bos.close() } catch (_: Throwable) {}
                }
            }, "GladmixWavWriter").apply {
                isDaemon = true
                start()
            }
            true
        } catch (_: Throwable) {
            isRecording = false
            recFile = null
            false
        }
    }

    fun stopRecording(): File? {
        if (!isRecording && recThread == null) return null
        isRecording = false
        val pb = playbackCapture
        playbackCapture = null
        if (pb != null) {
            try { pb.stop() } catch (_: Throwable) {}
            try { pb.release() } catch (_: Throwable) {}
        }
        try { recThread?.join(1000) } catch (_: InterruptedException) {}
        recThread = null
        val f = recFile
        recFile = null
        if (f != null && f.exists()) {
            try {
                val dataLen = (f.length() - 44L).coerceAtLeast(0L)
                RandomAccessFile(f, "rw").use { raf ->
                    raf.seek(4)
                    raf.write(intToLeBytes((dataLen + 36L).toInt()))
                    raf.seek(40)
                    raf.write(intToLeBytes(dataLen.toInt()))
                }
            } catch (_: Throwable) {}
        }
        return f
    }

    private fun intToLeBytes(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(),
        ((v shr 8) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(),
        ((v shr 24) and 0xFF).toByte()
    )

    private fun writeWavHeader(out: BufferedOutputStream, sr: Int, ch: Int, bits: Int, dataLen: Long) {
        val byteRate = sr * ch * bits / 8
        val blockAlign = (ch * bits / 8).toShort()
        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        out.write(intToLeBytes((dataLen + 36L).toInt()))
        out.write("WAVEfmt ".toByteArray(Charsets.US_ASCII))
        out.write(intToLeBytes(16))
        out.write(byteArrayOf(1, 0)) // PCM
        out.write(byteArrayOf((ch and 0xFF).toByte(), ((ch shr 8) and 0xFF).toByte()))
        out.write(intToLeBytes(sr))
        out.write(intToLeBytes(byteRate))
        out.write(byteArrayOf((blockAlign.toInt() and 0xFF).toByte(), ((blockAlign.toInt() shr 8) and 0xFF).toByte()))
        out.write(byteArrayOf((bits and 0xFF).toByte(), ((bits shr 8) and 0xFF).toByte()))
        out.write("data".toByteArray(Charsets.US_ASCII))
        out.write(intToLeBytes(dataLen.toInt()))
    }

    fun stop() {
        stopRecording()
        running.set(false)
        try { worker?.join(600) } catch (_: InterruptedException) {}
        worker = null
        if (isAaudioActive) {
            NativeDsp.aaudioStop()
            isAaudioActive = false
        }
        try { recorder?.stop() } catch (_: Exception) {}
        try {
            player?.pause()
            player?.flush()
            player?.stop()
        } catch (_: Exception) {}
        recorder?.release()
        player?.release()
        recorder = null
        player = null
        outputPeakL = 0f
        outputPeakR = 0f
        compGainReductionDb = 0f
        harmonyDetectedHz = 0f
        channels.forEach { it.peakLevel = 0f }
        rtaLevels.fill(0f)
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
        harmonyFallback.reset()
        NativeDsp.reset()
        NativeDsp.resetHarmony()
        dynEqVocal.reset()
        reverbL.reset()
        reverbR.reset()
        echo.reset()
        pingPong.reset()
        chorus.reset()
        widener.reset()
    }
}
