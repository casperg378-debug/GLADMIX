package com.lotus.mixmobile

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.animation.ValueAnimator
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.view.animation.LinearInterpolator
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import java.util.Locale
import android.content.Intent
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.media.audiofx.Visualizer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import android.view.View
import android.view.animation.AlphaAnimation
import android.view.animation.AnimationSet
import android.view.animation.ScaleAnimation
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.net.URLEncoder
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private lateinit var engine: AudioEngine
    private lateinit var presetManager: PresetManager

    private lateinit var splashOverlay: FrameLayout
    private lateinit var splashWordmark: TextView
    private lateinit var splashLoadingText: TextView
    private var splashShimmerAnimator: ValueAnimator? = null
    private var splashDotStep: Int = 0
    private val splashDotsRunnable = object : Runnable {
        override fun run() {
            if (!::splashOverlay.isInitialized || splashOverlay.visibility != View.VISIBLE) return
            splashDotStep = (splashDotStep + 1) % 4
            val dots = ".".repeat(splashDotStep)
            splashLoadingText.text = "LOADING ENGINE$dots"
            uiHandler.postDelayed(this, 360L)
        }
    }
    private lateinit var splashEmblem: ImageView
    private lateinit var midiController: MidiControllerManager
    private var orientationMode: Int = 0 // 0=AUTO, 1=PORTRAIT, 2=LANDSCAPE
    private var recBtnRef: Button? = null
    private var recStatusTv: TextView? = null
    private var mediaProjection: android.media.projection.MediaProjection? = null
    private var midiStatusTv: TextView? = null
    private var midiLastTv: TextView? = null
    private lateinit var statusLed: View
    private lateinit var statusText: TextView
    private lateinit var gateBadge: TextView
    private lateinit var engineBtn: Button

    private lateinit var mixerContainer: LinearLayout
    private lateinit var tabMixer: View
    private lateinit var tabFx: View
    private lateinit var tabYoutube: View
    private lateinit var tabPreset: View
    private val dockButtons = mutableListOf<Button>()

    private lateinit var vocalFxGrid: LinearLayout
    private lateinit var masterFxGrid: LinearLayout
    private lateinit var hrmModeRow: LinearLayout
    private lateinit var tapBarSlot: LinearLayout
    private lateinit var sfxPadGrid: LinearLayout
    private val activeSfxPlayers = mutableListOf<MediaPlayer>()
    private var keepScreenOnEnabled: Boolean = true
    private var hapticEnabled: Boolean = true
    private var startupSfxEnabled: Boolean = true
    private var startupVoPlayer: MediaPlayer? = null
    private var faderLocked: Boolean = false
    private val faderViews = mutableListOf<VerticalFaderView>()
    private var lastLockToastMs = 0L
    private var btnFaderLockRef: Button? = null
    private var topFaderLockBtn: Button? = null
    private var ytVideoPlaying: Boolean = false
    private var localMusicPlaying: Boolean = false
    private var lastYtPollMs: Long = 0L
    private val realFftBands = FloatArray(7)
    private var musicFftActive: Boolean = false
    private var sfxVolume: Float = 0.90f
    private lateinit var presetListContainer: LinearLayout
    private lateinit var deviceSummary: TextView

    // YouTube source
    private lateinit var ytInput: EditText
    private lateinit var ytWebView: WebView
    private lateinit var ytVolPill: TextView
    private lateinit var musicEqRow: LinearLayout
    private var musicEqView: ParametricEqView? = null
    private var ytIframeLoaded = false
    private var lastSentYtVolume = -1
    private var activeMusicEq = "FLAT"
    private var activeVocalEq = "FLAT"
    private var activePresetName = "Live Vocal"
    private var lastTapMs = 0L
    private var tapBpmText = "TAP BPM"

    // Live vertical meters
    private val channelMeters = mutableListOf<VerticalMeterView>()
    private var masterMeterL: VerticalMeterView? = null
    private var masterMeterR: VerticalMeterView? = null
    private var selectedChannel = 0
    private var audioDeviceCallback: AudioDeviceCallback? = null
    private var musicVisualizer: Visualizer? = null
    @Volatile private var rawMusicPeak = 0f
    private var smoothMusicLevel = 0f
    private var musicVizActive = false
    @Volatile private var lastVizWaveMs: Long = 0L
    @Volatile private var lastVizFftMs: Long = 0L
    private val playbackRta = PlaybackRtaAnalyzer()
    private var realRtaBtn: TextView? = null
    private var realRtaStatusTv: TextView? = null
    @Volatile private var ytCurrentTimeSec: Double = 0.0
    @Volatile private var ytDurationSec: Double = 0.0
    @Volatile private var ytVideoKey: String = "global"
    private var autoCueEnabled: Boolean = false
    private var lastFiredCueKey: String = ""
    private var lastFiredCueSec: Int = -1
    private var lastCueCheckSec: Double = -1.0
    private var cueBtnRef: Button? = null
    private var cueTimerTvRef: TextView? = null
    private var cueCaptureBtnRef: TextView? = null
    private var cueRefreshListFn: (() -> Unit)? = null
    private var autoFxEnabled: Boolean = false
    private var autoFxMutedByPause: Boolean = false
    private var lastYtPlayingTrueMs: Long = 0L
    private var autoFxSnap = BooleanArray(7)
    private var autoFxBtnRef: Button? = null
    private var stageThemeIdx: Int = 0
    private var stageNameText: String = "STAGE"
    private var stageBgDimPct: Int = 65
    private var stageBgPath: String = ""
    private var stageVocalMeterRef: VerticalMeterView? = null
    private var stageMusicMeterRef: VerticalMeterView? = null
    private var stageStatusTvRef: TextView? = null
    private var stageLiveDotTvRef: TextView? = null
    private var stageDialogRef: android.app.Dialog? = null
    private var stageBgImgRef: android.widget.ImageView? = null
    private var stageDimOverlayRef: View? = null
    private var mixerRtaBarsRef = mutableListOf<View>()
    private var musicEqFx: Equalizer? = null
    private var musicEqReady = false
    private var musicBassFx: BassBoost? = null
    private var musicVirtFx: Virtualizer? = null
    private var musicLoudFx: LoudnessEnhancer? = null
    private var localMusicPlayer: LocalMusicPlayer? = null
    private var localMusicTitleTv: TextView? = null
    private var localPlayBtn: Button? = null
    private var engineBadgeTv: TextView? = null
    private var licenseStatusTv: TextView? = null
    private var fallbackPhase = 0f
    private var vocalInputLabel = "MIC IN"
    private var vocalInputSub = "MIC / USB IN"
    private var musicInputLabel = "YOUTUBE"
    private var musicInputSub = "YOUTUBE L/R"
    private var masterOutputLabel = "STEREO BUS"
    private var masterOutputSub = "MAIN L / MAIN R"
    private data class ExtraChannel(
        val name: String,
        val isFx: Boolean,
        var gain: Float = 1.0f,
        var inputGainDb: Float = 0f,
        var pan: Float = 0f,
        var muted: Boolean = false,
        var solo: Boolean = false,
        var send1Target: String = "REV",
        var send1Val: Int = 35,
        var send2Target: String = "DLY",
        var send2Val: Int = 20,
        var inputLabel: String = "INSERT",
        var plugins: MutableList<Pair<String, Boolean>> = MutableList(6) { "" to false }
    )
    private val extraChannels = mutableListOf<ExtraChannel>()
    private val sendTargets = mutableMapOf(
        "0_0" to "REV", "0_1" to "DLY",
        "1_0" to "OFF", "1_1" to "OFF",
        "2_0" to "REV", "2_1" to "DLY", "2_2" to "HRM"
    )
    private val customPluginNames = mutableMapOf<String, String>() 

    private val uiHandler = Handler(Looper.getMainLooper())
    private fun ensureMusicVisualizer() {
        if (musicVisualizer != null) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        try {
            val viz = Visualizer(0)
            val range = Visualizer.getCaptureSizeRange()
            val targetSize = 1024.coerceIn(range[0], range[1])
            try {
                viz.captureSize = targetSize
            } catch (_: Throwable) {
                viz.captureSize = range[0].coerceAtLeast(128)
            }
            try {
                viz.scalingMode = Visualizer.SCALING_MODE_AS_PLAYED
            } catch (_: Throwable) {}
            viz.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, samplingRate: Int) {
                    if (waveform == null || waveform.isEmpty()) return
                    var sumSq = 0.0
                    var peak = 0f
                    for (b in waveform) {
                        val s = ((b.toInt() and 0xFF) - 128) / 128f
                        val a = kotlin.math.abs(s)
                        if (a > peak) peak = a
                        sumSq += (s * s)
                    }
                    val rms = kotlin.math.sqrt(sumSq / waveform.size).toFloat()
                    rawMusicPeak = (rms * 1.35f + peak * 0.25f).coerceIn(0f, 1.0f)
                    if (rawMusicPeak > 0.01f) {
                        musicVizActive = true
                        lastVizWaveMs = System.currentTimeMillis()
                    }

                    // Real Goertzel 7-band frequency analysis fallback if OEM ROM zeroes onFftDataCapture
                    if (!musicFftActive && waveform.size >= 64 && rms > 0.008f) {
                        val srHz = if (samplingRate > 100000) samplingRate / 1000.0 else 48000.0
                        val centers = doubleArrayOf(65.0, 160.0, 360.0, 880.0, 2100.0, 4800.0, 10500.0)
                        val gains = doubleArrayOf(1.1, 1.1, 1.2, 1.35, 1.6, 1.9, 2.3)
                        val len = waveform.size
                        for (j in 0..6) {
                            val w = 2.0 * Math.PI * centers[j] / srHz
                            val coeff = 2.0 * kotlin.math.cos(w)
                            var s0 = 0.0
                            var s1 = 0.0
                            var s2 = 0.0
                            for (i in 0 until len) {
                                val x = ((waveform[i].toInt() and 0xFF) - 128) / 128.0
                                s0 = x + coeff * s1 - s2
                                s2 = s1
                                s1 = s0
                            }
                            val pwr = kotlin.math.sqrt((s1 * s1 + s2 * s2 - coeff * s1 * s2).coerceAtLeast(0.0)) / len
                            val norm = (kotlin.math.log10(1.0 + pwr * gains[j] * 18.0) / 1.35).toFloat().coerceIn(0f, 1f)
                            realFftBands[j] = if (norm > realFftBands[j]) {
                                realFftBands[j] * 0.25f + norm * 0.75f
                            } else {
                                realFftBands[j] * 0.70f + norm * 0.30f
                            }
                        }
                    }
                }
                override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                    if (fft == null || fft.size < 16) return
                    val srHz = if (samplingRate > 100000) samplingRate / 1000.0 else 48000.0
                    val numBins = fft.size / 2
                    val binHz = srHz / fft.size.toDouble()
                    val edges = doubleArrayOf(20.0, 95.0, 220.0, 500.0, 1250.0, 3200.0, 6800.0, 18000.0)
                    val peaks = DoubleArray(7)
                    // Explicitly map bin 1 (~47 Hz at 1024/48kHz) to SUB so kicks punch Band 0
                    peaks[0] = kotlin.math.hypot(fft[2].toDouble(), fft[3].toDouble())
                    for (k in 1 until numBins) {
                        val re = fft[2 * k].toDouble()
                        val im = fft[2 * k + 1].toDouble()
                        val mag = kotlin.math.hypot(re, im)
                        val freq = k * binHz
                        for (j in 0..6) {
                            if (freq >= edges[j] && freq < edges[j + 1]) {
                                if (mag > peaks[j]) peaks[j] = mag
                                break
                            }
                        }
                    }
                    val scale = doubleArrayOf(1.05, 1.15, 1.25, 1.35, 1.55, 1.85, 2.25)
                    var anyEnergy = false
                    for (j in 0..6) {
                        val dbNorm = if (peaks[j] > 0.8) {
                            (kotlin.math.log10(1.0 + peaks[j] * scale[j] * 0.42) / 1.85).toFloat().coerceIn(0f, 1f)
                        } else 0f
                        if (dbNorm > 0.03f) anyEnergy = true
                        realFftBands[j] = if (dbNorm > realFftBands[j]) {
                            realFftBands[j] * 0.22f + dbNorm * 0.78f
                        } else {
                            realFftBands[j] * 0.68f + dbNorm * 0.32f
                        }
                    }
                    if (anyEnergy) {
                        musicFftActive = true
                        lastVizFftMs = System.currentTimeMillis()
                    }
                }
            }, Visualizer.getMaxCaptureRate() / 2, true, true)
            viz.enabled = true
            musicVisualizer = viz
        } catch (_: Throwable) {
            musicVisualizer = null
            musicVizActive = false
        }
    }

    private fun releaseMusicVisualizer() {
        try {
            musicVisualizer?.enabled = false
            musicVisualizer?.release()
        } catch (_: Throwable) {}
        musicVisualizer = null
        musicVizActive = false
        rawMusicPeak = 0f
        musicFftActive = false
        lastVizWaveMs = 0L
        lastVizFftMs = 0L
        realFftBands.fill(0f)
    }

    private fun ensureMusicEqFx(): Equalizer? {
        musicEqFx?.let { return it }
        return try {
            val eq = Equalizer(0, 0)
            eq.enabled = true
            musicEqFx = eq
            musicEqReady = true
            eq
        } catch (_: Throwable) {
            musicEqReady = false
            null
        }
    }

    private fun ensureMusicBoostFx() {
        if (musicBassFx == null) {
            try { musicBassFx = BassBoost(0, 0) } catch (_: Throwable) {}
        }
        if (musicVirtFx == null) {
            try { musicVirtFx = Virtualizer(0, 0) } catch (_: Throwable) {}
        }
        if (musicLoudFx == null) {
            try { musicLoudFx = LoudnessEnhancer(0) } catch (_: Throwable) {}
        }
    }

    private fun applyMusicSystemEq(ch: ChannelState) {
        // 1. Always update Native C++ stereo 7-Band EQ for local MP3/WAV player
        NativeDsp.syncMusicEq(ch)

        // 2. Apply punchy global system FX stack for YouTube WebView
        val eq = ensureMusicEqFx()
        ensureMusicBoostFx()
        val fxActive = ch.eqEnabled || activeMusicEq != "FLAT"
        try {
            if (eq != null) {
                val numBands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val minMb = range[0].toInt()
                val maxMb = range[1].toInt()
                eq.enabled = fxActive
                for (b in 0 until numBands) {
                    val freqHz = eq.getCenterFreq(b.toShort()) / 1000f
                    val db = when {
                        freqHz < 95f -> ch.eqSubDb + ch.eqLowDb * 0.65f
                        freqHz < 260f -> ch.eqLowDb * 1.15f
                        freqHz < 650f -> ch.eqLowMidDb
                        freqHz < 1700f -> ch.eqMidDb
                        freqHz < 3600f -> ch.eqUpperMidDb
                        freqHz < 7000f -> ch.eqPresenceDb
                        else -> ch.eqHighDb * 1.1f
                    }.coerceIn(-15f, 15f)
                    val mb = (db * 100f).roundToInt().coerceIn(minMb, maxMb).toShort()
                    eq.setBandLevel(b.toShort(), mb)
                }
            }
        } catch (_: Throwable) {}

        val mPreset = EqPresetCatalog.findMusic(activeMusicEq)
        val bassStrength = mPreset?.bassStrength
            ?: ((ch.eqSubDb + ch.eqLowDb) * 55f).roundToInt().coerceIn(0, 1000)
        val virtStrength = mPreset?.virtStrength ?: ((ch.musicStereoWidth - 1.0f) * 800f).roundToInt().coerceIn(0, 1000)
        val loudMb = mPreset?.loudMb ?: 0
        try {
            musicBassFx?.let {
                it.enabled = fxActive && bassStrength > 0
                if (it.strengthSupported) it.setStrength(bassStrength.toShort())
            }
        } catch (_: Throwable) {}
        try {
            musicVirtFx?.let {
                it.enabled = fxActive && virtStrength > 0
                if (it.strengthSupported) it.setStrength(virtStrength.toShort())
            }
        } catch (_: Throwable) {}
        try {
            musicLoudFx?.let {
                it.enabled = fxActive && loudMb > 0
                it.setTargetGain(loudMb)
            }
        } catch (_: Throwable) {}
    }

    private fun ensureLocalMusicPlayer(): LocalMusicPlayer {
        localMusicPlayer?.let { return it }
        val p = LocalMusicPlayer(
            context = this,
            channelProvider = { engine.channels[1] },
            gainProvider = {
                val ch1 = engine.channels[1]
                val anySolo = engine.channels.any { it.solo }
                val audible = !ch1.muted && (!anySolo || ch1.solo)
                if (audible) ch1.gain * ((engine.masterGainL + engine.masterGainR) * 0.5f) else 0f
            },
            onStatusChange = { title, playing ->
                uiHandler.post {
                    localMusicTitleTv?.text = title
                    localPlayBtn?.text = if (playing) "PAUSE" else "PLAY"
                }
            }
        )
        localMusicPlayer = p
        return p
    }

    private fun openLocalAudioPicker() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "audio/*"
            }
            startActivityForResult(intent, 202)
        } catch (_: Throwable) {
            Toast.makeText(this, "Tidak bisa membuka pemilih file audio", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 303) {
            if (resultCode == RESULT_OK && data != null) {
                startWavWithPlaybackCapture(resultCode, data)
            } else {
                startWavVocalOnlyFallback("Izin audio sistem ditolak — merekam vokal + efek saja")
            }
            return
        }
        if (requestCode == 304) {
            if (resultCode == RESULT_OK && data != null) {
                startRealRtaCapture(resultCode, data)
            } else {
                updateRealRtaUi(false, "Izin ditolak — memakai mode reaktif")
                Toast.makeText(this, "Izin AudioPlaybackCapture dibatalkan", Toast.LENGTH_SHORT).show()
            }
            return
        }
        if (requestCode == 305 && resultCode == RESULT_OK && data?.data != null) {
            try {
                val uri = data.data!!
                val outFile = java.io.File(filesDir, "stage_bg.jpg")
                contentResolver.openInputStream(uri)?.use { inp ->
                    java.io.FileOutputStream(outFile).use { out -> inp.copyTo(out) }
                }
                stageBgPath = outFile.absolutePath
                getSharedPreferences("gladmix_prefs", Context.MODE_PRIVATE)
                    .edit().putString("cfg_stageBgPath", stageBgPath).apply()
                applyStageBgPhoto()
                Toast.makeText(this, "Background foto terpasang!", Toast.LENGTH_SHORT).show()
            } catch (_: Throwable) {
                Toast.makeText(this, "Gagal memuat foto", Toast.LENGTH_SHORT).show()
            }
            return
        }
        if (requestCode == 202 && resultCode == Activity.RESULT_OK) {
            val uri = data?.data ?: return
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Throwable) {}
            ensureLocalMusicPlayer().playUri(uri)
        }
    }

    private val meterRunnable = object : Runnable {
        override fun run() {
            ensureMusicVisualizer()
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val musicPlaying = am.isMusicActive
            val ytActive = engine.getEffectiveYoutubeVolumePercent() > 0 && !engine.channels[1].muted

            val nowMsViz = System.currentTimeMillis()
            if (musicVizActive && nowMsViz - lastVizWaveMs > 800L) {
                musicVizActive = false
                rawMusicPeak *= 0.5f
            }
            if (musicFftActive && nowMsViz - lastVizFftMs > 800L) {
                musicFftActive = false
            }

            val rtaCaptureFresh = playbackRta.isRunning && (nowMsViz - playbackRta.lastFrameMs < 800L)
            if (playbackRta.isRunning) {
                val statusMsg = if (rtaCaptureFresh && playbackRta.hasAudioSignal) {
                    "REAL RTA: AKTIF • FFT 1024-bin Asli (YouTube)"
                } else {
                    "REAL RTA: Menunggu audio YouTube (atau DRM)..."
                }
                if (realRtaStatusTv?.text != statusMsg) realRtaStatusTv?.text = statusMsg
            }

            // Priority 1: Real AudioPlaybackCapture PCM RMS (bypasses Visualizer(0) ROM block)
            // Priority 2: Android Visualizer(0) when available
            // Priority 3: Smooth dynamic multi-beat fallback while YouTube plays
            val targetMusicRaw = when {
                !ytActive -> 0f
                rtaCaptureFresh && playbackRta.hasAudioSignal -> playbackRta.rmsLevel
                musicVizActive && rawMusicPeak > 0.015f -> rawMusicPeak
                (ytVideoPlaying || localMusicPlaying) && musicPlaying -> {
                    fallbackPhase += 0.28f
                    val p1 = kotlin.math.sin(fallbackPhase.toDouble()).toFloat() * 0.5f + 0.5f
                    val p2 = kotlin.math.sin((fallbackPhase * 1.93f + 0.7f).toDouble()).toFloat() * 0.5f + 0.5f
                    val p3 = kotlin.math.cos((fallbackPhase * 0.61f + 1.9f).toDouble()).toFloat() * 0.5f + 0.5f
                    // Wide linear swing (~0.04..0.72 = -28 dB..-3 dB) so the -54..0 dB LED bar visibly bounces
                    val beat = 0.04f + (p1 * p1 * 0.44f) + (p2 * 0.20f) + (p3 * 0.10f)
                    beat.coerceIn(0f, 0.78f)
                }
                else -> 0f
            }
            val anySolo = engine.channels.any { it.solo }
            val ch0Audible = !engine.channels[0].muted && (!anySolo || engine.channels[0].solo)
            val ch1Audible = !engine.channels[1].muted && (!anySolo || engine.channels[1].solo)
            val ch2Audible = !engine.channels[2].muted && (!anySolo || engine.channels[2].solo)

            if (!ch1Audible || !ytActive) {
                smoothMusicLevel = 0f
            } else {
                val scaledMusic = (targetMusicRaw * engine.channels[1].gain).coerceIn(0f, 1.0f)
                smoothMusicLevel = if (scaledMusic > smoothMusicLevel) {
                    smoothMusicLevel * 0.32f + scaledMusic * 0.68f // smooth fast attack
                } else {
                    smoothMusicLevel * 0.80f + scaledMusic * 0.20f // silky decay
                }
            }

            if (engine.isRunning) {
                val vocalPeak = if (ch0Audible) engine.channels[0].peakLevel else 0f
                val fxPeak = if (ch0Audible && ch2Audible) vocalPeak * 0.6f * engine.channels[2].gain else 0f
                val mL = kotlin.math.max(engine.outputPeakL, smoothMusicLevel * engine.masterGainL).coerceIn(0f, 1f)
                val mR = kotlin.math.max(engine.outputPeakR, smoothMusicLevel * engine.masterGainR).coerceIn(0f, 1f)
                channelMeters.getOrNull(0)?.updateLevel(vocalPeak, muted = !ch0Audible)
                channelMeters.getOrNull(1)?.updateLevel(smoothMusicLevel, muted = !ch1Audible)
                stageVocalMeterRef?.updateLevel(0f, muted = !ch0Audible)
                stageMusicMeterRef?.updateLevel(smoothMusicLevel, muted = !ch1Audible)
                stageVocalMeterRef?.updateLevel(vocalPeak, muted = !ch0Audible)
                stageMusicMeterRef?.updateLevel(smoothMusicLevel, muted = !ch1Audible)
                channelMeters.getOrNull(2)?.updateLevel(fxPeak, muted = !ch2Audible || !ch0Audible)
                masterMeterL?.updateLevel(mL, muted = (!ch0Audible && !ch1Audible && !ch2Audible))
                masterMeterR?.updateLevel(mR, muted = (!ch0Audible && !ch1Audible && !ch2Audible))

                val gateClosed = engine.vocalGateClosed || !ch0Audible
                gateBadge.text = if (!ch0Audible) "M:MUTE" else if (gateClosed) "G:MUTE" else "G:OPEN"
                val liveEngineTxt = when {
                    engine.isAaudioActive -> "ENGINE: NATIVE C++ AAUDIO (~${engine.estimatedLatencyMs} ms)"
                    engine.isNativeDspActive -> "DSP & HARMONY: NATIVE C++ FULL FX (~${engine.estimatedLatencyMs} ms)"
                    else -> "DSP & EQ ENGINE: KOTLIN FALLBACK"
                }
                if (engineBadgeTv?.text != liveEngineTxt) engineBadgeTv?.text = liveEngineTxt
                gateBadge.setTextColor(if (gateClosed) amberColor else emeraldColor)
                gateBadge.background = cardBg(slotBg, if (gateClosed) amberColor else emeraldColor, 6, 1)
            } else {
                // Keep MUSIC ST & MAIN OUT LED meters alive when YouTube music plays in STANDBY
                channelMeters.getOrNull(0)?.updateLevel(0f, muted = !ch0Audible)
                channelMeters.getOrNull(1)?.updateLevel(smoothMusicLevel, muted = !ch1Audible)
                channelMeters.getOrNull(2)?.updateLevel(0f, muted = !ch2Audible)
                masterMeterL?.updateLevel((smoothMusicLevel * engine.masterGainL).coerceIn(0f, 1f), muted = !ch1Audible)
                masterMeterR?.updateLevel((smoothMusicLevel * engine.masterGainR).coerceIn(0f, 1f), muted = !ch1Audible)
                gateBadge.text = if (!ch0Audible) "M:MUTE" else "G:—"
                gateBadge.setTextColor(if (!ch0Audible) redColor else mutedText)
                gateBadge.background = cardBg(slotBg, if (!ch0Audible) redColor else borderColor, 6, 1)
            }
            val ytVol = engine.getEffectiveYoutubeVolumePercent()
            if (ytVol != lastSentYtVolume) {
                pushYoutubeVolume(ytVol)
            }
            if (engine.isRecording) {
                recBtnRef?.text = "STOP • ${formatRecTime(engine.getRecordedSeconds())}"
            }
            // Poll actual HTML5 <video>/<audio> playback state inside YouTube WebView every 300ms
            val nowMsPoll = System.currentTimeMillis()
            val pollInterval = if (::ytWebView.isInitialized && ytWebView.isShown) 300L else 500L
            if (::ytWebView.isInitialized && nowMsPoll - lastYtPollMs >= pollInterval) {
                lastYtPollMs = nowMsPoll
                try {
                    ytWebView.evaluateJavascript(
                        "(function(){var v=document.querySelector('video');var ms=document.querySelectorAll('video,audio');var p='0';for(var j=0;j<ms.length;j++){if(!ms[j].paused&&!ms[j].ended&&ms[j].readyState>2){p='1';break;}}var t=v?Math.floor(v.currentTime||0):0;var d=v&&isFinite(v.duration)?Math.floor(v.duration):0;return p+'|'+t+'|'+d+'|'+location.href;})();"
                    ) { res ->
                        val clean = res?.trim()?.trim('"') ?: ""
                        val parts = clean.split('|')
                        if (parts.size >= 3) {
                            ytVideoPlaying = (parts[0] == "1")
                            ytCurrentTimeSec = parts[1].toDoubleOrNull() ?: 0.0
                            ytDurationSec = parts[2].toDoubleOrNull() ?: 0.0
                            if (parts.size >= 4) {
                                val nextKey = extractYtVideoKey(parts[3])
                                if (nextKey != ytVideoKey) {
                                    ytVideoKey = nextKey
                                    lastFiredCueSec = -1
                                    lastFiredCueKey = ""
                                    lastCueCheckSec = -1.0
                                    cueRefreshListFn?.invoke()
                                }
                            }
                            val tsText = "${formatCueTime(ytCurrentTimeSec)} / ${formatCueTime(ytDurationSec)}"
                            cueTimerTvRef?.text = tsText
                            cueCaptureBtnRef?.text = "+ Tangkap Detik (${formatCueTime(ytCurrentTimeSec)})"
                            checkAndFireAutoCue(ytCurrentTimeSec)
                            updateAutoFxState(ytVideoPlaying)
                        } else {
                            ytVideoPlaying = (res == "\"1\"" || res == "1")
                        }
                    }
                } catch (_: Throwable) {}
            }

            // Animate mini 7-band spectrum inside MIXER tab MUSIC ST card
            if (mixerRtaBarsRef.size == 7) {
                val maxBarPx = dp(34)
                val activeSrc = if (rtaCaptureFresh && playbackRta.hasAudioSignal) playbackRta.bandLevels else realFftBands
                for (bi in 0..6) {
                    val v = (if (bi < activeSrc.size) activeSrc[bi] else 0f).coerceIn(0f, 1f)
                    val targetH = dp(4) + (v * maxBarPx).toInt()
                    val bv = mixerRtaBarsRef[bi]
                    val lp = bv.layoutParams
                    if (lp != null && lp.height != targetH) {
                        lp.height = targetH
                        bv.layoutParams = lp
                    }
                }
            }

            // Drive real-time animated RTA spectrum inside MEDIA tab Parametric EQ ONLY while actually playing
            musicEqView?.let { mEq ->
                if (mEq.isShown) {
                    val isActuallyPlaying = (ytVideoPlaying || localMusicPlaying) && ytActive && ch1Audible
                    val srcLevels = engine.rtaLevels
                    val n = srcLevels.size
                    if (rtaCaptureFresh && playbackRta.hasAudioSignal && ytActive && ch1Audible) {
                        val combined = FloatArray(n) { i ->
                            val capBin = if (i < playbackRta.bandLevels.size) playbackRta.bandLevels[i] else 0f
                            val engBin = if (engine.isRunning) srcLevels[i] else 0f
                            maxOf(capBin, engBin)
                        }
                        mEq.setRtaLevels(combined)
                    } else if (isActuallyPlaying && (musicFftActive || musicVizActive)) {
                        val combined = FloatArray(n) { i ->
                            val realBin = if (i < realFftBands.size) realFftBands[i] else 0f
                            val engBin = if (engine.isRunning) srcLevels[i] else 0f
                            maxOf(realBin, engBin)
                        }
                        mEq.setRtaLevels(combined)
                    } else if (isActuallyPlaying && ytActive) {
                        // Android ROM blocked Visualizer(0) from reading WebView audio:
                        // drive smooth independent multi-band reactive bars proportional to music volume
                        val volScale = (engine.getEffectiveYoutubeVolumePercent() / 100f * engine.channels[1].gain).coerceIn(0.15f, 1.0f)
                        val tSec = nowMsPoll / 1000.0
                        val freqs = doubleArrayOf(2.1, 3.4, 2.7, 4.3, 3.9, 5.1, 6.2)
                        val phases = doubleArrayOf(0.0, 1.3, 2.6, 0.8, 3.9, 1.9, 4.7)
                        val baseW = floatArrayOf(0.58f, 0.66f, 0.48f, 0.72f, 0.54f, 0.44f, 0.36f)
                        val reactive = FloatArray(n) { i ->
                            val f = if (i < freqs.size) freqs[i] else 3.0
                            val p = if (i < phases.size) phases[i] else 0.0
                            val b = if (i < baseW.size) baseW[i] else 0.5f
                            val m1 = 0.5 + 0.5 * kotlin.math.sin(tSec * f * Math.PI + p)
                            val m2 = 0.5 + 0.5 * kotlin.math.cos(tSec * (f * 0.63) * Math.PI - p * 0.7)
                            val lvl = (volScale * b * (0.35 + 0.65 * (0.62 * m1 + 0.38 * m2))).toFloat().coerceIn(0.04f, 0.92f)
                            val engBin = if (engine.isRunning) srcLevels[i] else 0f
                            val smoothed = realFftBands[i] * 0.45f + lvl * 0.55f
                            realFftBands[i] = smoothed
                            maxOf(smoothed, engBin)
                        }
                        mEq.setRtaLevels(reactive)
                    } else if (engine.isRunning && !isActuallyPlaying) {
                        mEq.setRtaLevels(srcLevels)
                    } else {
                        for (j in realFftBands.indices) realFftBands[j] *= 0.65f
                        mEq.setRtaLevels(realFftBands)
                    }
                }
            }
            uiHandler.postDelayed(this, 33L)
        }
    }

    // GLADMIX v2.0.0 Calm Matte Studio Console Palette (low saturation, easy on eyes)
    private val bgColor = Color.parseColor("#0d1117")
    private val surfaceColor = Color.parseColor("#141923")
    private val stripColor = Color.parseColor("#171d28")
    private val stripSelectedColor = Color.parseColor("#1e2634")
    private val slotBg = Color.parseColor("#11161f")
    private val borderColor = Color.parseColor("#242d3d")
    private val accentColor = Color.parseColor("#5b9ec4")   // Calm Steel Blue
    private val cyanColor = Color.parseColor("#56a3b8")     // Muted Slate Cyan
    private val emeraldColor = Color.parseColor("#4a8b7a")  // Muted Sage Teal
    private val amberColor = Color.parseColor("#b08e57")    // Warm Brushed Sand
    private val indigoColor = Color.parseColor("#76689e")   // Dusty Slate Violet
    private val redColor = Color.parseColor("#b85a5a")      // Muted Brick Coral
    private val blueColor = Color.parseColor("#4a7ea8")     // Calm Slate Blue
    private val textColor = Color.parseColor("#e2e8f0")
    private val mutedText = Color.parseColor("#7d8fa3")

    private val npVocal = Color.parseColor("#3f7fa3")
    private val npMusic = Color.parseColor("#3b7365")
    private val npFx = Color.parseColor("#5d5180")
    private val npMaster = Color.parseColor("#947646")

    override fun attachBaseContext(newBase: Context) {
        val cfg = android.content.res.Configuration(newBase.resources.configuration)
        if (cfg.fontScale != 1.0f) {
            cfg.fontScale = 1.0f
            super.attachBaseContext(newBase.createConfigurationContext(cfg))
        } else {
            super.attachBaseContext(newBase)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = AudioEngine(this)
        presetManager = PresetManager(this)
        setContentView(buildRoot())
        loadMixerState()
        LicenseManager.touchTrial(this)
        buildMixerStrips()
        buildFxTab()
        buildMusicEqRow()
        buildPresetTab()
        refreshDeviceSummary()
        switchTab(0)
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioDeviceCallback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                runOnUiThread {
                    refreshDeviceSummary()
                    buildMixerStrips()
                }
            }
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                runOnUiThread {
                    val active = engine.preferredInputDevice
                    if (active != null && removedDevices?.any { it.id == active.id } == true) {
                        engine.applyPreferredInputDevice(null)
                        vocalInputLabel = "INSERT"
                        vocalInputSub = "MIC / USB IN"
                    }
                    val activeOut = engine.preferredOutputDevice
                    if (activeOut != null && removedDevices?.any { it.id == activeOut.id } == true) {
                        engine.applyPreferredOutputDevice(null)
                        masterOutputLabel = "STEREO BUS"
                        masterOutputSub = "MAIN L / MAIN R"
                    }
                    refreshDeviceSummary()
                    buildMixerStrips()
                }
            }
        }
        am.registerAudioDeviceCallback(audioDeviceCallback, uiHandler)

        playSplash(true)
    }

    override fun onResume() {
        super.onResume()
        uiHandler.post(meterRunnable)
        try { ytWebView.onResume() } catch (_: Exception) {}
        if (activeMusicEq != "FLAT" || engine.channels[1].eqEnabled) applyMusicSystemEq(engine.channels[1])
    }

    override fun onPause() {
        uiHandler.removeCallbacks(meterRunnable)
        super.onPause()
    }

    override fun onDestroy() {
        try { if (::midiController.isInitialized) midiController.stop() } catch (_: Throwable) {}
        uiHandler.removeCallbacksAndMessages(null)
        engine.stop()
        try { MixerService.stop(this) } catch (_: Exception) {}
        try { ytWebView.destroy() } catch (_: Exception) {}
        playbackRta.stop()
        releaseMusicVisualizer()
        try { startupVoPlayer?.release() } catch (_: Throwable) {}; startupVoPlayer = null
        try { localMusicPlayer?.stop() } catch (_: Throwable) {}; localMusicPlayer = null
        try { musicEqFx?.release() } catch (_: Throwable) {}; musicEqFx = null; musicEqReady = false
        try { musicBassFx?.release() } catch (_: Throwable) {}; musicBassFx = null
        try { musicVirtFx?.release() } catch (_: Throwable) {}; musicVirtFx = null
        try { musicLoudFx?.release() } catch (_: Throwable) {}; musicLoudFx = null
        try { splashShimmerAnimator?.cancel() } catch (_: Throwable) {}; splashShimmerAnimator = null
        stopAllSfx()
        audioDeviceCallback?.let { (getSystemService(Context.AUDIO_SERVICE) as AudioManager).unregisterAudioDeviceCallback(it) }
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    private fun cardBg(fill: Int, stroke: Int = borderColor, radiusDp: Int = 8, strokeDp: Int = 1): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(strokeDp), stroke)
        }

    private fun formatDb(lin: Float): String {
        if (lin <= 0.01f) return "-inf"
        val db = 20.0 * kotlin.math.log10(lin.toDouble())
        return if (db >= 0) String.format("+%.1f dB", db) else String.format("%.1f dB", db)
    }

    private fun buildRoot(): View {
        val frame = FrameLayout(this).apply { setBackgroundColor(bgColor) }
        val app = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor)
            setOnApplyWindowInsetsListener { v, insets ->
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    val sys = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()
                    )
                    val isLandI = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                    v.setPadding(
                        if (isLandI) (sys.left / 2) else sys.left,
                        sys.top,
                        if (isLandI) (sys.right / 2) else sys.right,
                        sys.bottom
                    )
                } else {
                    @Suppress("DEPRECATION")
                    v.setPadding(
                        insets.systemWindowInsetLeft,
                        insets.systemWindowInsetTop,
                        insets.systemWindowInsetRight,
                        insets.systemWindowInsetBottom
                    )
                }
                insets
            }
        }

        // ==================== COMPACT TOPBAR ====================
        val topbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(surfaceColor)
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.splash_emblem)
            scaleType = ImageView.ScaleType.CENTER_CROP
            setOnClickListener { playSplash(true) }
        }
        topbar.addView(logo, LinearLayout.LayoutParams(dp(28), dp(28)).apply { rightMargin = dp(5) })

        val brandCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        brandCol.addView(createBrandWordmark(13.5f, 0.06f, Gravity.START))
        val stRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        statusLed = View(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#4d647a")) }
        }
        stRow.addView(statusLed, LinearLayout.LayoutParams(dp(7), dp(7)).apply { rightMargin = dp(5) })
        val khz = if (engine.sampleRate == 48000) "48 kHz" else "${engine.sampleRate / 1000.0} kHz"
        statusText = TextView(this).apply {
            text = "STANDBY • $khz"
            textSize = 8f
            maxLines = 1
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(mutedText)
        }
        stRow.addView(statusText)
        brandCol.addView(stRow)
        topbar.addView(brandCol)

        gateBadge = TextView(this).apply {
            text = "G:—"
            textSize = 8f
            typeface = Typeface.MONOSPACE
            setTextColor(mutedText)
            background = cardBg(slotBg, borderColor, 6, 1)
            maxLines = 1
            setPadding(dp(5), dp(3), dp(5), dp(3))
        }
        topbar.addView(gateBadge, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = dp(5)
        })
        val saveTopBtn = Button(this).apply {
            text = "STORE"
            textSize = 9.5f
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false; minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
            setPadding(dp(9), dp(7), dp(9), dp(7))
            setTextColor(emeraldColor)
            background = cardBg(slotBg, emeraldColor, 7, 1)
            setOnClickListener { saveMixerState(showToast = true) }
        }
        val lockTop = Button(this).apply {
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            includeFontPadding = false; minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
            setPadding(dp(7), dp(7), dp(7), dp(7))
            setOnClickListener {
                faderLocked = !faderLocked
                applyFaderLockState()
                saveMixerState(false)
                Toast.makeText(this@MainActivity, if (faderLocked) "Fader terkunci" else "Fader dibuka", Toast.LENGTH_SHORT).show()
            }
        }
        topFaderLockBtn = lockTop
        updateFaderLockUi()
        topbar.addView(lockTop, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = dp(5)
        })
        topbar.addView(saveTopBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = dp(5)
        })
        val closeTopBtn = Button(this).apply {
            text = "×"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false; minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setTextColor(redColor)
            background = cardBg(slotBg, Color.parseColor("#69393f"), 7, 1)
            setOnClickListener { showExitDialog() }
        }
        topbar.addView(closeTopBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = dp(5)
        })

        engineBtn = Button(this).apply {
            text = "ENGINE"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false; minHeight = 0; minimumHeight = 0
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setTextColor(Color.parseColor("#0a1724"))
            background = cardBg(accentColor, Color.parseColor("#7ec9f5"), 8, 1)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            minHeight = dp(34)
            setOnClickListener { toggleEngine() }
        }
        topbar.addView(engineBtn)
        app.addView(topbar)

        // ==================== TAB CONTENT AREA ====================
        val contentFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        // TAB 1: MIXER (vertical ScrollView wraps HorizontalScrollView so Landscape never clips faders!)
        val mixerVScroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val mixerScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            setPadding(dp(2), dp(4), dp(2), dp(4))
        }
        mixerContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        mixerScroll.addView(mixerContainer)
        mixerVScroll.addView(mixerScroll, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ))
        tabMixer = mixerVScroll
        contentFrame.addView(tabMixer)

        // TAB 2: DSP / FX
        val fxScroll = ScrollView(this).apply { setPadding(dp(10), dp(10), dp(10), dp(12)) }
        val fxCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val vCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 11, 1)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) }
        }
        vCard.addView(makePanelTitle("FX RACK — TAP TO BYPASS", accentColor))
        vocalFxGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        vCard.addView(vocalFxGrid)
        vCard.addView(makePanelTitle("HARMONY ENGINE", indigoColor).apply { setPadding(0, dp(10), 0, dp(6)) })
        hrmModeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        vCard.addView(hrmModeRow)
        tapBarSlot = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        vCard.addView(tapBarSlot)
        fxCol.addView(vCard)

        val mCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 11, 1)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        mCard.addView(makePanelTitle("SOUND PAD / SFX LIVE", amberColor))
        masterFxGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sfxPadGrid = masterFxGrid
        mCard.addView(sfxPadGrid)
        fxCol.addView(mCard)
        fxScroll.addView(fxCol)
        tabFx = fxScroll
        contentFrame.addView(tabFx)

        // TAB 3: YOUTUBE
        tabYoutube = buildYoutubeTab()
        contentFrame.addView(tabYoutube)

        // TAB 4: PRESET
        val pScroll = ScrollView(this).apply { setPadding(dp(10), dp(10), dp(10), dp(12)) }
        val pCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val pCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 11, 1)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) }
        }
        pCard.addView(makePanelTitle("SETTING & ROUTING", accentColor))
        presetListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        pCard.addView(presetListContainer)
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, 0)
        }
        actionRow.addView(makePillBtn("USB AUDIO ROUTING", true, cyanColor) { showAudioDeviceDialog() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)))
        pCard.addView(actionRow)
        val bufHeader = makePanelTitle("BUFFER & LATENCY AUDIO ENGINE", cyanColor).apply { setPadding(0, dp(10), 0, dp(4)) }
        pCard.addView(bufHeader)
        val bufRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val bufLabels = listOf("ULTRA", "LOW", "SAFE")
        val bufButtons = mutableListOf<Button>()
        val latencyInfoTv = TextView(this).apply {
            textSize = 10f; typeface = Typeface.MONOSPACE; setTextColor(emeraldColor)
            setPadding(dp(2), dp(6), dp(2), 0)
        }
        fun refreshBufUi() {
            val est = when (engine.bufferMode) {
                0 -> "~20–30 ms (terendah)"
                1 -> "~35–48 ms (seimbang)"
                else -> "~85–120 ms (paling aman)"
            }
            val liveTxt = if (engine.isRunning && engine.estimatedLatencyMs > 0) " • terukur ~${engine.estimatedLatencyMs} ms" else ""
            latencyInfoTv.text = "LATENCY: $est$liveTxt"
            bufButtons.forEachIndexed { bIdx, b ->
                val on = engine.bufferMode == bIdx
                b.background = cardBg(if (on) Color.parseColor("#1e3b56") else slotBg, if (on) cyanColor else borderColor, 7, 1)
                b.setTextColor(if (on) Color.WHITE else mutedText)
            }
        }
        bufLabels.forEachIndexed { bIdx, bLbl ->
            val btn = makePillBtn(bLbl, engine.bufferMode == bIdx, cyanColor) {
                engine.bufferMode = bIdx
                if (engine.isRunning) {
                    engine.stop()
                    engine.start()
                    Toast.makeText(this, "Buffer $bLbl diterapkan (LIVE)", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Buffer diset ke $bLbl", Toast.LENGTH_SHORT).show()
                }
                refreshBufUi()
            }
            bufButtons.add(btn)
            bufRow.addView(btn, LinearLayout.LayoutParams(0, dp(34), 1f).apply { if (bIdx < 2) rightMargin = dp(5) })
        }
        pCard.addView(bufRow)
        pCard.addView(latencyInfoTv)
        refreshBufUi()
        deviceSummary = TextView(this).apply {
            textSize = 10.5f
            setTextColor(mutedText)
            setPadding(dp(2), dp(8), dp(2), 0)
        }
        pCard.addView(deviceSummary)
        pCol.addView(pCard)

        // Card 2: TAMPILAN & KONTROL
        val uiCtrlCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 11, 1)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        uiCtrlCard.addView(makePanelTitle("TAMPILAN & KONTROL", cyanColor))
        val toggleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        lateinit var btnKeep: Button
        lateinit var btnHapt: Button
        lateinit var btnSfxBoot: Button
        btnKeep = Button(this).apply {
            isAllCaps = false; typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                keepScreenOnEnabled = !keepScreenOnEnabled
                applyKeepScreenOn()
                saveMixerState(false)
                styleSettingToggle(this, "KEEP AWAKE", keepScreenOnEnabled, emeraldColor)
            }
        }
        btnHapt = Button(this).apply {
            isAllCaps = false; typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                hapticEnabled = !hapticEnabled
                saveMixerState(false)
                styleSettingToggle(this, "HAPTICS", hapticEnabled, amberColor)
            }
        }
        btnSfxBoot = Button(this).apply {
            isAllCaps = false; typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                startupSfxEnabled = !startupSfxEnabled
                saveMixerState(false)
                styleSettingToggle(this, "BOOT SFX", startupSfxEnabled, accentColor)
            }
        }
        styleSettingToggle(btnKeep, "KEEP AWAKE", keepScreenOnEnabled, emeraldColor)
        styleSettingToggle(btnHapt, "HAPTICS", hapticEnabled, amberColor)
        styleSettingToggle(btnSfxBoot, "BOOT SFX", startupSfxEnabled, accentColor)
        toggleRow.addView(btnKeep, LinearLayout.LayoutParams(0, dp(38), 1f).apply { rightMargin = dp(5) })
        toggleRow.addView(btnHapt, LinearLayout.LayoutParams(0, dp(38), 1f).apply { rightMargin = dp(5) })
        toggleRow.addView(btnSfxBoot, LinearLayout.LayoutParams(0, dp(38), 1f))
        uiCtrlCard.addView(toggleRow)
        val directMonBtn = Button(this).apply {
            isAllCaps = false; typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                engine.directMonitorWetOnly = !engine.directMonitorWetOnly
                saveMixerState(false)
                styleSettingToggle(this, "WET ONLY MON", engine.directMonitorWetOnly, cyanColor)
            }
        }
        val lockFaderBtn = Button(this).apply {
            isAllCaps = false; typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                faderLocked = !faderLocked
                applyFaderLockState()
                saveMixerState(false)
                styleSettingToggle(this, "FADER LOCK", faderLocked, amberColor)
                Toast.makeText(this@MainActivity, if (faderLocked) "Fader terkunci (aman dari sentuhan)" else "Fader dibuka", Toast.LENGTH_SHORT).show()
            }
        }
        btnFaderLockRef = lockFaderBtn
        styleSettingToggle(directMonBtn, "WET ONLY MON", engine.directMonitorWetOnly, cyanColor)
        styleSettingToggle(lockFaderBtn, "FADER LOCK", faderLocked, amberColor)
        val extraToggleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) }
        }
        extraToggleRow.addView(directMonBtn, LinearLayout.LayoutParams(0, dp(36), 1f).apply { rightMargin = dp(5) })
        extraToggleRow.addView(lockFaderBtn, LinearLayout.LayoutParams(0, dp(36), 1f))
        uiCtrlCard.addView(extraToggleRow)
        uiCtrlCard.addView(TextView(this).apply {
            text = "Nyalakan saat pakai Direct Monitor Maono PS22 / USB audio agar vokal kering 0 ms & tidak dobel (GLADMIX hanya mengirim efek Reverb, Delay, Harmony & musik)."
            textSize = 9f
            setTextColor(mutedText)
            setPadding(dp(2), dp(4), dp(2), 0)
        })
        pCol.addView(uiCtrlCard)

        // Card 2B: FITUR LIVE PRO v1.5.0 (WAV REC, AUTO-DUCK, SCENES, LANDSCAPE)
        val proLiveCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 11, 1)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        proLiveCard.addView(makePanelTitle("LIVE TOOLS", cyanColor))

        val proRow1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val recBtn = Button(this).apply {
            isAllCaps = false; typeface = Typeface.DEFAULT_BOLD
            setOnClickListener { toggleWavRecording() }
        }
        recBtnRef = recBtn
        styleSettingToggle(
            recBtn,
            if (engine.isRecording) "STOP • ${formatRecTime(engine.getRecordedSeconds())}" else "MASTER REC",
            engine.isRecording,
            redColor
        )

        val duckBtn = Button(this).apply {
            isAllCaps = false; typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                when {
                    !engine.autoDuckEnabled -> { engine.autoDuckEnabled = true; engine.autoDuckDepthDb = 3f }
                    engine.autoDuckDepthDb < 5f -> { engine.autoDuckDepthDb = 6f }
                    engine.autoDuckDepthDb < 8f -> { engine.autoDuckDepthDb = 9f }
                    else -> { engine.autoDuckEnabled = false }
                }
                val lbl = if (!engine.autoDuckEnabled) "DUCK: OFF" else "DUCK: -${engine.autoDuckDepthDb.toInt()}dB"
                styleSettingToggle(this, lbl, engine.autoDuckEnabled, emeraldColor)
                saveMixerState(false)
            }
        }
        val duckLblInit = if (!engine.autoDuckEnabled) "DUCK: OFF" else "DUCK: -${engine.autoDuckDepthDb.toInt()}dB"
        styleSettingToggle(duckBtn, duckLblInit, engine.autoDuckEnabled, emeraldColor)
        proRow1.addView(recBtn, LinearLayout.LayoutParams(0, dp(38), 1f).apply { rightMargin = dp(6) })
        proRow1.addView(duckBtn, LinearLayout.LayoutParams(0, dp(38), 1f))
        proLiveCard.addView(proRow1)

        val proRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        val sceneBtn = makePillBtn("SCENES", false, accentColor) {
            showSceneRecallDialog()
        }
        val orientLabels = arrayOf("LAYAR: AUTO", "LAYAR: PORT", "LAYAR: LAND")
        val orientBtn = Button(this).apply {
            isAllCaps = false; typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                orientationMode = (orientationMode + 1) % 3
                applyOrientationMode()
                styleSettingToggle(this, orientLabels[orientationMode], orientationMode == 2, amberColor)
                saveMixerState(false)
            }
        }
        styleSettingToggle(orientBtn, orientLabels[orientationMode.coerceIn(0, 2)], orientationMode == 2, amberColor)
        proRow2.addView(sceneBtn, LinearLayout.LayoutParams(0, dp(38), 1f).apply { rightMargin = dp(6) })
        proRow2.addView(orientBtn, LinearLayout.LayoutParams(0, dp(38), 1f))
        proLiveCard.addView(proRow2)

        val proRow3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        val autoFxBtn = Button(this).apply {
            isAllCaps = false; typeface = Typeface.DEFAULT_BOLD
            setOnClickListener { toggleAutoFx() }
        }
        autoFxBtnRef = autoFxBtn
        styleSettingToggle(autoFxBtn, if (autoFxEnabled) "AUTO-FX: ON" else "AUTO-FX: OFF", autoFxEnabled, emeraldColor)
        val stageBtn = makePillBtn("STAGE MODE", true, amberColor) { showStageModeDialog() }.apply {
            background = cardBg(Color.parseColor("#241e14"), amberColor, 8, 1)
            setTextColor(Color.parseColor("#fde68a"))
        }
        proRow3.addView(autoFxBtn, LinearLayout.LayoutParams(0, dp(38), 1f).apply { rightMargin = dp(6) })
        proRow3.addView(stageBtn, LinearLayout.LayoutParams(0, dp(38), 1f))
        proLiveCard.addView(proRow3)

        val aaudioBtn = Button(this).apply {
            isAllCaps = false; typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                engine.useAaudio = !engine.useAaudio
                saveMixerState(false)
                styleSettingToggle(this, "AAUDIO LOW-LAT", engine.useAaudio, cyanColor)
                val tip = if (engine.useAaudio) {
                    "AAudio Basic aktif — restart ENGINE (STOP lalu MULAI). Hanya FX dasar."
                } else {
                    "Kembali ke Mode Full FX (Harmony, WAV, Auto-Duck) — restart ENGINE."
                }
                Toast.makeText(this@MainActivity, tip, Toast.LENGTH_LONG).show()
            }
        }
        styleSettingToggle(aaudioBtn, "AAUDIO LOW-LAT", engine.useAaudio, cyanColor)
        proLiveCard.addView(aaudioBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36)).apply { topMargin = dp(6) })

        val statusTv = TextView(this).apply {
            text = if (engine.isRecording) "Sedang merekam stereo WAV 16-bit..." else "REC WAV merekam Vokal+FX+YouTube ke Music/GLADMIX • Izinkan dialog audio sistem saat mulai."
            textSize = 9f
            setTextColor(mutedText)
            setPadding(dp(2), dp(6), dp(2), 0)
        }
        recStatusTv = statusTv
        proLiveCard.addView(statusTv)
        pCol.addView(proLiveCard)

        // Card 3: SOUND PAD SFX VOLUME & TES AUDIO
        val sfxCfgCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 11, 1)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        sfxCfgCard.addView(makePanelTitle("SAMPLER PADS & TEST TONE", amberColor))
        val sfxVolLbl = TextView(this).apply {
            text = "Volume Sound Pad: ${(sfxVolume * 100).roundToInt()}%"
            textSize = 10.5f
            setTextColor(textColor)
            setPadding(dp(2), 0, dp(2), dp(4))
        }
        val sfxSeek = SeekBar(this).apply {
            max = 100
            progress = (sfxVolume * 100).roundToInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, prog: Int, fromUser: Boolean) {
                    sfxVolume = prog / 100f
                    sfxVolLbl.text = "Volume Sound Pad: $prog%"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) { saveMixerState(false) }
            })
        }
        val sfxActRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        sfxActRow.addView(makePillBtn("STOP ALL", false, redColor) {
            stopAllSfx()
            Toast.makeText(this, "Semua SFX dihentikan", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(0, dp(36), 1f).apply { rightMargin = dp(6) })
        sfxActRow.addView(makePillBtn("TEST TONE", false, emeraldColor) {
            playSfxPad("4")
            Toast.makeText(this, "Memutar nada tes...", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(0, dp(36), 1f))
        sfxCfgCard.addView(sfxVolLbl)
        sfxCfgCard.addView(sfxSeek)
        sfxCfgCard.addView(sfxActRow)
        pCol.addView(sfxCfgCard)

        // Card 3B: MIDI CONTROLLER (M-VAVE SMC-Mixer / USB MIDI / Bluetooth MIDI)
        val midiCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 12, 1)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            }
        }
        midiCard.addView(makePanelTitle("MIDI CONTROLLER (M-VAVE SMC / USB / BT)", indigoColor))
        val initNames = if (::midiController.isInitialized) midiController.getConnectedDeviceNames() else emptyList()
        val mStatTv = TextView(this).apply {
            text = if (initNames.isEmpty()) "STATUS: BELUM ADA PERANGKAT MIDI" else "TERHUBUNG: ${initNames.joinToString(", ")}"
            textSize = 10.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (initNames.isEmpty()) mutedText else emeraldColor)
            setPadding(0, dp(4), 0, dp(2))
        }
        midiStatusTv = mStatTv
        midiCard.addView(mStatTv)
        val mLastTv = TextView(this).apply {
            text = "Colok USB-C MIDI atau pasangkan Bluetooth MIDI (M-VAVE SMC-Mixer), lalu tekan MIDI LEARN."
            textSize = 9.5f
            setTextColor(mutedText)
            setPadding(0, 0, 0, dp(6))
        }
        midiLastTv = mLastTv
        midiCard.addView(mLastTv)
        val midiBtnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        midiBtnRow.addView(makePillBtn("SCAN MIDI", false, cyanColor) {
            midiController.scanAndConnect()
            Toast.makeText(this, "Memindai perangkat MIDI...", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(0, dp(36), 1f).apply { rightMargin = dp(5) })
        midiBtnRow.addView(makePillBtn("MIDI LEARN", true, indigoColor) {
            showMidiLearnDialog()
        }, LinearLayout.LayoutParams(0, dp(36), 1.15f).apply { rightMargin = dp(5) })
        midiBtnRow.addView(makePillBtn("RESET", false, amberColor) {
            midiController.clearAllBindings()
            Toast.makeText(this, "Mapping MIDI direset", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(0, dp(36), 0.7f))
        midiCard.addView(midiBtnRow)
        pCol.addView(midiCard)

        // Card 4: QUICK RESET (ringkas — seluruh preset ada di SETTING & ROUTING)
        val qPresetCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 11, 1)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        qPresetCard.addView(makePanelTitle("QUICK RESET", indigoColor))
        val qResetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val flatMusicQuickBtn = makePillBtn("FLAT EQ CH 2", false, cyanColor) {
            val ch1 = engine.channels[1]
            ch1.setEqArrays(floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f), null, null)
            ch1.eqEnabled = false
            activeMusicEq = "FLAT"
            applyMusicSystemEq(ch1)
            buildMusicEqRow()
            Toast.makeText(this, "EQ Musik CH 2 di-reset ke FLAT", Toast.LENGTH_SHORT).show()
        }
        val resetBtn = makePillBtn("RESET DEFAULT", false, redColor) {
            AlertDialog.Builder(this)
                .setTitle("Reset ke Default?")
                .setMessage("Kembalikan semua efek, EQ, dan pengaturan ke nilai awal?")
                .setPositiveButton("Reset") { _, _ ->
                    presetManager.applyPreset("Flat Studio", engine)
                    sfxVolume = 0.90f
                    keepScreenOnEnabled = true
                    hapticEnabled = true
                    startupSfxEnabled = true
                    faderLocked = false
                    applyKeepScreenOn()
                    applyFaderLockState()
                    sfxSeek.progress = 90
                    styleSettingToggle(btnKeep, "KEEP AWAKE", true, emeraldColor)
                    styleSettingToggle(btnHapt, "HAPTICS", true, amberColor)
                    styleSettingToggle(btnSfxBoot, "BOOT SFX", true, accentColor)
                    btnFaderLockRef?.let { styleSettingToggle(it, "FADER LOCK", false, amberColor) }
                    saveMixerState(false)
                    buildFxTab()
                    buildMixerStrips()
                    buildPresetTab()
                    buildMusicEqRow()
                    Toast.makeText(this, "Reset ke default selesai", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Batal", null)
                .show()
        }
        qResetRow.addView(flatMusicQuickBtn, LinearLayout.LayoutParams(0, dp(36), 1f).apply { rightMargin = dp(6) })
        qResetRow.addView(resetBtn, LinearLayout.LayoutParams(0, dp(36), 1f))
        qPresetCard.addView(qResetRow)
        pCol.addView(qPresetCard)

        val aboutCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 11, 1)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        aboutCard.addView(makePanelTitle("SYSTEM INFO", accentColor))
        val eBadge = TextView(this).apply {
            text = when {
                engine.isAaudioActive -> "ENGINE: NATIVE C++ AAUDIO (~${engine.estimatedLatencyMs} ms)"
                engine.isNativeDspActive -> "DSP & EQ ENGINE: NATIVE C++ (AKTIF)"
                else -> "DSP & EQ ENGINE: KOTLIN FALLBACK"
            }
            textSize = 9.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (engine.isNativeDspActive) emeraldColor else amberColor)
            setPadding(0, 0, 0, dp(6))
        }
        engineBadgeTv = eBadge
        aboutCard.addView(eBadge)
        aboutCard.addView(TextView(this).apply {
            text = "GLADMIX adalah sebuah digital mixer untuk streamer, penyanyi karaoke, dan konten kreator. Hadir dengan kontrol vokal presisi, efek real-time berlatensi rendah, dan performa panggung profesional langsung dari genggamanmu."
            textSize = 11.5f
            setTextColor(textColor)
            setLineSpacing(dp(2).toFloat(), 1.18f)
        })
        var easterTapCount = 0
        var easterLastTapMs = 0L
        aboutCard.addView(TextView(this).apply {
            text = "BY GLADYS"
            textSize = 9.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.22f
            setTextColor(Color.parseColor("#8ab8d9"))
            gravity = Gravity.END
            setPadding(0, dp(10), 0, 0)
                    setOnClickListener {
                val now = System.currentTimeMillis()
                if (now - easterLastTapMs > 2200L) easterTapCount = 0
                easterLastTapMs = now
                easterTapCount++
                if (easterTapCount >= 7) {
                    easterTapCount = 0
                    if (hapticEnabled) performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("GLADMIX • CREATOR")
                        .setMessage("Built by Casp_\n\nMix your voice, mix your live.\nStudio console crafted for creators.")
                        .setPositiveButton("Mantap", null)
                        .show()
                }
            }
        })
        val licenseCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 11, 1)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        licenseCard.addView(makePanelTitle("LISENSI & AKTIVASI", amberColor))
        val licTv = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(2), 0, dp(4))
        }
        licenseStatusTv = licTv
        licenseCard.addView(licTv)
        licenseCard.addView(TextView(this).apply {
            text = "ID Perangkat: ${LicenseManager.getDeviceId(this@MainActivity)}"
            textSize = 10.5f
            setTextColor(mutedText)
            setPadding(0, 0, 0, dp(8))
        })
        licenseCard.addView(makePillBtn("AKTIVASI / LIHAT KODE", true, accentColor) {
            showLicenseDialog()
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36)))
        updateLicenseCardUi()
        pCol.addView(licenseCard)
        pCol.addView(aboutCard)
        pScroll.addView(pCol)
        tabPreset = pScroll
        contentFrame.addView(tabPreset)

        app.addView(contentFrame)

        // ==================== BOTTOM THUMB DOCK ====================
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(surfaceColor)
            setPadding(dp(8), dp(6), dp(8), dp(8))
        }
        val tabs = listOf("MIXER", "FX RACK", "MEDIA", "SYSTEM")
        dockButtons.clear()
        tabs.forEachIndexed { idx, title ->
            val b = Button(this).apply {
                text = title
                textSize = 10f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(4), dp(8), dp(4), dp(8))
                minHeight = dp(40)
                setOnClickListener { switchTab(idx) }
            }
            dockButtons.add(b)
            dock.addView(b, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                if (idx < tabs.lastIndex) rightMargin = dp(5)
            })
        }
        app.addView(dock)
        frame.addView(app)

        // ==================== SPLASH OVERLAY ====================
        midiController = MidiControllerManager(
            context = this,
            onControlAction = { key, norm, _ -> applyMidiAction(key, norm) },
            onStatusChanged = { names ->
                midiStatusTv?.text = if (names.isEmpty()) {
                    "STATUS: BELUM ADA PERANGKAT MIDI"
                } else {
                    "TERHUBUNG: ${names.joinToString(", ")}"
                }
                midiStatusTv?.setTextColor(if (names.isEmpty()) mutedText else emeraldColor)
            },
            onMidiActivity = { summary ->
                midiLastTv?.text = "MIDI masuk: $summary"
            }
        )
        midiController.start()

        splashOverlay = buildSplashOverlay()
        frame.addView(splashOverlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        return frame
    }

    private fun switchTab(idx: Int) {
        tabMixer.visibility = if (idx == 0) View.VISIBLE else View.GONE
        tabFx.visibility = if (idx == 1) View.VISIBLE else View.GONE
        tabYoutube.visibility = if (idx == 2) View.VISIBLE else View.GONE
        tabPreset.visibility = if (idx == 3) View.VISIBLE else View.GONE
        dockButtons.forEachIndexed { i, b ->
            val on = i == idx
            b.background = cardBg(if (on) Color.parseColor("#1d344a") else Color.TRANSPARENT, if (on) accentColor else Color.TRANSPARENT, 8, 1)
            b.setTextColor(if (on) accentColor else mutedText)
        }
    }

    private fun makePanelTitle(txt: String, color: Int): TextView = TextView(this).apply {
        text = txt
        textSize = 10.5f
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.07f
        setTextColor(color)
        setPadding(0, 0, 0, dp(8))
    }

    private fun makePillBtn(txt: String, active: Boolean, activeColor: Int = accentColor, onClick: () -> Unit): Button =
        Button(this).apply {
            text = txt
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (active) Color.WHITE else mutedText)
            background = cardBg(if (active) Color.parseColor("#1e3b56") else slotBg, if (active) activeColor else borderColor, 7, 1)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            minHeight = dp(34)
            minimumWidth = 0
            setOnClickListener { onClick() }
        }

    private fun makeSecTag(txt: String): TextView = TextView(this).apply {
        text = txt
        textSize = 8f
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.09f
        setTextColor(mutedText)
        gravity = Gravity.CENTER
        setPadding(0, dp(2), 0, dp(2))
    }

    private fun makeSlotBtn(label: String, on: Boolean, activeColor: Int = accentColor, onClick: () -> Unit): Button =
        Button(this).apply {
            text = if (on) "● $label" else "○ $label"
            textSize = 8.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            isAllCaps = false
            setTextColor(if (on) textColor else mutedText)
            background = cardBg(if (on) Color.parseColor("#1c354c") else slotBg, if (on) activeColor else Color.parseColor("#2b3e52"), 5, 1)
            setPadding(dp(6), dp(2), dp(4), dp(2))
            minHeight = dp(24)
            minimumHeight = dp(24)
            setOnClickListener { onClick() }
        }

    private fun makeSendBar(label: String, initial: Int, onLabelClick: (() -> Unit)? = null, onChange: (Int) -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg(slotBg, Color.parseColor("#2b3e52"), 4, 1)
            setPadding(dp(4), dp(2), dp(4), dp(2))
            addView(TextView(this@MainActivity).apply {
                text = if (onLabelClick != null) "$label▾" else label
                textSize = 7.2f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (onLabelClick != null) cyanColor else mutedText)
                layoutParams = LinearLayout.LayoutParams(dp(34), LinearLayout.LayoutParams.WRAP_CONTENT)
                if (onLabelClick != null) setOnClickListener { onLabelClick() }
            })
            addView(SeekBar(this@MainActivity).apply {
                max = 100
                progress = initial.coerceIn(0, 100)
                layoutParams = LinearLayout.LayoutParams(0, dp(20), 1f)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                        if (fromUser) onChange(p)
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            })
        }

    private fun formatInputTypeTag(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "HEADSET"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET -> "BT"
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "MIC HP"
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL -> "LINE"
        else -> "IN"
    }

    private val pluginCatalog = arrayOf(
        "Pro EQ 7-Band",
        "Graphic EQ 7-Band",
        "Dynamic EQ",
        "Ping Pong Delay",
        "Chorus",
        "Stereo Widener",
        "Delay/Echo",
        "Reverb",
        "Clarity/Air",
        "Compressor",
        "Noise Gate",
        "HPF / Low Cut",
        "De-Esser",
        "Harmony",
        "Kosong"
    )

    private fun setSlotPluginState(ch: ChannelState, name: String, enabled: Boolean) {
        val l = name.lowercase()
        when {
            l.contains("dyn") -> ch.dynEqEnabled = enabled
            l.contains("eq") -> ch.eqEnabled = enabled
            l.contains("ping") -> ch.pingPongEnabled = enabled
            l.contains("chorus") -> ch.chorusEnabled = enabled
            l.contains("widen") -> ch.widenerEnabled = enabled
            l.contains("delay") || l.contains("echo") -> ch.delayEnabled = enabled
            l.contains("reverb") -> ch.reverbEnabled = enabled
            l.contains("clarity") || l.contains("air") -> ch.clarityEnabled = enabled
            l.contains("comp") -> ch.compEnabled = enabled
            l.contains("gate") -> ch.gateEnabled = enabled
            l.contains("hpf") || l.contains("cut") -> { ch.hpfEnabled = enabled; engine.syncFilters(ch.index) }
            l.contains("de-ess") || l.contains("deess") -> ch.deEsserEnabled = enabled
            l.contains("harm") -> {
                ch.harmonyEnabled = enabled
                engine.channels[2].harmonyEnabled = enabled
                if (enabled) ensureHarmonyAudible()
            }
        }
    }

    private fun ensureHarmonyAudible() {
        val fx = engine.channels[2]
        if (engine.harmonyMix < 0.45f) engine.harmonyMix = 0.45f
        if (fx.harmonySend < 0.65f) fx.harmonySend = 0.65f
        if (engine.useAaudio) {
            Toast.makeText(this, "Info: Mode AAUDIO LOW-LAT tidak memproses Harmony. Matikan di SYSTEM.", Toast.LENGTH_LONG).show()
        } else if (autoFxMutedByPause) {
            Toast.makeText(this, "Info: AUTO-FX sedang menahan efek karena YouTube pause.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun isSlotPluginEnabled(ch: ChannelState, name: String): Boolean {
        val l = name.lowercase()
        return when {
            l.contains("eq") -> ch.eqEnabled
            l.contains("ping") -> ch.pingPongEnabled
            l.contains("chorus") -> ch.chorusEnabled
            l.contains("widen") -> ch.widenerEnabled
            l.contains("delay") || l.contains("echo") -> ch.delayEnabled
            l.contains("reverb") -> ch.reverbEnabled
            l.contains("clarity") || l.contains("air") -> ch.clarityEnabled
            l.contains("comp") -> ch.compEnabled
            l.contains("gate") -> ch.gateEnabled
            l.contains("hpf") || l.contains("cut") -> ch.hpfEnabled
            l.contains("de-ess") || l.contains("deess") -> ch.deEsserEnabled
            l.contains("harm") -> ch.harmonyEnabled
            else -> false
        }
    }

    private fun openPluginPicker(safeIdx: Int, slotKey: String) {
        val ch = engine.channels[safeIdx]
        val prevName = customPluginNames[slotKey] ?: ""
        val dialog = android.app.Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.setCanceledOnTouchOutside(true)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(Color.parseColor("#141923"), borderColor, 14, 1)
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }
        val hdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(this).apply {
            text = "PLUGIN RACK • ${ch.name}"
            textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(textColor)
        })
        titleCol.addView(TextView(this).apply {
            text = "Pilih efek untuk Slot Insert"
            textSize = 9.5f; setTextColor(mutedText)
        })
        hdr.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        hdr.addView(TextView(this).apply {
            text = "✕"; textSize = 15f; setTextColor(mutedText); setPadding(dp(8), dp(2), dp(4), dp(2))
            setOnClickListener { dialog.dismiss() }
        })
        root.addView(hdr, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        val scrollP = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scrollP.addView(body)

        fun addCategory(title: String, accentCol: Int, items: List<String>) {
            body.addView(TextView(this).apply {
                text = title; textSize = 9f; typeface = Typeface.DEFAULT_BOLD; setTextColor(accentCol)
                setPadding(dp(2), dp(8), dp(2), dp(5))
            })
            var i = 0
            while (i < items.size) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                for (c in 0..1) {
                    if (i + c < items.size) {
                        val pName = items[i + c]
                        val isCur = (pName == prevName)
                        val tile = TextView(this).apply {
                            text = pName
                            textSize = 9.8f
                            typeface = Typeface.DEFAULT_BOLD
                            setTextColor(if (isCur) Color.WHITE else textColor)
                            gravity = Gravity.CENTER_VERTICAL
                            maxLines = 1
                            ellipsize = android.text.TextUtils.TruncateAt.END
                            background = cardBg(if (isCur) Color.parseColor("#1e2d3d") else slotBg, if (isCur) accentCol else borderColor, 8, 1)
                            setPadding(dp(10), dp(9), dp(8), dp(9))
                            setOnClickListener {
                                dialog.dismiss()
                                if (prevName.isNotBlank() && prevName != pName) setSlotPluginState(ch, prevName, false)
                                customPluginNames[slotKey] = pName
                                setSlotPluginState(ch, pName, true)
                                buildMixerStrips()
                                showPluginSlotDialog(safeIdx, slotKey, pName, true) {
                                    val cur = isSlotPluginEnabled(ch, pName)
                                    setSlotPluginState(ch, pName, !cur)
                                }
                            }
                        }
                        row.addView(tile, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (c == 0) rightMargin = dp(6)
                        })
                    } else {
                        row.addView(View(this), LinearLayout.LayoutParams(0, dp(1), 1f))
                    }
                }
                body.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })
                i += 2
            }
        }

        addCategory("EQ & TONE", cyanColor, listOf("Pro EQ 7-Band", "Graphic EQ 7-Band", "Dynamic EQ", "HPF / Low Cut", "Clarity/Air"))
        addCategory("DYNAMICS", amberColor, listOf("Compressor", "Noise Gate", "De-Esser"))
        addCategory("SPACE & MODULATION", indigoColor, listOf("Reverb", "Delay/Echo", "Ping Pong Delay", "Chorus", "Stereo Widener", "Harmony"))

        root.addView(scrollP, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(340)))

        if (prevName.isNotBlank() && !prevName.equals("Kosong", ignoreCase = true)) {
            root.addView(makePillBtn("KOSONGKAN SLOT", false, redColor) {
                dialog.dismiss()
                setSlotPluginState(ch, prevName, false)
                customPluginNames[slotKey] = ""
                buildMixerStrips()
            }.apply {
                textSize = 9.5f
                background = cardBg(Color.parseColor("#2b1b20"), redColor, 8, 1)
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36)).apply { topMargin = dp(10) })
        }

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.90f).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    private fun showPluginSlotDialog(chIdx: Int, slotKey: String, currentName: String, isOn: Boolean, toggleAction: () -> Unit) {
        val safeIdx = chIdx.coerceIn(0, engine.channels.size - 1)
        val ch = engine.channels[safeIdx]
        if (currentName.isBlank() || currentName.equals("Kosong", ignoreCase = true) || currentName.startsWith("+")) {
            openPluginPicker(safeIdx, slotKey)
            return
        }
        val lower = currentName.lowercase()

        if (lower.contains("graphic")) {
            showGraphicEqDialog(safeIdx)
            return
        }
        if (lower.contains("dyn")) {
            // Fall through to dedicated Dynamic EQ studio dialog below
        } else if (lower.contains("eq")) {
            showVisualEqDialog(safeIdx, slotKey, currentName)
            return
        }

        val pluginAccent = when {
            lower.contains("reverb") -> emeraldColor
            lower.contains("comp") || lower.contains("gate") || lower.contains("delay") || lower.contains("echo") -> amberColor
            lower.contains("ping") || lower.contains("chorus") || lower.contains("widen") || lower.contains("harm") -> indigoColor
            else -> cyanColor
        }

        val dialog = android.app.Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.setCanceledOnTouchOutside(true)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 16, 1)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        // Studio header: Title + ON/BYPASS pill + X close
        var activeState = isOn
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        header.addView(TextView(this).apply {
            text = currentName.uppercase()
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
            letterSpacing = 0.04f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        lateinit var footerBypassBtn: TextView
        val onTogglePill = TextView(this).apply {
            textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setPadding(dp(12), dp(5), dp(12), dp(5))
        }
        fun syncActiveUi() {
            onTogglePill.text = if (activeState) "ON" else "BYPASS"
            onTogglePill.setTextColor(if (activeState) Color.parseColor("#08131d") else mutedText)
            onTogglePill.background = cardBg(if (activeState) pluginAccent else slotBg, if (activeState) pluginAccent else borderColor, 14, 1)
            footerBypassBtn.text = if (activeState) "BYPASS" else "ENABLE"
            footerBypassBtn.setTextColor(if (activeState) mutedText else emeraldColor)
            footerBypassBtn.background = cardBg(slotBg, if (activeState) borderColor else emeraldColor, 9, 1)
        }
        val doToggle: () -> Unit = {
            toggleAction()
            activeState = !activeState
            syncActiveUi()
            buildMixerStrips()
        }
        onTogglePill.setOnClickListener { doToggle() }
        header.addView(onTogglePill, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(26)).apply { rightMargin = dp(8) })
        header.addView(TextView(this).apply {
            text = "×"; textSize = 18f; typeface = Typeface.DEFAULT_BOLD; setTextColor(mutedText); gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(4), 0)
            setOnClickListener { buildMixerStrips(); dialog.dismiss() }
        })
        root.addView(header)

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        var grHandler: android.os.Handler? = null
        var grRunnable: Runnable? = null

        fun makeGraphCard(heightDp: Int, drawFn: (android.graphics.Canvas, Int, Int) -> Unit): View =
            object : View(this@MainActivity) {
                override fun onDraw(canvas: android.graphics.Canvas) {
                    super.onDraw(canvas)
                    val w = width; val h = height
                    if (w <= 0 || h <= 0) return
                    val bgP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#0b0f16")
                    }
                    canvas.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), dp(10).toFloat(), dp(10).toFloat(), bgP)
                    val bdrP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        style = android.graphics.Paint.Style.STROKE; strokeWidth = dp(1).toFloat(); color = borderColor
                    }
                    canvas.drawRoundRect(1f, 1f, w - 1f, h - 1f, dp(10).toFloat(), dp(10).toFloat(), bdrP)
                    val gP = android.graphics.Paint().apply {
                        strokeWidth = 1f; color = Color.parseColor("#182130")
                    }
                    for (i in 1..3) {
                        val yy = h * i / 4f
                        canvas.drawLine(dp(8).toFloat(), yy, w - dp(8).toFloat(), yy, gP)
                    }
                    for (i in 1..3) {
                        val xx = w * i / 4f
                        canvas.drawLine(xx, dp(8).toFloat(), xx, h - dp(8).toFloat(), gP)
                    }
                    drawFn(canvas, w, h)
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(heightDp)).apply { bottomMargin = dp(10) }
            }

        fun addKnobRow(knobs: List<RotaryKnobView>, knobSizeDp: Int = 78) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, dp(6))
            }
            knobs.forEach { k ->
                row.addView(k, LinearLayout.LayoutParams(0, dp(knobSizeDp), 1f))
            }
            body.addView(row)
        }

        when {
            lower.contains("reverb") -> {
                lateinit var graphView: View
                graphView = makeGraphCard(108) { canvas, w, h ->
                    val pad = dp(12).toFloat()
                    val gw = w - pad * 2f; val gh = h - pad * 2f
                    val decayMul = when (engine.reverbMode) { 0 -> 2.8f; 1 -> 1.45f; 2 -> 2.0f; else -> 1.75f }
                    val sizeFactor = (0.35f + engine.reverbRoomSize * 0.95f)
                    val mixAmp = (0.18f + engine.reverbMix * 0.80f).coerceIn(0.15f, 0.98f)
                    val path = android.graphics.Path()
                    val fillPath = android.graphics.Path()
                    path.moveTo(pad, h - pad)
                    fillPath.moveTo(pad, h - pad)
                    val steps = 48
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        val attack = (t / 0.08f).coerceAtMost(1f)
                        val env = attack * kotlin.math.exp(-t * decayMul / sizeFactor) * mixAmp
                        val ripple = 1f + 0.07f * kotlin.math.sin(t * 22f)
                        val x = pad + t * gw
                        val y = (h - pad) - (env * ripple).coerceIn(0f, 0.95f) * gh
                        path.lineTo(x, y); fillPath.lineTo(x, y)
                    }
                    fillPath.lineTo(pad + gw, h - pad); fillPath.close()
                    canvas.drawPath(fillPath, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb(60, Color.red(emeraldColor), Color.green(emeraldColor), Color.blue(emeraldColor))
                    })
                    canvas.drawPath(path, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        style = android.graphics.Paint.Style.STROKE; strokeWidth = dp(2).toFloat(); color = emeraldColor
                    })
                }
                body.addView(graphView)

                val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(8)) }
                val modeBtns = ArrayList<TextView>()
                fun updateRevModeUi() {
                    VocalReverb.MODE_LABELS.forEachIndexed { i, _ ->
                        val active = engine.reverbMode == i
                        modeBtns[i].background = cardBg(if (active) Color.parseColor("#0f3a2e") else slotBg, if (active) emeraldColor else borderColor, 8, 1)
                        modeBtns[i].setTextColor(if (active) Color.WHITE else mutedText)
                    }
                    graphView.invalidate()
                }
                VocalReverb.MODE_LABELS.forEachIndexed { idx, label ->
                    val btn = makePillBtn(label, engine.reverbMode == idx, emeraldColor) {
                        engine.reverbMode = idx
                        fxBusStateRef().reverbEnabled = true
                        updateRevModeUi()
                        refreshAll()
                    }
                    btn.textSize = 9.2f
                    modeBtns.add(btn)
                    modeRow.addView(btn, LinearLayout.LayoutParams(0, dp(32), 1f).apply {
                        if (idx < VocalReverb.MODE_LABELS.lastIndex) rightMargin = dp(4)
                    })
                }
                body.addView(modeRow)

                val kMix = RotaryKnobView(this, "MIX", 0f, 100f, engine.reverbMix * 100f, false, emeraldColor, { "${it.roundToInt()}%" }) { v, _ ->
                    engine.reverbMix = v / 100f; graphView.invalidate()
                }
                val kRoom = RotaryKnobView(this, "ROOM", 10f, 100f, engine.reverbRoomSize * 100f, false, emeraldColor, { "${it.roundToInt()}%" }) { v, _ ->
                    engine.reverbRoomSize = v / 100f; graphView.invalidate()
                }
                val kSend = RotaryKnobView(this, "FX SEND", 0f, 100f, fxBusStateRef().reverbSend * 100f, false, emeraldColor, { "${it.roundToInt()}%" }) { v, _ ->
                    fxBusStateRef().reverbSend = v / 100f
                }
                addKnobRow(listOf(kMix, kRoom, kSend))
            }
            lower.contains("comp") -> {
                val topRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(112)).apply { bottomMargin = dp(10) }
                }
                lateinit var curveView: View
                curveView = object : View(this@MainActivity) {
                    override fun onDraw(canvas: android.graphics.Canvas) {
                        super.onDraw(canvas)
                        val w = width; val h = height; val pad = dp(10).toFloat()
                        val gw = w - pad * 2f; val gh = h - pad * 2f
                        canvas.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), dp(10).toFloat(), dp(10).toFloat(),
                            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0b0f16") })
                        canvas.drawRoundRect(1f, 1f, w - 1f, h - 1f, dp(10).toFloat(), dp(10).toFloat(),
                            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                style = android.graphics.Paint.Style.STROKE; strokeWidth = dp(1).toFloat(); color = borderColor
                            })
                        val dashP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            style = android.graphics.Paint.Style.STROKE; strokeWidth = 2f; color = Color.parseColor("#2c384b")
                            pathEffect = android.graphics.DashPathEffect(floatArrayOf(8f, 8f), 0f)
                        }
                        canvas.drawLine(pad, h - pad, w - pad, pad, dashP)
                        val thr = ch.compThresholdDb; val ratio = ch.compRatio.coerceAtLeast(1f)
                        val path = android.graphics.Path()
                        val steps = 40
                        for (i in 0..steps) {
                            val inDb = -48f + (i.toFloat() / steps) * 48f
                            val outDb = if (inDb <= thr) inDb else thr + (inDb - thr) / ratio
                            val x = pad + ((inDb + 48f) / 48f) * gw
                            val y = (h - pad) - ((outDb + 48f) / 48f).coerceIn(0f, 1f) * gh
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        canvas.drawPath(path, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            style = android.graphics.Paint.Style.STROKE; strokeWidth = dp(2).toFloat(); color = amberColor
                        })
                    }
                }
                topRow.addView(curveView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { rightMargin = dp(8) })

                val grBox = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                    background = cardBg(Color.parseColor("#0b0f16"), borderColor, 10, 1)
                    setPadding(dp(8), dp(8), dp(8), dp(6))
                }
                val grBarFill = View(this).apply { background = cardBg(amberColor, amberColor, 4, 0) }
                val grTrack = android.widget.FrameLayout(this).apply {
                    background = cardBg(Color.parseColor("#182130"), borderColor, 4, 0)
                    addView(grBarFill, android.widget.FrameLayout.LayoutParams(dp(14), 0, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
                }
                val grText = TextView(this).apply {
                    text = "0.0 dB"; textSize = 8.5f; typeface = Typeface.MONOSPACE; setTextColor(amberColor); gravity = Gravity.CENTER
                }
                grBox.addView(TextView(this).apply { text = "GR"; textSize = 8.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(mutedText) })
                grBox.addView(grTrack, LinearLayout.LayoutParams(dp(16), 0, 1f).apply { topMargin = dp(4); bottomMargin = dp(4) })
                grBox.addView(grText)
                topRow.addView(grBox, LinearLayout.LayoutParams(dp(58), LinearLayout.LayoutParams.MATCH_PARENT))
                body.addView(topRow)

                val kThr = RotaryKnobView(this, "THRESH", -36f, 0f, ch.compThresholdDb, false, amberColor, { "${it.roundToInt()} dB" }) { v, _ ->
                    ch.compThresholdDb = v; curveView.invalidate()
                }
                val kRatio = RotaryKnobView(this, "RATIO", 1.0f, 8.0f, ch.compRatio, false, amberColor, { String.format("%.1f:1", it) }) { v, _ ->
                    ch.compRatio = v; curveView.invalidate()
                }
                val kMake = RotaryKnobView(this, "MAKEUP", 0f, 12f, ch.compMakeupDb, false, amberColor, { "+${it.roundToInt()} dB" }) { v, _ ->
                    ch.compMakeupDb = v
                }

                val presetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(8)) }
                listOf(Triple("SOFT", -22f, 2.2f), Triple("VOCAL", -18f, 3.5f), Triple("TIGHT", -14f, 6.0f)).forEachIndexed { i, (lbl, t, r) ->
                    val b = makePillBtn(lbl, kotlin.math.abs(ch.compRatio - r) < 0.6f, amberColor) {
                        ch.compThresholdDb = t; ch.compRatio = r; ch.compMakeupDb = if (i == 2) 6f else if (i == 1) 4f else 2f
                        kThr.value = t; kRatio.value = r; kMake.value = ch.compMakeupDb
                        curveView.invalidate()
                    }
                    b.textSize = 9.5f
                    presetRow.addView(b, LinearLayout.LayoutParams(0, dp(30), 1f).apply { if (i < 2) rightMargin = dp(4) })
                }
                body.addView(presetRow)
                addKnobRow(listOf(kThr, kRatio, kMake))

                val h = android.os.Handler(android.os.Looper.getMainLooper())
                val rr = object : Runnable {
                    override fun run() {
                        val gr = kotlin.math.abs(engine.compGainReductionDb).coerceIn(0f, 18f)
                        grText.text = String.format("-%.1f", gr)
                        val maxH = grTrack.height
                        if (maxH > 0) {
                            val lp = grBarFill.layoutParams
                            lp.height = ((gr / 18f) * maxH).roundToInt()
                            grBarFill.layoutParams = lp
                        }
                        h.postDelayed(this, 60L)
                    }
                }
                grHandler = h; grRunnable = rr; h.post(rr)
            }
            lower.contains("ping") -> {
                lateinit var gv: View
                gv = makeGraphCard(96) { canvas, w, h ->
                    val pad = dp(12).toFloat(); val gw = w - pad * 2f; val gh = h - pad * 2f
                    val fb = engine.pingPongFeedback.coerceIn(0.05f, 0.85f)
                    val taps = 8
                    val barW = dp(10).toFloat()
                    val midY = h * 0.5f
                    for (i in 0 until taps) {
                        val amp = kotlin.math.pow(fb.toDouble(), i.toDouble()).toFloat() * (0.3f + engine.pingPongMix * 0.7f)
                        val x = pad + (i.toFloat() / (taps - 1).coerceAtLeast(1)) * (gw - barW)
                        val len = (amp * gh * 0.45f).coerceAtLeast(dp(3).toFloat())
                        val isL = (i % 2 == 0)
                        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = if (isL) cyanColor else indigoColor
                        }
                        if (isL) canvas.drawRoundRect(x, midY - len, x + barW, midY - 2f, 4f, 4f, p)
                        else canvas.drawRoundRect(x, midY + 2f, x + barW, midY + len, 4f, 4f, p)
                    }
                }
                body.addView(gv)
                addKnobRow(listOf(
                    RotaryKnobView(this, "MIX", 0f, 100f, engine.pingPongMix * 100f, false, indigoColor, { "${it.roundToInt()}%" }) { v, _ -> engine.pingPongMix = v / 100f; gv.invalidate() },
                    RotaryKnobView(this, "FEEDBACK", 0f, 80f, engine.pingPongFeedback * 100f, false, indigoColor, { "${it.roundToInt()}%" }) { v, _ -> engine.pingPongFeedback = v / 100f; gv.invalidate() },
                    RotaryKnobView(this, "TIME", 60f, 900f, engine.pingPongDelayMs.toFloat(), false, indigoColor, { "${it.roundToInt()}ms" }) { v, _ -> engine.pingPongDelayMs = v.roundToInt(); gv.invalidate() },
                    RotaryKnobView(this, "SPREAD", 0f, 100f, engine.pingPongSpread * 100f, false, indigoColor, { "${it.roundToInt()}%" }) { v, _ -> engine.pingPongSpread = v / 100f }
                ), 72)
            }
            lower.contains("delay") || lower.contains("echo") -> {
                lateinit var gv: View
                gv = makeGraphCard(96) { canvas, w, h ->
                    val pad = dp(14).toFloat(); val gw = w - pad * 2f; val gh = h - pad * 2f
                    val fb = engine.echoFeedback.coerceIn(0.05f, 0.85f)
                    val taps = 7
                    val barW = dp(12).toFloat()
                    for (i in 0 until taps) {
                        val amp = kotlin.math.pow(fb.toDouble(), i.toDouble()).toFloat() * (0.28f + engine.echoMix * 0.72f)
                        val x = pad + (i.toFloat() / (taps - 1).coerceAtLeast(1)) * (gw - barW)
                        val top = (h - pad) - amp * gh
                        canvas.drawRoundRect(x, top, x + barW, h - pad, 4f, 4f,
                            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = amberColor })
                    }
                }
                body.addView(gv)
                addKnobRow(listOf(
                    RotaryKnobView(this, "MIX", 0f, 100f, engine.echoMix * 100f, false, amberColor, { "${it.roundToInt()}%" }) { v, _ -> engine.echoMix = v / 100f; gv.invalidate() },
                    RotaryKnobView(this, "FEEDBACK", 0f, 78f, engine.echoFeedback * 100f, false, amberColor, { "${it.roundToInt()}%" }) { v, _ -> engine.echoFeedback = v / 100f; gv.invalidate() },
                    RotaryKnobView(this, "TIME", 60f, 600f, engine.echoDelayMs.toFloat(), false, amberColor, { "${it.roundToInt()}ms" }) { v, _ -> engine.echoDelayMs = v.roundToInt(); gv.invalidate() }
                ))
            }
            lower.contains("gate") -> {
                lateinit var gv: View
                gv = makeGraphCard(86) { canvas, w, h ->
                    val pad = dp(12).toFloat(); val gw = w - pad * 2f; val gh = h - pad * 2f
                    val tx = pad + (ch.gateThreshold * 1000f / 50f).coerceIn(0f, 1f) * gw
                    val path = android.graphics.Path()
                    path.moveTo(pad, h - pad); path.lineTo(tx, h - pad); path.lineTo(tx, pad + gh * (1f - (tx - pad) / gw)); path.lineTo(w - pad, pad)
                    canvas.drawPath(path, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        style = android.graphics.Paint.Style.STROKE; strokeWidth = dp(2).toFloat(); color = amberColor
                    })
                }
                body.addView(gv)
                addKnobRow(listOf(
                    RotaryKnobView(this, "THRESHOLD", 0f, 50f, ch.gateThreshold * 1000f, false, amberColor, { "${it.roundToInt()}" }) { v, _ ->
                        ch.gateThreshold = v / 1000f; gv.invalidate()
                    }
                ), 88)
            }
            lower.contains("hpf") || lower.contains("cut") -> {
                lateinit var gv: View
                gv = makeGraphCard(90) { canvas, w, h ->
                    val pad = dp(12).toFloat(); val gw = w - pad * 2f; val gh = h - pad * 2f
                    val cx = pad + ((ch.hpfFreq - 40f) / 140f).coerceIn(0.1f, 0.7f) * gw
                    val path = android.graphics.Path()
                    path.moveTo(pad, h - pad); path.quadTo(cx * 0.85f, h - pad, cx, pad + gh * 0.25f); path.lineTo(w - pad, pad + gh * 0.25f)
                    canvas.drawPath(path, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        style = android.graphics.Paint.Style.STROKE; strokeWidth = dp(2).toFloat(); color = cyanColor
                    })
                }
                body.addView(gv)
                val fRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(4), 0, dp(8)) }
                val fBtns = ArrayList<TextView>()
                listOf(60, 85, 110, 140).forEachIndexed { i, freq ->
                    val btn = makePillBtn("${freq}Hz", ch.hpfFreq.roundToInt() == freq, cyanColor) {
                        ch.hpfFreq = freq.toFloat(); ch.hpfEnabled = true; engine.syncFilters(safeIdx); buildMixerStrips()
                        fBtns.forEachIndexed { bi, b ->
                            val on = listOf(60, 85, 110, 140)[bi] == freq
                            b.background = cardBg(if (on) Color.parseColor("#113148") else slotBg, if (on) cyanColor else borderColor, 8, 1)
                            b.setTextColor(if (on) Color.WHITE else mutedText)
                        }
                        gv.invalidate()
                    }
                    fBtns.add(btn)
                    fRow.addView(btn, LinearLayout.LayoutParams(0, dp(36), 1f).apply { if (i < 3) rightMargin = dp(4) })
                }
                body.addView(fRow)
            }
            lower.contains("de-ess") || lower.contains("deess") -> {
                lateinit var gv: View
                gv = makeGraphCard(86) { canvas, w, h ->
                    val pad = dp(12).toFloat(); val gw = w - pad * 2f; val gh = h - pad * 2f
                    val dip = ch.deEsserAmount.coerceIn(0f, 1f) * gh * 0.58f
                    val baseY = pad + gh * 0.25f
                    val path = android.graphics.Path()
                    path.moveTo(pad, baseY); path.lineTo(pad + gw * 0.55f, baseY)
                    path.quadTo(pad + gw * 0.72f, baseY + dip, pad + gw * 0.88f, baseY)
                    path.lineTo(w - pad, baseY)
                    canvas.drawPath(path, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        style = android.graphics.Paint.Style.STROKE; strokeWidth = dp(2).toFloat(); color = cyanColor
                    })
                }
                body.addView(gv)
                addKnobRow(listOf(
                    RotaryKnobView(this, "SIBILANCE", 0f, 100f, ch.deEsserAmount * 100f, false, cyanColor, { "${it.roundToInt()}%" }) { v, _ ->
                        ch.deEsserAmount = v / 100f; gv.invalidate()
                    }
                ), 88)
            }
            lower.contains("clarity") || lower.contains("air") -> {
                lateinit var gv: View
                gv = makeGraphCard(86) { canvas, w, h ->
                    val pad = dp(12).toFloat(); val gw = w - pad * 2f; val gh = h - pad * 2f
                    val lift = ch.clarityAmount.coerceIn(0f, 1f) * gh * 0.50f
                    val baseY = h - pad - gh * 0.30f
                    val path = android.graphics.Path()
                    path.moveTo(pad, baseY); path.lineTo(pad + gw * 0.48f, baseY)
                    path.quadTo(pad + gw * 0.68f, baseY - lift, w - pad, baseY - lift)
                    canvas.drawPath(path, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        style = android.graphics.Paint.Style.STROKE; strokeWidth = dp(2).toFloat(); color = cyanColor
                    })
                }
                body.addView(gv)
                addKnobRow(listOf(
                    RotaryKnobView(this, "AIR / CLARITY", 0f, 100f, ch.clarityAmount * 100f, false, cyanColor, { "${it.roundToInt()}%" }) { v, _ ->
                        ch.clarityAmount = v / 100f; gv.invalidate()
                    }
                ), 88)
            }
            lower.contains("dyn") -> {
                lateinit var gv: View
                gv = makeGraphCard(88) { canvas, w, h ->
                    val pad = dp(12).toFloat(); val gw = w - pad * 2f; val gh = h - pad * 2f
                    val cx = pad + ((ch.dynEqFreqHz - 120f) / 6380f).coerceIn(0.08f, 0.92f) * gw
                    val dip = (ch.dynEqMaxCutDb / 14f).coerceIn(0f, 1f) * gh * 0.58f
                    val baseY = pad + gh * 0.25f
                    val path = android.graphics.Path()
                    path.moveTo(pad, baseY)
                    path.lineTo((cx - dp(28)).coerceAtLeast(pad), baseY)
                    path.quadTo(cx, baseY + dip, (cx + dp(28)).coerceAtMost(w - pad), baseY)
                    path.lineTo(w - pad, baseY)
                    canvas.drawPath(path, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        style = android.graphics.Paint.Style.STROKE; strokeWidth = dp(2).toFloat(); color = cyanColor
                    })
                }
                body.addView(gv)
                val targets = listOf("MUD" to 280f, "BOX" to 500f, "NASAL" to 1200f, "HARSH" to 3500f, "SIB" to 6200f)
                val targetBtns = ArrayList<TextView>()
                val kFreq = RotaryKnobView(this, "FREQ", 120f, 6500f, ch.dynEqFreqHz, false, cyanColor, { "${it.roundToInt()}Hz" }) { v, _ ->
                    ch.dynEqFreqHz = v; gv.invalidate()
                }
                val presetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(6)) }
                targets.forEachIndexed { idx, (lbl, fHz) ->
                    val btn = makePillBtn(lbl, kotlin.math.abs(ch.dynEqFreqHz - fHz) < 80f, cyanColor) {
                        ch.dynEqFreqHz = fHz; ch.dynEqEnabled = true; kFreq.value = fHz; gv.invalidate()
                        targetBtns.forEachIndexed { i, tb ->
                            val active = kotlin.math.abs(ch.dynEqFreqHz - targets[i].second) < 80f
                            tb.background = cardBg(if (active) Color.parseColor("#113148") else slotBg, if (active) cyanColor else borderColor, 8, 1)
                            tb.setTextColor(if (active) Color.WHITE else mutedText)
                        }
                    }
                    btn.textSize = 9f; targetBtns.add(btn)
                    presetRow.addView(btn, LinearLayout.LayoutParams(0, dp(30), 1f).apply { if (idx < targets.lastIndex) rightMargin = dp(3) })
                }
                body.addView(presetRow)
                addKnobRow(listOf(
                    kFreq,
                    RotaryKnobView(this, "THRESH", -40f, 0f, ch.dynEqThresholdDb, false, cyanColor, { "${it.roundToInt()}dB" }) { v, _ -> ch.dynEqThresholdDb = v },
                    RotaryKnobView(this, "CUT", 1f, 14f, ch.dynEqMaxCutDb, false, cyanColor, { "-${it.roundToInt()}dB" }) { v, _ -> ch.dynEqMaxCutDb = v; gv.invalidate() },
                    RotaryKnobView(this, "Q", 0.7f, 4.0f, ch.dynEqQ, false, cyanColor, { String.format("%.1f", it) }) { v, _ -> ch.dynEqQ = v }
                ), 72)
            }
            lower.contains("chorus") -> {
                lateinit var gv: View
                gv = makeGraphCard(86) { canvas, w, h ->
                    val pad = dp(12).toFloat(); val gw = w - pad * 2f; val gh = h - pad * 2f
                    val amp = (0.15f + engine.chorusDepth * 0.35f) * gh
                    val cyc = (1.5f + engine.chorusRateHz * 0.6f)
                    listOf(indigoColor to 0f, cyanColor to 1.3f).forEach { (col, ph) ->
                        val p = android.graphics.Path()
                        for (i in 0..48) {
                            val t = i.toFloat() / 48f
                            val x = pad + t * gw
                            val y = h * 0.5f + kotlin.math.sin(t * cyc * 6.283f + ph) * amp
                            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                        }
                        canvas.drawPath(p, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            style = android.graphics.Paint.Style.STROKE; strokeWidth = dp(2).toFloat(); color = col
                        })
                    }
                }
                body.addView(gv)
                addKnobRow(listOf(
                    RotaryKnobView(this, "MIX", 0f, 100f, engine.chorusMix * 100f, false, indigoColor, { "${it.roundToInt()}%" }) { v, _ -> engine.chorusMix = v / 100f },
                    RotaryKnobView(this, "RATE", 0.2f, 4.5f, engine.chorusRateHz, false, indigoColor, { String.format("%.1fHz", it) }) { v, _ -> engine.chorusRateHz = v; gv.invalidate() },
                    RotaryKnobView(this, "DEPTH", 5f, 100f, engine.chorusDepth * 100f, false, indigoColor, { "${it.roundToInt()}%" }) { v, _ -> engine.chorusDepth = v / 100f; gv.invalidate() }
                ))
            }
            lower.contains("widen") -> {
                lateinit var gv: View
                gv = makeGraphCard(90) { canvas, w, h ->
                    val cx = w * 0.5f; val cy = h - dp(12).toFloat()
                    val r = (h - dp(24)).toFloat()
                    val halfAng = (15f + (engine.widenerWidth / 1.8f).coerceIn(0f, 1f) * 62f)
                    val rect = android.graphics.RectF(cx - r, cy - r, cx + r, cy + r)
                    canvas.drawArc(rect, 270f - halfAng, halfAng * 2f, true,
                        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.argb(65, Color.red(indigoColor), Color.green(indigoColor), Color.blue(indigoColor))
                        })
                    canvas.drawArc(rect, 270f - halfAng, halfAng * 2f, true,
                        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            style = android.graphics.Paint.Style.STROKE; strokeWidth = dp(2).toFloat(); color = indigoColor
                        })
                }
                body.addView(gv)
                addKnobRow(listOf(
                    RotaryKnobView(this, "WIDTH", 0f, 180f, engine.widenerWidth * 100f, false, indigoColor, { "${it.roundToInt()}%" }) { v, _ ->
                        engine.widenerWidth = v / 100f; gv.invalidate()
                    }
                ), 88)
            }
            lower.contains("harm") -> {
                val detected = engine.harmonyDetectedHz
                val noteHint = if (detected > 70f) {
                    val semiSign = if (engine.harmonyTargetSemi >= 0) "+" else ""
                    "Terdeteksi: ${VocalHarmony.hzToNoteName(detected)} (${detected.roundToInt()} Hz) • Shift $semiSign${engine.harmonyTargetSemi} st"
                } else {
                    "Smart Harmony C++ Stereo • 9 Mode + Auto-Scale Diatonis"
                }
                body.addView(TextView(this).apply {
                    text = noteHint; textSize = 10f; typeface = Typeface.DEFAULT_BOLD; setTextColor(indigoColor)
                    gravity = Gravity.CENTER; background = cardBg(Color.parseColor("#0b0f16"), borderColor, 8, 1)
                    setPadding(dp(8), dp(7), dp(8), dp(7))
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
                })
                addKnobRow(listOf(
                    RotaryKnobView(this, "MIX", 0f, 100f, engine.harmonyMix * 100f, false, indigoColor, { "${it.roundToInt()}%" }) { v, _ -> engine.harmonyMix = v / 100f },
                    RotaryKnobView(this, "TONE", 0f, 100f, engine.harmonyTone * 100f, false, indigoColor, { "${it.roundToInt()}%" }) { v, _ -> engine.harmonyTone = v / 100f },
                    RotaryKnobView(this, "SPREAD", 0f, 100f, engine.harmonySpread * 100f, false, indigoColor, { "${it.roundToInt()}%" }) { v, _ -> engine.harmonySpread = v / 100f },
                    RotaryKnobView(this, "HUMAN", 0f, 100f, engine.harmonyHumanize * 100f, false, indigoColor, { "${it.roundToInt()}%" }) { v, _ -> engine.harmonyHumanize = v / 100f }
                ), 74)

                val modeDescTv = TextView(this).apply {
                    text = VocalHarmony.MODE_DESCRIPTIONS.getOrElse(engine.harmonyMode) { "" }
                    textSize = 9.5f; setTextColor(cyanColor); setPadding(0, dp(2), 0, dp(4))
                }
                body.addView(modeDescTv)
                val modeButtons = mutableListOf<Button>()
                val refreshModeButtons = {
                    modeButtons.forEachIndexed { idx, btn ->
                        val active = (engine.harmonyMode == idx)
                        btn.setTextColor(if (active) Color.parseColor("#0a1724") else textColor)
                        btn.background = cardBg(if (active) indigoColor else slotBg, if (active) indigoColor else borderColor, 6, 1)
                    }
                    modeDescTv.text = VocalHarmony.MODE_DESCRIPTIONS.getOrElse(engine.harmonyMode) { "" }
                }
                VocalHarmony.MODE_LABELS.toList().chunked(5).forEach { chunk ->
                    val mRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(4)) }
                    chunk.forEach { mLbl ->
                        val mIdx = VocalHarmony.MODE_LABELS.indexOf(mLbl)
                        val btn = makePillBtn(mLbl, engine.harmonyMode == mIdx, indigoColor) {
                            engine.harmonyMode = mIdx; refreshModeButtons(); buildFxTab(); buildMixerStrips()
                        }
                        btn.textSize = 9.2f; modeButtons.add(btn)
                        mRow.addView(btn, LinearLayout.LayoutParams(0, dp(31), 1f).apply { rightMargin = dp(3) })
                    }
                    body.addView(mRow)
                }

                body.addView(TextView(this).apply {
                    text = "KUNCI NADA (AUTO-HARMONY)"
                    textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(mutedText)
                    setPadding(0, dp(6), 0, dp(4))
                })
                val keyScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
                val keyRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                val keyButtons = mutableListOf<Button>()
                val refreshKeyButtons = {
                    keyButtons.forEachIndexed { idx, btn ->
                        val active = (engine.harmonyKeyRoot == idx - 1)
                        btn.setTextColor(if (active) Color.parseColor("#0a1724") else textColor)
                        btn.background = cardBg(if (active) emeraldColor else slotBg, if (active) emeraldColor else borderColor, 6, 1)
                    }
                }
                VocalHarmony.KEY_LABELS.forEachIndexed { idx, kLbl ->
                    val btn = makePillBtn(kLbl, engine.harmonyKeyRoot == idx - 1, emeraldColor) {
                        engine.harmonyKeyRoot = idx - 1; refreshKeyButtons(); buildFxTab()
                    }
                    btn.textSize = 9.2f; btn.setPadding(dp(10), dp(4), dp(10), dp(4)); keyButtons.add(btn)
                    keyRow.addView(btn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(29)).apply { rightMargin = dp(4) })
                }
                keyScroll.addView(keyRow); body.addView(keyScroll)

                val scRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(5), 0, 0) }
                val scBtns = mutableListOf<Button>()
                listOf("MAJOR", "MINOR").forEachIndexed { sIdx, sLbl ->
                    val btn = makePillBtn(sLbl, engine.harmonyScaleType == sIdx, cyanColor) {
                        engine.harmonyScaleType = sIdx
                        scBtns.forEachIndexed { i, b ->
                            val a = (engine.harmonyScaleType == i)
                            b.setTextColor(if (a) Color.parseColor("#0a1724") else textColor)
                            b.background = cardBg(if (a) cyanColor else slotBg, if (a) cyanColor else borderColor, 6, 1)
                        }
                        buildFxTab()
                    }
                    btn.textSize = 9.5f; scBtns.add(btn)
                    scRow.addView(btn, LinearLayout.LayoutParams(0, dp(29), 1f).apply { if (sIdx == 0) rightMargin = dp(4) })
                }
                body.addView(scRow)
            }
        }

        root.addView(ScrollView(this).apply { addView(body) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        footer.addView(makePillBtn("GANTI", false, mutedText) {
            dialog.dismiss(); openPluginPicker(safeIdx, slotKey)
        }, LinearLayout.LayoutParams(0, dp(36), 0.9f).apply { rightMargin = dp(6) })

        footerBypassBtn = makePillBtn(if (activeState) "BYPASS" else "ENABLE", false, mutedText) {
            doToggle()
        }
        footer.addView(footerBypassBtn, LinearLayout.LayoutParams(0, dp(36), 1f).apply { rightMargin = dp(6) })

        footer.addView(makePillBtn("DONE", true, pluginAccent) {
            buildMixerStrips(); dialog.dismiss()
        }, LinearLayout.LayoutParams(0, dp(36), 1.25f))
        root.addView(footer)

        syncActiveUi()

        dialog.setOnDismissListener {
            grRunnable?.let { grHandler?.removeCallbacks(it) }
        }
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.92f).toInt(), android.view.WindowManager.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    private fun showExtraPluginDialog(eIdx: Int, pIdx: Int) {
        val ec = extraChannels.getOrNull(eIdx) ?: return
        val (pName, pOn) = ec.plugins[pIdx]
        if (pName.isBlank() || pName.equals("Kosong", ignoreCase = true)) {
            AlertDialog.Builder(this).setTitle("Pilih Plugin • ${ec.name}").setItems(pluginCatalog) { _, c ->
                val chosen = pluginCatalog[c]
                ec.plugins[pIdx] = if (chosen == "Kosong") "" to false else chosen to true
                buildMixerStrips()
            }.setNegativeButton("Batal", null).show()
            return
        }
        val opts = mutableListOf(if (pOn) "Bypass $pName" else "Aktifkan $pName", "Ganti / Hapus Plugin...")
        if (pName.contains("EQ", ignoreCase = true)) opts.add("Buka Visual Pro EQ (7-Band)")
        AlertDialog.Builder(this).setTitle("PLUGIN • $pName")
            .setItems(opts.toTypedArray()) { _, w ->
                when (w) {
                    0 -> { ec.plugins[pIdx] = pName to !pOn; buildMixerStrips() }
                    1 -> {
                        AlertDialog.Builder(this).setTitle("Ganti Plugin").setItems(pluginCatalog) { _, c ->
                            val chosen = pluginCatalog[c]
                            ec.plugins[pIdx] = if (chosen == "Kosong") "" to false else chosen to true
                            buildMixerStrips()
                        }.show()
                    }
                    else -> showVisualEqDialog(0)
                }
            }.setNegativeButton("Tutup", null).show()
    }

    private fun applyMidiAction(key: String, norm: Float) {
        val ch0 = engine.channels[0]
        val ch1 = engine.channels[1]
        val fx = engine.channels[2]
        when (key) {
            "vocal_fader" -> { ch0.gain = norm * 1.8f; refreshAll() }
            "music_fader" -> { ch1.gain = norm * 1.8f; refreshAll() }
            "fx_fader" -> { fx.gain = norm * 1.8f; refreshAll() }
            "master_l" -> { engine.masterGainL = norm * 2.0f; refreshAll() }
            "master_r" -> { engine.masterGainR = norm * 2.0f; refreshAll() }
            "vocal_gain" -> { ch0.inputGainDb = -12f + norm * 48f; refreshAll() }
            "reverb_mix" -> { engine.reverbMix = norm; refreshAll() }
            "delay_mix" -> { engine.echoMix = norm; refreshAll() }
            "harmony_mix" -> { engine.harmonyMix = norm; refreshAll() }
            "mute_vocal" -> { ch0.muted = !ch0.muted; refreshAll() }
            "mute_music" -> { ch1.muted = !ch1.muted; refreshAll() }
            "toggle_reverb" -> { fx.reverbEnabled = !fx.reverbEnabled; refreshAll() }
            "toggle_delay" -> { fx.delayEnabled = !fx.delayEnabled; refreshAll() }
            "toggle_harmony" -> {
                val next = !(ch0.harmonyEnabled && fx.harmonyEnabled)
                ch0.harmonyEnabled = next; fx.harmonyEnabled = next
                if (next) ensureHarmonyAudible()
                refreshAll()
            }
            "pad_1", "pad_2", "pad_3", "pad_4", "pad_5", "pad_6", "pad_7", "pad_8" -> {
                playSfxPad(key.removePrefix("pad_"))
            }
        }
    }

    private fun showMidiLearnDialog() {
        val targets = MidiControllerManager.TARGETS
        val labels = Array(targets.size) { i ->
            val t = targets[i]
            val bind = midiController.getBinding(t.key)?.label() ?: "Belum diatur"
            "${t.label}  —  [$bind]"
        }
        AlertDialog.Builder(this)
            .setTitle("MIDI Learn • Pilih Kontrol")
            .setItems(labels) { _, idx ->
                val target = targets[idx]
                val waitDialog = AlertDialog.Builder(this)
                    .setTitle("Menunggu Sinyal MIDI...")
                    .setMessage("Gerakkan fader, putar knob, atau tekan tombol di M-VAVE SMC-Mixer untuk:\n\n${target.label}")
                    .setNegativeButton("Batal") { _, _ -> midiController.cancelLearn() }
                    .setOnCancelListener { midiController.cancelLearn() }
                    .show()
                midiController.startLearn(target.key) { _, binding ->
                    try { waitDialog.dismiss() } catch (_: Throwable) {}
                    Toast.makeText(this, "Tersimpan: ${target.label} → ${binding.label()}", Toast.LENGTH_SHORT).show()
                    showMidiLearnDialog()
                }
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun fxBusStateRef(): ChannelState = engine.channels[2]

    private fun showGraphicEqDialog(chIdx: Int) {
        val safeIdx = chIdx.coerceIn(0, engine.channels.size - 1)
        val ch = engine.channels[safeIdx]
        val bands = arrayOf("60", "140", "380", "1k", "2.4k", "4.5k", "10k")
        val gains = ch.getEqGains().copyOf()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(6))
        }
        val infoTv = TextView(this).apply {
            text = "7-Band Graphic EQ • ${ch.name} (Real-Time)"
            textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(cyanColor)
            setPadding(0, 0, 0, dp(6))
        }
        root.addView(infoTv)

        val faderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(6))
        }
        val valLabels = ArrayList<TextView>()
        val faderViews = ArrayList<VerticalFaderView>()

        bands.forEachIndexed { idx, freqLbl ->
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            val valTv = TextView(this).apply {
                val g = gains[idx]
                text = if (g > 0.05f) "+${g.roundToInt()}" else "${g.roundToInt()}"
                textSize = 9.5f; typeface = Typeface.MONOSPACE; setTextColor(accentColor)
                gravity = Gravity.CENTER
            }
            valLabels.add(valTv)
            val fader = VerticalFaderView(
                context = this,
                minValue = -15f,
                maxValue = 15f,
                defaultValue = 0f,
                accentColor = cyanColor,
                valueFormatter = { v -> if (v > 0.05f) "+${v.roundToInt()}dB" else "${v.roundToInt()}dB" },
                onValueChanged = { db, _ ->
                    gains[idx] = db
                    valTv.text = if (db > 0.05f) "+${db.roundToInt()}" else "${db.roundToInt()}"
                    ch.setEqArrays(gains, null, null)
                    ch.eqEnabled = true
                    if (safeIdx == 1) applyMusicSystemEq(ch) else engine.syncFilters(safeIdx)
                }
            )
            fader.value = gains[idx]
            faderViews.add(fader)
            val freqTv = TextView(this).apply {
                text = freqLbl
                textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(mutedText)
                gravity = Gravity.CENTER
                setPadding(0, dp(3), 0, 0)
            }
            col.addView(valTv)
            col.addView(fader, LinearLayout.LayoutParams(dp(34), dp(165)))
            col.addView(freqTv)
            faderRow.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        root.addView(faderRow)

        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        val geqPresets = listOf(
            "FLAT" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f),
            "CLEAR" to floatArrayOf(-2f, -1f, -2f, 1f, 3f, 4f, 3f),
            "WARM" to floatArrayOf(2f, 4f, 1f, 0f, 1f, 2f, 1f),
            "BRIGHT" to floatArrayOf(-1f, 0f, -1f, 1f, 3f, 5f, 6f),
            "DANGDUT" to floatArrayOf(2f, 2f, -2f, 2f, 4f, 3f, 2f)
        )
        geqPresets.forEachIndexed { idx, (name, arr) ->
            presetRow.addView(makePillBtn(name, false, emeraldColor) {
                for (i in 0 until 7) {
                    gains[i] = arr[i]
                    faderViews[i].value = arr[i]
                    valLabels[i].text = if (arr[i] > 0.05f) "+${arr[i].roundToInt()}" else "${arr[i].roundToInt()}"
                }
                ch.setEqArrays(gains, null, null)
                ch.eqEnabled = true
                if (safeIdx == 1) applyMusicSystemEq(ch) else engine.syncFilters(safeIdx)
            }, LinearLayout.LayoutParams(0, dp(30), 1f).apply { if (idx < geqPresets.lastIndex) rightMargin = dp(3) })
        }
        root.addView(presetRow)

        val gDlg = android.app.Dialog(this)
        gDlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        gDlg.setCanceledOnTouchOutside(true)
        val gShell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 16, 1)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val gHdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(8))
        }
        gHdr.addView(TextView(this).apply {
            text = "GRAPHIC EQ • ${ch.name}"
            textSize = 13.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(cyanColor)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        gHdr.addView(TextView(this).apply {
            text = "×"; textSize = 18f; typeface = Typeface.DEFAULT_BOLD; setTextColor(mutedText)
            setPadding(dp(8), 0, dp(4), 0); setOnClickListener { refreshAll(); gDlg.dismiss() }
        })
        gShell.addView(gHdr)
        gShell.addView(root)
        val gFoot = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
        gFoot.addView(makePillBtn("RESET 0 dB", false, mutedText) {
            ch.setEqArrays(FloatArray(7) { 0f }, null, null)
            if (safeIdx == 1) applyMusicSystemEq(ch) else engine.syncFilters(safeIdx)
            refreshAll(); gDlg.dismiss()
        }, LinearLayout.LayoutParams(0, dp(34), 1f).apply { rightMargin = dp(5) })
        gFoot.addView(makePillBtn("PRO EQ", false, indigoColor) {
            gDlg.dismiss(); showVisualEqDialog(safeIdx)
        }, LinearLayout.LayoutParams(0, dp(34), 0.95f).apply { rightMargin = dp(5) })
        gFoot.addView(makePillBtn("DONE", true, cyanColor) {
            refreshAll(); gDlg.dismiss()
        }, LinearLayout.LayoutParams(0, dp(34), 1.1f))
        gShell.addView(gFoot)
        gDlg.setContentView(gShell)
        gDlg.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.94f).toInt(), android.view.WindowManager.LayoutParams.WRAP_CONTENT)
        }
        gDlg.show()
    }

    private fun showVisualEqDialog(chIdx: Int, slotKey: String = "0_eq", currentName: String = "Pro EQ 7-Band") {
        val safeIdx = chIdx.coerceIn(0, engine.channels.size - 1)
        val ch = engine.channels[safeIdx]
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(6))
        }

        // Per-band Q factor editor bar (updates when user selects a node 1..7)
        var selectedBand = 2 // default L-MID (most common vocal tweak)
        val qLabelTv = TextView(this).apply {
            text = "Band 3 (L-MID) • Q = ${String.format("%.2f", ch.getEqQs()[selectedBand])}"
            textSize = 10.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(cyanColor)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val qSeek = SeekBar(this).apply {
            max = 460 // 0.40 .. 5.00
            progress = ((ch.getEqQs()[selectedBand] - 0.40f) * 100f).roundToInt().coerceIn(0, 460)
        }

        val eqView = ParametricEqView(
            this,
            hpfEnabled = ch.hpfEnabled,
            hpfFreq = ch.hpfFreq,
            subFreq = ch.eqSubFreq,
            subDb = ch.eqSubDb,
            lowFreq = ch.eqLowFreq,
            lowDb = ch.eqLowDb,
            lowMidFreq = ch.eqLowMidFreq,
            lowMidDb = ch.eqLowMidDb,
            midFreq = ch.eqMidFreq,
            midDb = ch.eqMidDb,
            upperMidFreq = ch.eqUpperMidFreq,
            upperMidDb = ch.eqUpperMidDb,
            presFreq = ch.eqPresFreq,
            presDb = ch.eqPresenceDb,
            highFreq = ch.eqHighFreq,
            highDb = ch.eqHighDb,
            qs = ch.getEqQs(),
            onBandSelected = { idx, _, _, q ->
                selectedBand = idx
                val maxQ = if (idx == 0 || idx == 6) 1.8f else 5.0f
                qSeek.max = ((maxQ - 0.40f) * 100f).roundToInt()
                qSeek.progress = ((q - 0.40f) * 100f).roundToInt().coerceIn(0, qSeek.max)
                qLabelTv.text = "Band ${idx + 1} (${when (idx) { 0 -> "SUB"; 1 -> "LOW"; 2 -> "L-MID"; 3 -> "MID"; 4 -> "U-MID"; 5 -> "PRES"; else -> "AIR" }}) • Q = ${String.format("%.2f", q)}"
            }
        ) { gains, freqs ->
            ch.setEqArrays(gains, freqs, null)
            ch.eqEnabled = true
            if (safeIdx == 1) applyMusicSystemEq(ch) else engine.syncFilters(safeIdx)
        }
        qSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (!fromUser) return
                val qVal = 0.40f + p / 100f
                val arr = ch.getEqQs()
                arr[selectedBand] = qVal
                ch.setEqArrays(ch.getEqGains(), null, arr)
                eqView.setBandQ(selectedBand, qVal)
                qLabelTv.text = "Band ${selectedBand + 1} (${eqView.getBandName(selectedBand)}) • Q = ${String.format("%.2f", qVal)}"
                ch.eqEnabled = true
                if (safeIdx == 1) applyMusicSystemEq(ch) else engine.syncFilters(safeIdx)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })

        container.addView(eqView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(220)))

        val qBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(6), dp(2), dp(2))
        }
        qBar.addView(qLabelTv)
        qBar.addView(qSeek, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.1f))
        container.addView(qBar)

        val presetDescTv = TextView(this).apply {
            text = if (safeIdx == 1) "Pilih dari 20 preset EQ Musik atau 16 preset EQ Vokal:" else "Pilih dari 16 preset EQ Vokal atau 20 preset EQ Musik:"
            textSize = 9.5f; setTextColor(mutedText); setPadding(dp(2), dp(4), dp(2), dp(4))
        }
        container.addView(presetDescTv)

        // Category tabs: VOKAL (16) / MUSIK (20)
        var showMusicCat = (safeIdx == 1)
        val catRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(2), 0, dp(4)) }
        val gridWrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val tabVocalBtn = makePillBtn("EQ VOKAL (${EqPresetCatalog.vocalPresets.size})", !showMusicCat, cyanColor) {}
        val tabMusicBtn = makePillBtn("EQ MUSIK (${EqPresetCatalog.musicPresets.size})", showMusicCat, emeraldColor) {}

        var rebuildPresetGrid: () -> Unit = {}
        val applyEqDef = { p: EqPresetDef ->
            ch.setEqArrays(p.gains, p.freqs, p.qs)
            ch.eqEnabled = (p.id != "FLAT")
            if (showMusicCat) {
                activeMusicEq = p.id
            } else {
                activeVocalEq = p.id
            }
            if (safeIdx == 0) {
                if (p.hpfEnabled) { ch.hpfEnabled = true; ch.hpfFreq = p.hpfFreq }
                engine.syncFilters(0)
            } else {
                activeMusicEq = p.id
                ch.musicVocalCut = p.vocalCut
                ch.musicBassPunch = p.bassPunch
                ch.musicStereoWidth = p.stereoWidth
                applyMusicSystemEq(ch)
                buildMusicEqRow()
            }
            eqView.setParams(ch.hpfEnabled, ch.hpfFreq, p.gains, p.freqs, p.qs)
            val curQ = ch.getEqQs()[selectedBand]
            qLabelTv.text = "Band ${selectedBand + 1} (${eqView.getBandName(selectedBand)}) • Q = ${String.format("%.2f", curQ)}"
            presetDescTv.text = "${p.label}: ${p.desc}"
            rebuildPresetGrid()
        }

        rebuildPresetGrid = {
            tabVocalBtn.setTextColor(if (!showMusicCat) Color.parseColor("#0a1724") else textColor)
            tabVocalBtn.background = cardBg(if (!showMusicCat) cyanColor else slotBg, if (!showMusicCat) cyanColor else borderColor, 6, 1)
            tabMusicBtn.setTextColor(if (showMusicCat) Color.parseColor("#0a1724") else textColor)
            tabMusicBtn.background = cardBg(if (showMusicCat) emeraldColor else slotBg, if (showMusicCat) emeraldColor else borderColor, 6, 1)

            gridWrap.removeAllViews()
            val list = if (showMusicCat) EqPresetCatalog.musicPresets else EqPresetCatalog.vocalPresets
            list.chunked(4).forEach { rowItems ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(3)) }
                rowItems.forEachIndexed { cIdx, p ->
                    val isActive = if (showMusicCat) activeMusicEq.equals(p.id, ignoreCase = true) else activeVocalEq.equals(p.id, ignoreCase = true)
                    val b = makePillBtn(p.label, isActive, p.accentColor) { applyEqDef(p) }
                    b.textSize = 8.2f
                    b.setPadding(dp(2), dp(3), dp(2), dp(3))
                    row.addView(b, LinearLayout.LayoutParams(0, dp(29), 1f).apply {
                        if (cIdx < 3) rightMargin = dp(3)
                    })
                }
                // Pad empty slots so columns align cleanly
                for (pad in rowItems.size until 4) {
                    row.addView(View(this), LinearLayout.LayoutParams(0, dp(29), 1f))
                }
                gridWrap.addView(row)
            }
        }
        tabVocalBtn.setOnClickListener { showMusicCat = false; rebuildPresetGrid() }
        tabMusicBtn.setOnClickListener { showMusicCat = true; rebuildPresetGrid() }
        catRow.addView(tabVocalBtn, LinearLayout.LayoutParams(0, dp(30), 1f).apply { rightMargin = dp(4) })
        catRow.addView(tabMusicBtn, LinearLayout.LayoutParams(0, dp(30), 1f))
        container.addView(catRow)
        container.addView(gridWrap)
        rebuildPresetGrid()

        // Extra channel-specific controls
        if (safeIdx == 0) {
            container.addView(TextView(this).apply {
                text = "LOW CUT / HPF (Potong Rumble Mic)"
                textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(mutedText)
                setPadding(dp(2), dp(6), 0, dp(3))
            })
            val hpfRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val hpfBtns = mutableListOf<Button>()
            val freqs = listOf(0, 60, 85, 110, 140)
            val refreshHpf = {
                hpfBtns.forEachIndexed { i, b ->
                    val f = freqs[i]
                    val on = if (f == 0) !ch.hpfEnabled else (ch.hpfEnabled && ch.hpfFreq.roundToInt() == f)
                    b.setTextColor(if (on) Color.parseColor("#0a1724") else textColor)
                    b.background = cardBg(if (on) accentColor else slotBg, if (on) accentColor else borderColor, 6, 1)
                }
            }
            freqs.forEach { f ->
                val lbl = if (f == 0) "OFF" else "${f}Hz"
                val b = makePillBtn(lbl, false, accentColor) {
                    if (f == 0) ch.hpfEnabled = false else { ch.hpfEnabled = true; ch.hpfFreq = f.toFloat() }
                    engine.syncFilters(0)
                    eqView.setParams(ch.hpfEnabled, ch.hpfFreq, ch.getEqGains(), ch.getEqFreqs(), ch.getEqQs())
                    refreshHpf()
                }
                b.textSize = 9f
                hpfBtns.add(b)
                hpfRow.addView(b, LinearLayout.LayoutParams(0, dp(29), 1f).apply { rightMargin = dp(3) })
            }
            refreshHpf()
            container.addView(hpfRow)
        } else if (safeIdx == 1) {
            fun addMusicExtra(lbl: String, maxV: Int, curV: Int, fmt: (Int) -> String, onCh: (Int) -> Unit) {
                val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(2), dp(6), dp(2), dp(1)) }
                top.addView(TextView(this).apply {
                    text = lbl; textSize = 10f; typeface = Typeface.DEFAULT_BOLD; setTextColor(textColor)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                val vTv = TextView(this).apply { text = fmt(curV); textSize = 10f; typeface = Typeface.MONOSPACE; setTextColor(emeraldColor) }
                top.addView(vTv); container.addView(top)
                container.addView(SeekBar(this).apply {
                    max = maxV; progress = curV.coerceIn(0, maxV)
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { vTv.text = fmt(p); onCh(p) }
                        override fun onStartTrackingTouch(s: SeekBar?) {}
                        override fun onStopTrackingTouch(s: SeekBar?) {}
                    })
                })
            }
            addMusicExtra("Sub-Bass Punch (72 Hz)", 100, (ch.musicBassPunch * 100f).roundToInt(), { "$it%" }) { ch.musicBassPunch = it / 100f }
            addMusicExtra("Stereo Width", 180, (ch.musicStereoWidth * 100f).roundToInt(), { "$it%" }) { ch.musicStereoWidth = it / 100f }
        }

        val dlg = android.app.Dialog(this)
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dlg.setCanceledOnTouchOutside(true)
        val eqShell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 16, 1)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val eqHdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(6))
        }
        eqHdr.addView(TextView(this).apply {
            text = "PRO EQ 7-BAND • ${ch.name}"
            textSize = 13.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(textColor)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        lateinit var eqFootBypass: TextView
        val eqPill = TextView(this).apply {
            textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setPadding(dp(12), dp(5), dp(12), dp(5))
        }
        fun syncEqPill() {
            eqPill.text = if (ch.eqEnabled) "ON" else "BYPASS"
            eqPill.setTextColor(if (ch.eqEnabled) Color.parseColor("#08131d") else mutedText)
            eqPill.background = cardBg(if (ch.eqEnabled) cyanColor else slotBg, if (ch.eqEnabled) cyanColor else borderColor, 14, 1)
            eqFootBypass.text = if (ch.eqEnabled) "BYPASS" else "ENABLE"
            eqFootBypass.setTextColor(if (ch.eqEnabled) mutedText else emeraldColor)
            eqFootBypass.background = cardBg(slotBg, if (ch.eqEnabled) borderColor else emeraldColor, 9, 1)
        }
        val toggleEq: () -> Unit = {
            ch.eqEnabled = !ch.eqEnabled
            if (safeIdx == 1) applyMusicSystemEq(ch) else engine.syncFilters(safeIdx)
            syncEqPill(); buildMixerStrips()
        }
        eqPill.setOnClickListener { toggleEq() }
        eqHdr.addView(eqPill, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(26)).apply { rightMargin = dp(8) })
        eqHdr.addView(TextView(this).apply {
            text = "×"; textSize = 18f; typeface = Typeface.DEFAULT_BOLD; setTextColor(mutedText)
            setPadding(dp(8), 0, dp(4), 0); setOnClickListener { buildMixerStrips(); dlg.dismiss() }
        })
        eqShell.addView(eqHdr)
        eqShell.addView(ScrollView(this).apply { addView(container) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val eqFoot = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        eqFoot.addView(makePillBtn("GANTI", false, mutedText) {
            dlg.dismiss(); openPluginPicker(safeIdx, slotKey)
        }, LinearLayout.LayoutParams(0, dp(34), 0.9f).apply { rightMargin = dp(5) })
        eqFootBypass = makePillBtn(if (ch.eqEnabled) "BYPASS" else "ENABLE", false, mutedText) { toggleEq() }
        eqFoot.addView(eqFootBypass, LinearLayout.LayoutParams(0, dp(34), 1f).apply { rightMargin = dp(5) })
        eqFoot.addView(makePillBtn("DONE", true, cyanColor) {
            buildMixerStrips(); dlg.dismiss()
        }, LinearLayout.LayoutParams(0, dp(34), 1.2f))
        eqShell.addView(eqFoot)
        syncEqPill()
        dlg.setContentView(eqShell)
        dlg.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.95f).toInt(), android.view.WindowManager.LayoutParams.WRAP_CONTENT)
        }
        val rtaRun = object : Runnable {
            override fun run() {
                if (!dlg.isShowing) return
                eqView.setRtaLevels(engine.rtaLevels)
                uiHandler.postDelayed(this, 60L)
            }
        }
        dlg.setOnDismissListener { uiHandler.removeCallbacks(rtaRun) }
        dlg.show()
        uiHandler.post(rtaRun)
    }

    private fun showStudioListDialog(title: String, accent: Int, labels: List<String>, onSelect: (Int) -> Unit) {
        val d = android.app.Dialog(this)
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        d.setCanceledOnTouchOutside(true)
        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 16, 1)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val hdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(8))
        }
        hdr.addView(TextView(this).apply {
            text = title.uppercase()
            textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(accent)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        hdr.addView(TextView(this).apply {
            text = "×"; textSize = 18f; typeface = Typeface.DEFAULT_BOLD; setTextColor(mutedText)
            setPadding(dp(8), 0, dp(4), 0); setOnClickListener { d.dismiss() }
        })
        shell.addView(hdr)
        val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.forEachIndexed { idx, lbl ->
            listCol.addView(TextView(this).apply {
                text = lbl; textSize = 12f; typeface = Typeface.DEFAULT_BOLD; setTextColor(textColor)
                background = cardBg(slotBg, borderColor, 9, 1)
                setPadding(dp(12), dp(11), dp(12), dp(11))
                setOnClickListener { d.dismiss(); onSelect(idx) }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                if (idx < labels.lastIndex) bottomMargin = dp(5)
            })
        }
        shell.addView(ScrollView(this).apply { addView(listCol) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        shell.addView(makePillBtn("TUTUP", false, mutedText) { d.dismiss() },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34)).apply { topMargin = dp(8) })
        d.setContentView(shell)
        d.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.90f).toInt(), android.view.WindowManager.LayoutParams.WRAP_CONTENT)
        }
        d.show()
    }

    private fun showSendTargetPicker(key: String) {
        val labels = arrayOf("REV — Reverb", "DLY — Delay / Echo", "HRM — Harmony", "MON — Monitor / Aux", "OFF — Nonaktif")
        val codes = arrayOf("REV", "DLY", "HRM", "MON", "OFF")
        showStudioListDialog("Tujuan FX / Send", indigoColor, labels.toList()) { which ->
            sendTargets[key] = codes[which]
            buildMixerStrips()
        }
    }

    private fun showAddChannelDialog() {
        val opts = arrayOf("+ Channel Mic / Vocal Baru", "+ Channel FX Bus Baru")
        AlertDialog.Builder(this)
            .setTitle("ADD CHANNEL")
            .setItems(opts) { _, which ->
                if (which == 0) {
                    val num = extraChannels.count { !it.isFx } + 2
                    extraChannels.add(ExtraChannel(name = "VOCAL $num", isFx = false))
                } else {
                    val num = extraChannels.count { it.isFx } + 2
                    extraChannels.add(ExtraChannel(
                        name = "FX BUS $num", isFx = true,
                        plugins = mutableListOf("Reverb" to true, "Delay/Echo" to true, "Harmony" to false)
                    ))
                }
                buildMixerStrips()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun formatOutputTypeTag(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB"
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "HEADSET"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET -> "BT"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "SPEAKER"
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL, AudioDeviceInfo.TYPE_AUX_LINE -> "LINE"
        else -> "OUT"
    }

    private fun showOutputSourcePicker() {
        val outputs = try { engine.getAvailableOutputDevices() } catch (_: Throwable) { emptyList() }
        val labels = mutableListOf("AUTO — Default Sistem (Ikuti OS)")
        val devices = mutableListOf<AudioDeviceInfo?>(null)
        outputs.forEach { d ->
            val tag = formatOutputTypeTag(d.type)
            val name = d.productName?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: "Audio Output"
            labels.add("$tag • $name")
            devices.add(d)
        }
        showStudioListDialog("Output MAIN L / R", amberColor, labels) { which ->
            val chosen = devices[which]
            engine.applyPreferredOutputDevice(chosen)
            if (chosen == null) {
                masterOutputLabel = "STEREO BUS"
                masterOutputSub = "MAIN L / MAIN R"
            } else {
                val tag = formatOutputTypeTag(chosen.type)
                val rawName = chosen.productName?.toString()?.trim().orEmpty()
                val shortName = if (rawName.length > 9) rawName.take(9).trim().uppercase() else rawName.uppercase()
                masterOutputLabel = if (shortName.isNotEmpty()) "$tag • $shortName" else "$tag OUT"
                masterOutputSub = if (tag == "USB") "USB OUTPUT" else "$tag OUTPUT"
            }
            refreshDeviceSummary()
            buildMixerStrips()
        }
    }

    private fun showInputSourcePicker(chIdx: Int) {
        val inputs = try { engine.getAvailableInputDevices() } catch (_: Throwable) { emptyList() }
        if (chIdx == 0) {
            val labels = mutableListOf("AUTO — Default Sistem (Ikuti OS)")
            val devices = mutableListOf<AudioDeviceInfo?>(null)
            inputs.forEach { d ->
                val tag = formatInputTypeTag(d.type)
                val name = d.productName?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: "Audio Input"
                labels.add("$tag • $name")
                devices.add(d)
            }
            showStudioListDialog("Input VOCAL (CH 1)", cyanColor, labels) { which ->
                val chosen = devices[which]
                engine.applyPreferredInputDevice(chosen)
                if (chosen == null) {
                    vocalInputLabel = "INSERT"
                    vocalInputSub = "MIC / USB IN"
                } else {
                    val tag = formatInputTypeTag(chosen.type)
                    val rawName = chosen.productName?.toString()?.trim().orEmpty()
                    val shortName = if (rawName.length > 9) rawName.take(9).trim().uppercase() else rawName.uppercase()
                    vocalInputLabel = if (shortName.isNotEmpty()) "$tag • $shortName" else "$tag IN"
                    vocalInputSub = if (tag == "USB") "USB INTERFACE" else "$tag INPUT"
                }
                refreshDeviceSummary()
                buildMixerStrips()
            }
        } else {
            val options = mutableListOf(
                Triple("YOUTUBE • Stereo Embed", "INSERT", "YOUTUBE L/R"),
                Triple("MP3 / WAV Lokal", "MP3 / WAV", "LOCAL FILE"),
                Triple("AUX / 3.5mm Stereo", "AUX • LINE", "3.5MM STEREO"),
                Triple("Bluetooth Audio (A2DP)", "BT • A2DP", "BLUETOOTH L/R")
            )
            inputs.filter {
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
                    it.type == AudioDeviceInfo.TYPE_LINE_DIGITAL
            }.forEach { d ->
                val tag = formatInputTypeTag(d.type)
                val name = d.productName?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: "USB Interface"
                val shortName = if (name.length > 8) name.take(8).trim().uppercase() else name.uppercase()
                options.add(Triple("$tag • $name", "$tag • $shortName", "USB STEREO IN"))
            }
            showStudioListDialog("Input MUSIC ST (CH 2)", emeraldColor, options.map { it.first }) { which ->
                val sel = options[which]
                musicInputLabel = sel.second
                musicInputSub = sel.third
                buildMixerStrips()
                if (which == 0) {
                    switchTab(2)
                }
            }
        }
    }

    private fun buildMixerStrips() {
        mixerContainer.removeAllViews()
        channelMeters.clear()
        faderViews.clear()

        val isLandNow = isLandscape()
        val parentV = mixerContainer.parent as? View
        val measuredInnerW = if (parentV != null && parentV.width > 0) {
            parentV.width - parentV.paddingLeft - parentV.paddingRight
        } else {
            resources.displayMetrics.widthPixels - dp(4)
        }
        val addStripW = dp(if (isLandNow) 44 else 54)
        val stripGap = dp(if (isLandNow) 4 else 8)
        val extraCount = extraChannels.size
        val numGaps = 3 + extraCount + 1 // 3 core + extras + addStrip before master
        val availW = (measuredInnerW - stripGap * numGaps - addStripW).coerceAtLeast(dp(600))
        val chStripW = if (isLandNow) (availW * (0.74f / (3 + extraCount))).toInt() else dp(122)
        val mstStripW = if (isLandNow) (availW - chStripW * (3 + extraCount)).coerceAtLeast(dp(160)) else dp(146)
        val sharedFaderH = dp(if (isLandNow) 168 else 248)
        val sharedMeterH = dp(if (isLandNow) 158 else 238)

        for (idx in engine.channels.indices) {
            val ch = engine.channels[idx]
            val accent = when (idx) {
                0 -> accentColor
                1 -> emeraldColor
                else -> indigoColor
            }
            val npColor = when (idx) {
                0 -> npVocal
                1 -> npMusic
                else -> npFx
            }
            val subLabel = when (idx) {
                0 -> vocalInputSub
                1 -> musicInputSub
                else -> "FX VOL BUS"
            }

            val strip = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = cardBg(if (selectedChannel == idx) stripSelectedColor else stripColor, if (selectedChannel == idx) accent else borderColor, 10, 1)
            }

            // 1. INPUT / GAIN / PAN-BAL
            val s1 = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(5), dp(5), dp(5), dp(5))
            }
            s1.addView(makeSecTag(if (idx == 2) "FX BUS" else "INPUT"))
            s1.addView(TextView(this).apply {
                text = when (idx) {
                    0 -> "$vocalInputLabel ▾"
                    1 -> "$musicInputLabel ▾"
                    else -> "REV/DLY/HRM"
                }
                textSize = 8.2f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(cyanColor)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                background = cardBg(slotBg, if (idx <= 1) Color.parseColor("#355573") else borderColor, 5, 1)
                setPadding(dp(4), dp(4), dp(4), dp(4))
                if (idx == 0 || idx == 1) {
                    setOnClickListener { showInputSourcePicker(idx) }
                }
            })
            val kRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, dp(3), 0, 0)
            }
            val gainMax = if (idx == 0) 36f else 24f
            val gainK = RotaryKnobView(this, "GAIN", -12f, gainMax, ch.inputGainDb.coerceIn(-12f, gainMax), true, amberColor, { v ->
                val r = v.roundToInt(); if (r > 0) "+$r" else "$r"
            }) { v, _ -> ch.inputGainDb = v }
            val panK = RotaryKnobView(this, if (idx == 1) "BAL" else "PAN", -100f, 100f, ch.pan * 100f, true, accent, { v ->
                val r = v.roundToInt(); when { r == 0 -> "C"; r < 0 -> "L${-r}"; else -> "R$r" }
            }) { v, _ -> ch.pan = v / 100f }
            kRow.addView(gainK, LinearLayout.LayoutParams(dp(44), dp(44)))
            kRow.addView(panK, LinearLayout.LayoutParams(dp(44), dp(44)))
            s1.addView(kRow)
            strip.addView(s1)

            // 2. INSERTS (Click to bypass!)
            val s2 = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(5), dp(3), dp(5), dp(4))
            }
            s2.addView(makeSecTag("INSERTS"))
            val slotColorFor = { name: String ->
                val l = name.lowercase()
                when {
                    l.contains("eq") -> cyanColor
                    l.contains("ping") -> Color.parseColor("#f472b6")
                    l.contains("chorus") -> Color.parseColor("#2dd4bf")
                    l.contains("widen") -> Color.parseColor("#38bdf8")
                    l.contains("delay") || l.contains("echo") -> amberColor
                    l.contains("reverb") -> emeraldColor
                    l.contains("clarity") || l.contains("air") -> Color.parseColor("#a78bfa")
                    l.contains("comp") -> amberColor
                    l.contains("gate") -> emeraldColor
                    l.contains("hpf") || l.contains("cut") -> accentColor
                    l.contains("de-ess") -> cyanColor
                    l.contains("harm") -> indigoColor
                    else -> mutedText
                }
            }
            val addSlot = { slotKey: String ->
                val rawName = customPluginNames[slotKey] ?: ""
                val isEmpty = rawName.isBlank() || rawName.equals("Kosong", ignoreCase = true)
                val shownLbl = if (isEmpty) "+ EMPTY" else rawName
                val on = if (isEmpty) false else isSlotPluginEnabled(ch, rawName)
                val col = if (isEmpty) mutedText else slotColorFor(rawName)
                s2.addView(makeSlotBtn(shownLbl, on, col) {
                    if (isEmpty) {
                        openPluginPicker(idx, slotKey)
                    } else {
                        showPluginSlotDialog(idx, slotKey, rawName, on) {
                            setSlotPluginState(ch, rawName, !isSlotPluginEnabled(ch, rawName))
                        }
                    }
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(20)).apply { bottomMargin = dp(1) })
            }
            when (idx) {
                0 -> {
                    (1..6).forEach { addSlot("0_s$it") }
                }
                1 -> {
                    // Clean MUSIC ST inserts: AUTO EQ card + live mini REAL RTA spectrum & CUE button
                    val autoEqCard = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        background = cardBg(Color.parseColor("#11241f"), emeraldColor, 6, 1)
                        setPadding(dp(6), dp(6), dp(6), dp(6))
                        setOnClickListener { showVisualEqDialog(1, "1_eq", "Pro EQ 7-Band") }
                    }
                    autoEqCard.addView(TextView(this).apply {
                        text = "AUTO EQ • MEDIA"
                        textSize = 7.4f; typeface = Typeface.DEFAULT_BOLD; setTextColor(emeraldColor); maxLines = 1
                    })
                    autoEqCard.addView(TextView(this).apply {
                        text = "7-Band Parametric"
                        textSize = 6.6f; setTextColor(mutedText); maxLines = 1
                    })
                    s2.addView(autoEqCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)).apply { bottomMargin = dp(4) })

                    val rtaMiniCard = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        background = cardBg(Color.parseColor("#101a24"), borderColor, 6, 1)
                        setPadding(dp(6), dp(5), dp(6), dp(5))
                    }
                    val rtaHdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                    rtaHdr.addView(TextView(this).apply {
                        text = if (playbackRta.isRunning) "REAL RTA ●" else "REAL RTA"
                        textSize = 7.2f; typeface = Typeface.DEFAULT_BOLD
                        setTextColor(if (playbackRta.isRunning) emeraldColor else mutedText)
                        setOnClickListener { toggleRealRtaCapture() }
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    rtaHdr.addView(TextView(this).apply {
                        text = if (autoCueEnabled) "CUE ●" else "CUE"
                        textSize = 6.8f; typeface = Typeface.DEFAULT_BOLD
                        setTextColor(if (autoCueEnabled) emeraldColor else cyanColor)
                        background = cardBg(if (autoCueEnabled) Color.parseColor("#18322b") else slotBg, if (autoCueEnabled) emeraldColor else borderColor, 5, 1)
                        setPadding(dp(4), dp(1), dp(4), dp(1))
                        setOnClickListener { showAutoCueDialog() }
                    })
                    rtaMiniCard.addView(rtaHdr)

                    val miniBarsRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.BOTTOM
                        setPadding(0, dp(4), 0, 0)
                    }
                    mixerRtaBarsRef.clear()
                    val barColors = intArrayOf(cyanColor, cyanColor, emeraldColor, emeraldColor, Color.parseColor("#86efac"), amberColor, indigoColor)
                    for (b in 0..6) {
                        val bar = View(this).apply {
                            background = cardBg(barColors[b], Color.TRANSPARENT, 2, 0)
                        }
                        mixerRtaBarsRef.add(bar)
                        miniBarsRow.addView(bar, LinearLayout.LayoutParams(0, dp(6), 1f).apply {
                            if (b < 6) rightMargin = dp(2)
                        })
                    }
                    rtaMiniCard.addView(miniBarsRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)))
                    s2.addView(rtaMiniCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(79)))
                }
                else -> {
                    (1..6).forEach { addSlot("2_s$it") }
                }
            }
            strip.addView(s2)

            // 2b. Compact Vocal Strip Equalizer (LOW / MID / AIR) + shortcut to 7-Band Pro EQ
            if (idx == 0) {
                val eqStrip = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(5), dp(3), dp(5), dp(4))
                    background = cardBg(Color.parseColor("#0f1a26"), borderColor, 6, 1)
                }
                val eqHdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                eqHdr.addView(TextView(this).apply {
                    text = "VOCAL EQ"
                    textSize = 7.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(cyanColor)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                eqHdr.addView(TextView(this).apply {
                    text = "PRO EQ ▾"
                    textSize = 7f; typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (ch.eqEnabled) Color.WHITE else mutedText)
                    setPadding(dp(4), dp(1), dp(4), dp(1))
                    background = cardBg(if (ch.eqEnabled) Color.parseColor("#164e63") else slotBg, cyanColor, 4, 1)
                    setOnClickListener { showVisualEqDialog(0, "0_eq", "Pro EQ 7-Band") }
                })
                eqStrip.addView(eqHdr)
                val eqKnobs = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(3), 0, 0)
                }
                val fmtEq = { v: Float -> val r = v.roundToInt(); if (r > 0) "+$r" else "$r" }
                eqKnobs.addView(RotaryKnobView(this, "LOW", -12f, 12f, ch.eqLowDb, true, Color.parseColor("#38bdf8"), fmtEq) { v, _ ->
                    ch.eqLowDb = v; ch.eqEnabled = true; engine.syncFilters(0)
                }, LinearLayout.LayoutParams(0, dp(40), 1f))
                eqKnobs.addView(RotaryKnobView(this, "MID", -12f, 12f, ch.eqMidDb, true, emeraldColor, fmtEq) { v, _ ->
                    ch.eqMidDb = v; ch.eqEnabled = true; engine.syncFilters(0)
                }, LinearLayout.LayoutParams(0, dp(40), 1f))
                eqKnobs.addView(RotaryKnobView(this, "AIR", -12f, 12f, ch.eqHighDb, true, Color.parseColor("#a78bfa"), fmtEq) { v, _ ->
                    ch.eqHighDb = v; ch.eqEnabled = true; engine.syncFilters(0)
                }, LinearLayout.LayoutParams(0, dp(40), 1f))
                eqStrip.addView(eqKnobs)
                strip.addView(eqStrip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(5), dp(1), dp(5), dp(3))
                })
            } else if (idx == 1) {
                val mEqStrip = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(5), dp(3), dp(5), dp(4))
                    background = cardBg(Color.parseColor("#0f1c19"), borderColor, 6, 1)
                }
                val mEqHdr2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                mEqHdr2.addView(TextView(this).apply {
                    text = "MUSIC EQ"
                    textSize = 7.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(emeraldColor)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                mEqStrip.addView(mEqHdr2)
                val mEqKnobs = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(3), 0, 0)
                }
                val fmtEqM = { v: Float -> val r = v.roundToInt(); if (r > 0) "+$r" else "$r" }
                mEqKnobs.addView(RotaryKnobView(this, "LOW", -12f, 12f, ch.eqLowDb, true, cyanColor, fmtEqM) { v, _ ->
                    ch.eqLowDb = v; ch.eqEnabled = true; applyMusicSystemEq(ch); buildMusicEqRow()
                }, LinearLayout.LayoutParams(0, dp(40), 1f))
                mEqKnobs.addView(RotaryKnobView(this, "MID", -12f, 12f, ch.eqMidDb, true, emeraldColor, fmtEqM) { v, _ ->
                    ch.eqMidDb = v; ch.eqEnabled = true; applyMusicSystemEq(ch); buildMusicEqRow()
                }, LinearLayout.LayoutParams(0, dp(40), 1f))
                mEqKnobs.addView(RotaryKnobView(this, "HIGH", -12f, 12f, ch.eqHighDb, true, amberColor, fmtEqM) { v, _ ->
                    ch.eqHighDb = v; ch.eqEnabled = true; applyMusicSystemEq(ch); buildMusicEqRow()
                }, LinearLayout.LayoutParams(0, dp(40), 1f))
                mEqStrip.addView(mEqKnobs)
                strip.addView(mEqStrip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(dp(5), dp(1), dp(5), dp(3))
                })
            }

            // 3. SENDS horizontal compact bars
            val s3 = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(5), dp(2), dp(5), dp(4))
            }
            s3.addView(makeSecTag(when (idx) { 2 -> "FX RETURN"; 1 -> "AUTO CONTROL"; else -> "BUS SENDS" }))
            if (idx == 2) {
                s3.addView(makeSendBar(sendTargets["2_0"] ?: "REV", (ch.reverbSend * 100).roundToInt(), { showSendTargetPicker("2_0") }) { ch.reverbSend = it / 100f }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(31)).apply { bottomMargin = dp(4) })
                s3.addView(makeSendBar(sendTargets["2_1"] ?: "DLY", (ch.echoSend * 100).roundToInt(), { showSendTargetPicker("2_1") }) { ch.echoSend = it / 100f }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(31)).apply { bottomMargin = dp(4) })
                s3.addView(makeSendBar(sendTargets["2_2"] ?: "HRM", (ch.harmonySend * 100).roundToInt(), { showSendTargetPicker("2_2") }) { ch.harmonySend = it / 100f }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(31)))
            } else if (idx == 1) {
                val duckPill = TextView(this).apply {
                    text = if (engine.autoDuckEnabled) "AUTO-DUCK • -${engine.autoDuckDepthDb.toInt()}dB" else "AUTO-DUCK • OFF"
                    textSize = 7.4f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                    setTextColor(if (engine.autoDuckEnabled) emeraldColor else mutedText)
                    background = cardBg(if (engine.autoDuckEnabled) Color.parseColor("#112822") else slotBg, if (engine.autoDuckEnabled) emeraldColor else borderColor, 5, 1)
                    setOnClickListener {
                        when {
                            !engine.autoDuckEnabled -> { engine.autoDuckEnabled = true; engine.autoDuckDepthDb = 3f }
                            engine.autoDuckDepthDb < 5f -> engine.autoDuckDepthDb = 6f
                            engine.autoDuckDepthDb < 8f -> engine.autoDuckDepthDb = 9f
                            else -> engine.autoDuckEnabled = false
                        }
                        saveMixerState(false); buildMixerStrips()
                    }
                }
                val afxPill = TextView(this).apply {
                    text = if (autoFxEnabled) "AUTO-FX • ON" else "AUTO-FX • OFF"
                    textSize = 7.4f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                    setTextColor(if (autoFxEnabled) emeraldColor else mutedText)
                    background = cardBg(if (autoFxEnabled) Color.parseColor("#112822") else slotBg, if (autoFxEnabled) emeraldColor else borderColor, 5, 1)
                    setOnClickListener { toggleAutoFx(); buildMixerStrips() }
                }
                s3.addView(duckPill, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(19)).apply { bottomMargin = dp(2) })
                s3.addView(afxPill, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(19)))
            } else {
                s3.addView(makeSendBar(sendTargets["${idx}_0"] ?: "AUX1", (ch.aux1Send * 100).roundToInt(), { showSendTargetPicker("${idx}_0") }) { ch.aux1Send = it / 100f }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(19)).apply { bottomMargin = dp(2) })
                s3.addView(makeSendBar(sendTargets["${idx}_1"] ?: "AUX2", (ch.aux2FxSend * 100).roundToInt(), { showSendTargetPicker("${idx}_1") }) { ch.aux2FxSend = it / 100f }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(19)))
            }
            strip.addView(s3)

            // Spacer pushes fader, OLED meter, M/S, and nameplate flush & PIXEL-ALIGNED across all strips
            strip.addView(View(this), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

            // 4. FADER + VERTICAL OLED METER (shared exact height across VOCAL / MUSIC ST / FX SEND)
            val fz = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(if (isLandNow) 4 else 6), dp(6), dp(if (isLandNow) 4 else 6))
            }
            val fader = VerticalFaderView(this, 0f, 160f, ch.gain * 100f, accent, { v -> formatDb(v / 100f) }) { v, _ ->
                ch.gain = v / 100f
                if (idx == 1) pushYoutubeVolume(engine.getEffectiveYoutubeVolumePercent())
            }
            val meter = VerticalMeterView(this)
            channelMeters.add(meter)
            fader.isLocked = faderLocked
            fader.onLockedTap = { notifyFaderLocked() }
            faderViews.add(fader)
            fz.addView(fader, LinearLayout.LayoutParams(dp(if (isLandNow) 48 else 52), sharedFaderH))
            fz.addView(meter, LinearLayout.LayoutParams(dp(12), sharedMeterH).apply { leftMargin = dp(6) })
            strip.addView(fz)

            // 5. MUTE / SOLO
            val ms = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(6), 0, dp(6), dp(6))
            }
            val mBtn = Button(this).apply {
                text = "M"; textSize = 10f; typeface = Typeface.DEFAULT_BOLD
                includeFontPadding = false; minHeight = 0; minimumHeight = 0; setPadding(0, 0, 0, 0)
                setTextColor(if (ch.muted) Color.WHITE else mutedText)
                background = cardBg(if (ch.muted) redColor else Color.parseColor("#273748"), if (ch.muted) redColor else borderColor, 5, 1)
                setOnClickListener { ch.muted = !ch.muted; buildMixerStrips(); pushYoutubeVolume(engine.getEffectiveYoutubeVolumePercent()) }
            }
            val sBtn = Button(this).apply {
                text = "S"; textSize = 10f; typeface = Typeface.DEFAULT_BOLD
                includeFontPadding = false; minHeight = 0; minimumHeight = 0; setPadding(0, 0, 0, 0)
                setTextColor(if (ch.solo) Color.WHITE else mutedText)
                background = cardBg(if (ch.solo) blueColor else Color.parseColor("#273748"), if (ch.solo) blueColor else borderColor, 5, 1)
                setOnClickListener { ch.solo = !ch.solo; buildMixerStrips(); pushYoutubeVolume(engine.getEffectiveYoutubeVolumePercent()) }
            }
            ms.addView(mBtn, LinearLayout.LayoutParams(0, dp(30), 1f).apply { rightMargin = dp(4) })
            ms.addView(sBtn, LinearLayout.LayoutParams(0, dp(30), 1f))
            strip.addView(ms)

            // 6. BOTTOM COLOR NAMEPLATE
            val np = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = cardBg(npColor, npColor, 8, 0)
                setPadding(dp(4), dp(8), dp(4), dp(8))
                setOnClickListener { selectedChannel = idx; buildMixerStrips() }
            }
            np.addView(TextView(this).apply {
                text = ch.name; textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            })
            np.addView(TextView(this).apply {
                text = subLabel; textSize = 7.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.parseColor("#e0f2fe")); gravity = Gravity.CENTER
            })
            strip.addView(np)

            mixerContainer.addView(strip, LinearLayout.LayoutParams(chStripW, LinearLayout.LayoutParams.MATCH_PARENT).apply { rightMargin = stripGap })
        }

        // Render user-added custom MIC / FX channels
        extraChannels.forEachIndexed { eIdx, ec ->
            val accent = if (ec.isFx) indigoColor else accentColor
            val npColor = if (ec.isFx) npFx else npVocal
            val estrip = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = cardBg(stripColor, borderColor, 10, 1)
            }
            val es1 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(5), dp(5), dp(5), dp(5)) }
            es1.addView(makeSecTag(if (ec.isFx) "FX BUS" else "INPUT"))
            es1.addView(TextView(this).apply {
                text = if (ec.isFx) "FX RETURN" else "${ec.inputLabel} ▾"
                textSize = 8.2f; typeface = Typeface.DEFAULT_BOLD; setTextColor(cyanColor); gravity = Gravity.CENTER
                background = cardBg(slotBg, borderColor, 5, 1); setPadding(dp(4), dp(4), dp(4), dp(4))
                if (!ec.isFx) setOnClickListener {
                    val inputs = try { engine.getAvailableInputDevices() } catch (_: Throwable) { emptyList() }
                    val labels = mutableListOf("INSERT (Auto)")
                    inputs.forEach { d ->
                        val t = formatInputTypeTag(d.type)
                        val n = d.productName?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: "Audio Input"
                        labels.add("$t • $n")
                    }
                    AlertDialog.Builder(this@MainActivity).setTitle("Input ${ec.name}")
                        .setItems(labels.toTypedArray()) { _, w ->
                            ec.inputLabel = if (w == 0) "INSERT" else labels[w].take(12).uppercase()
                            buildMixerStrips()
                        }.setNegativeButton("Tutup", null).show()
                }
            })
            val ekRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(3), 0, 0) }
            ekRow.addView(RotaryKnobView(this, "GAIN", -12f, 36f, ec.inputGainDb, true, amberColor, { v -> val r = v.roundToInt(); if (r > 0) "+$r" else "$r" }) { v, _ -> ec.inputGainDb = v }, LinearLayout.LayoutParams(dp(52), dp(52)))
            ekRow.addView(RotaryKnobView(this, "PAN", -100f, 100f, ec.pan * 100f, true, accent, { v -> val r = v.roundToInt(); when { r == 0 -> "C"; r < 0 -> "L${-r}"; else -> "R$r" } }) { v, _ -> ec.pan = v / 100f }, LinearLayout.LayoutParams(dp(52), dp(52)))
            es1.addView(ekRow)
            estrip.addView(es1)

            val es2 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(5), dp(3), dp(5), dp(4)) }
            es2.addView(makeSecTag("INSERTS"))
            ec.plugins.forEachIndexed { pIdx, (pName, pOn) ->
                val isEmpty = pName.isBlank() || pName.equals("Kosong", ignoreCase = true)
                es2.addView(makeSlotBtn(if (isEmpty) "+ EMPTY" else pName, if (isEmpty) false else pOn, if (isEmpty) mutedText else accent) {
                    showExtraPluginDialog(eIdx, pIdx)
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(24)).apply { bottomMargin = dp(2) })
            }
            estrip.addView(es2)

            val es3 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(5), dp(2), dp(5), dp(4)) }
            es3.addView(makeSecTag("SENDS"))
            es3.addView(makeSendBar(ec.send1Target, ec.send1Val, {
                val opts = arrayOf("REV", "DLY", "HRM", "MON", "OFF")
                AlertDialog.Builder(this@MainActivity).setTitle("Target Send 1").setItems(opts) { _, w -> ec.send1Target = opts[w]; buildMixerStrips() }.show()
            }) { ec.send1Val = it }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(19)).apply { bottomMargin = dp(1) })
            es3.addView(makeSendBar(ec.send2Target, ec.send2Val, {
                val opts = arrayOf("REV", "DLY", "HRM", "MON", "OFF")
                AlertDialog.Builder(this@MainActivity).setTitle("Target Send 2").setItems(opts) { _, w -> ec.send2Target = opts[w]; buildMixerStrips() }.show()
            }) { ec.send2Val = it }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(19)))
            estrip.addView(es3)

            estrip.addView(View(this), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

            val efz = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(dp(6), dp(4), dp(6), dp(4)) }
            efz.addView(VerticalFaderView(this, 0f, 160f, ec.gain * 100f, accent, { v -> formatDb(v / 100f) }) { v, _ -> ec.gain = v / 100f }, LinearLayout.LayoutParams(dp(54), dp(176)))
            val emeter = VerticalMeterView(this); efz.addView(emeter, LinearLayout.LayoutParams(dp(12), dp(164)).apply { leftMargin = dp(6) })
            estrip.addView(efz)

            val ems = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(6), 0, dp(6), dp(6)) }
            ems.addView(Button(this).apply {
                text = "M"; textSize = 10f; typeface = Typeface.DEFAULT_BOLD; includeFontPadding = false; minHeight = 0; minimumHeight = 0; setPadding(0, 0, 0, 0)
                setTextColor(if (ec.muted) Color.WHITE else mutedText)
                background = cardBg(if (ec.muted) redColor else Color.parseColor("#273748"), if (ec.muted) redColor else borderColor, 5, 1)
                setOnClickListener { ec.muted = !ec.muted; buildMixerStrips() }
            }, LinearLayout.LayoutParams(0, dp(30), 1f).apply { rightMargin = dp(4) })
            ems.addView(Button(this).apply {
                text = "S"; textSize = 10f; typeface = Typeface.DEFAULT_BOLD; includeFontPadding = false; minHeight = 0; minimumHeight = 0; setPadding(0, 0, 0, 0)
                setTextColor(if (ec.solo) Color.WHITE else mutedText)
                background = cardBg(if (ec.solo) blueColor else Color.parseColor("#273748"), if (ec.solo) blueColor else borderColor, 5, 1)
                setOnClickListener { ec.solo = !ec.solo; buildMixerStrips() }
            }, LinearLayout.LayoutParams(0, dp(30), 1f))
            estrip.addView(ems)

            val enp = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = cardBg(npColor, npColor, 8, 0); setPadding(dp(4), dp(8), dp(4), dp(8))
                setOnLongClickListener {
                    AlertDialog.Builder(this@MainActivity).setTitle("Hapus ${ec.name}?")
                        .setPositiveButton("Hapus") { _, _ -> extraChannels.removeAt(eIdx); buildMixerStrips() }
                        .setNegativeButton("Batal", null).show()
                    true
                }
            }
            enp.addView(TextView(this).apply { text = ec.name; textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); gravity = Gravity.CENTER })
            enp.addView(TextView(this).apply { text = "HOLD: DEL"; textSize = 6.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.parseColor("#e0f2fe")); gravity = Gravity.CENTER })
            estrip.addView(enp)
            mixerContainer.addView(estrip, LinearLayout.LayoutParams(chStripW, LinearLayout.LayoutParams.MATCH_PARENT).apply { rightMargin = stripGap })
        }

        // Compact ADD CHANNEL strip
        val addStrip = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (isLandNow) (Gravity.TOP or Gravity.CENTER_HORIZONTAL) else Gravity.CENTER
            background = cardBg(Color.parseColor("#162330"), Color.parseColor("#355270"), 10, 1)
            setPadding(dp(4), dp(if (isLandNow) 28 else 12), dp(4), dp(12))
            setOnClickListener { showAddChannelDialog() }
        }
        addStrip.addView(TextView(this).apply { text = "+"; textSize = 26f; typeface = Typeface.DEFAULT_BOLD; setTextColor(cyanColor); gravity = Gravity.CENTER })
        addStrip.addView(TextView(this).apply { text = "ADD\nCHANNEL"; textSize = 8f; typeface = Typeface.DEFAULT_BOLD; setTextColor(mutedText); gravity = Gravity.CENTER })
        mixerContainer.addView(addStrip, LinearLayout.LayoutParams(addStripW, LinearLayout.LayoutParams.MATCH_PARENT).apply { rightMargin = stripGap })

        // ==================== MASTER STRIP (DUAL MAIN L / MAIN R) ====================
        val mst = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(stripColor, npMaster, 10, 1)
        }
        val ms1 = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }
        ms1.addView(makeSecTag("MAIN OUT"))
        ms1.addView(TextView(this).apply {
            text = "$masterOutputLabel ▾"; textSize = 8.2f; typeface = Typeface.DEFAULT_BOLD; setTextColor(amberColor); gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            background = cardBg(slotBg, Color.parseColor("#5c4a26"), 5, 1); setPadding(dp(4), dp(4), dp(4), dp(4))
            setOnClickListener { showOutputSourcePicker() }
        })
        val mkRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) }
        mkRow.addView(RotaryKnobView(this, "REV", 0f, 100f, engine.reverbMix * 100f, false, emeraldColor, { "${it.roundToInt()}%" }) { v, _ -> engine.reverbMix = v / 100f }, LinearLayout.LayoutParams(dp(44), dp(48)))
        mkRow.addView(RotaryKnobView(this, "DLY", 0f, 100f, engine.echoMix * 100f, false, amberColor, { "${it.roundToInt()}%" }) { v, _ -> engine.echoMix = v / 100f }, LinearLayout.LayoutParams(dp(44), dp(48)))
        ms1.addView(mkRow)
        mst.addView(ms1)

        val ms2 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(5), dp(3), dp(5), dp(4)) }
        ms2.addView(makeSecTag("PROTECTION"))
        ms2.addView(makeSlotBtn("Soft Limiter", true, emeraldColor) {}, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(24)).apply { bottomMargin = dp(2) })
        mst.addView(ms2)

        val mfz = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(if (isLandNow) 6 else 10), dp(4), dp(if (isLandNow) 6 else 8))
        }
        val mL = VerticalMeterView(this)
        val mR = VerticalMeterView(this)
        masterMeterL = mL
        masterMeterR = mR
        val fL = VerticalFaderView(this, 0f, 150f, engine.masterGainL * 100f, amberColor, { "L${it.roundToInt()}%" }) { v, _ ->
            engine.masterGainL = v / 100f; pushYoutubeVolume(engine.getEffectiveYoutubeVolumePercent())
        }
        val fR = VerticalFaderView(this, 0f, 150f, engine.masterGainR * 100f, cyanColor, { "R${it.roundToInt()}%" }) { v, _ ->
            engine.masterGainR = v / 100f; pushYoutubeVolume(engine.getEffectiveYoutubeVolumePercent())
        }
        mfz.addView(mL, LinearLayout.LayoutParams(dp(11), LinearLayout.LayoutParams.MATCH_PARENT))
        fL.isLocked = faderLocked; fL.onLockedTap = { notifyFaderLocked() }; faderViews.add(fL)
        fR.isLocked = faderLocked; fR.onLockedTap = { notifyFaderLocked() }; faderViews.add(fR)
        mfz.addView(fL, LinearLayout.LayoutParams(dp(if (isLandNow) 44 else 48), LinearLayout.LayoutParams.MATCH_PARENT).apply { leftMargin = dp(3) })
        mfz.addView(fR, LinearLayout.LayoutParams(dp(if (isLandNow) 44 else 48), LinearLayout.LayoutParams.MATCH_PARENT).apply { rightMargin = dp(3) })
        mfz.addView(mR, LinearLayout.LayoutParams(dp(11), LinearLayout.LayoutParams.MATCH_PARENT))
        mst.addView(mfz, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val mnp = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = cardBg(npMaster, npMaster, 8, 0)
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        mnp.addView(TextView(this).apply { text = "MAIN OUT"; textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); gravity = Gravity.CENTER })
        mnp.addView(TextView(this).apply { text = masterOutputSub; textSize = 7.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.parseColor("#fef3c7")); gravity = Gravity.CENTER })
        mst.addView(mnp)

        mixerContainer.addView(mst, LinearLayout.LayoutParams(mstStripW, LinearLayout.LayoutParams.MATCH_PARENT))
    }

    private fun makeFxToggleTile(
        title: String,
        subtitle: String,
        isOn: Boolean,
        color: Int,
        onToggle: () -> Unit,
        onEdit: () -> Unit
    ): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val fill = if (isOn) Color.parseColor("#18293a") else Color.parseColor("#101822")
            val stroke = if (isOn) color else borderColor
            background = cardBg(fill, stroke, 10, if (isOn) 2 else 1)
            setPadding(dp(11), dp(9), dp(11), dp(9))
            isClickable = true
            isFocusable = true
            setOnClickListener { onToggle() }
            setOnLongClickListener { onEdit(); true }
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(TextView(this).apply {
            text = title
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (isOn) Color.WHITE else mutedText)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        top.addView(TextView(this).apply {
            text = if (isOn) "ON" else "BYPASS"
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (isOn) Color.parseColor("#08121c") else mutedText)
            background = cardBg(if (isOn) color else slotBg, if (isOn) color else borderColor, 6, 1)
            setPadding(dp(7), dp(2), dp(7), dp(2))
        })
        card.addView(top)

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        bottom.addView(TextView(this).apply {
            text = subtitle
            textSize = 9.5f
            typeface = Typeface.MONOSPACE
            setTextColor(if (isOn) color else Color.parseColor("#5c738a"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        bottom.addView(TextView(this).apply {
            text = "ATUR"
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (isOn) textColor else mutedText)
            background = cardBg(slotBg, if (isOn) color else borderColor, 5, 1)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setOnClickListener { onEdit() }
        })
        card.addView(bottom)
        return card
    }

    private fun addFxTilePair(parent: LinearLayout, left: View, right: View?) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(7))
        }
        row.addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            rightMargin = dp(6)
        })
        if (right != null) {
            row.addView(right, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        } else {
            row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        }
        parent.addView(row)
    }

    private fun initSfxPool() {
        // No-op: MediaPlayer loads res/raw/pad_1..pad_8 directly with full clip length (no 1MB SoundPool cutoff)
    }

    private fun sfxResForKey(key: String): Int? = when (key) {
        "1" -> R.raw.pad_1
        "2" -> R.raw.pad_2
        "3" -> R.raw.pad_3
        "4" -> R.raw.pad_4
        "5" -> R.raw.pad_5
        "6" -> R.raw.pad_6
        "7" -> R.raw.pad_7
        "8" -> R.raw.pad_8
        else -> null
    }

    private fun playSfxPad(key: String) {
        val resId = sfxResForKey(key) ?: return
        val v = sfxVolume.coerceIn(0f, 1f)
        try {
            val mp = MediaPlayer.create(this, resId) ?: return
            mp.setVolume(v, v)
            activeSfxPlayers.add(mp)
            mp.setOnCompletionListener { player ->
                activeSfxPlayers.remove(player)
                try { player.release() } catch (_: Throwable) {}
            }
            mp.setOnErrorListener { player, _, _ ->
                activeSfxPlayers.remove(player)
                try { player.release() } catch (_: Throwable) {}
                true
            }
            mp.start()
        } catch (_: Throwable) {}
    }

    private fun stopAllSfx() {
        val copy = activeSfxPlayers.toList()
        activeSfxPlayers.clear()
        copy.forEach { mp ->
            try {
                if (mp.isPlaying) mp.stop()
                mp.release()
            } catch (_: Throwable) {}
        }
    }

    private fun applyKeepScreenOn() {
        try {
            if (keepScreenOnEnabled) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } catch (_: Throwable) {}
    }

    private fun refreshAll() {
        buildFxTab()
        buildMixerStrips()
    }

    private fun buildFxTab() {
        initSfxPool()
        val ch0 = engine.channels[0]
        val fx = engine.channels[2]

        // Card 1: FX & HARMONY — only wet effects + harmony (EQ stays in MIXER tab)
        vocalFxGrid.removeAllViews()
        val vHrm = makeFxToggleTile(
            "HARMONY", "${VocalHarmony.MODE_LABELS.getOrNull(engine.harmonyMode) ?: "+3rd"} • ${(engine.harmonyMix * 100).roundToInt()}%", ch0.harmonyEnabled && fx.harmonyEnabled, indigoColor,
            onToggle = {
                val next = !(ch0.harmonyEnabled && fx.harmonyEnabled)
                ch0.harmonyEnabled = next
                fx.harmonyEnabled = next
                if (next) ensureHarmonyAudible()
                refreshAll()
            },
            onEdit = { showPluginSlotDialog(0, "0_s7", "Harmony", ch0.harmonyEnabled) {
                val next = !ch0.harmonyEnabled
                ch0.harmonyEnabled = next; fx.harmonyEnabled = next
                if (next) ensureHarmonyAudible()
                refreshAll()
            } }
        )
        val fRev = makeFxToggleTile(
            "REVERB", "${VocalReverb.MODE_SHORT.getOrElse(engine.reverbMode) { "ROOM" }} • ${(engine.reverbMix * 100).roundToInt()}%", fx.reverbEnabled, emeraldColor,
            onToggle = { fx.reverbEnabled = !fx.reverbEnabled; refreshAll() },
            onEdit = { showPluginSlotDialog(2, "2_s1", "Reverb", fx.reverbEnabled) { fx.reverbEnabled = !fx.reverbEnabled; refreshAll() } }
        )
        addFxTilePair(vocalFxGrid, vHrm, fRev)

        val fDly = makeFxToggleTile(
            "DELAY / ECHO", "${engine.echoDelayMs} ms • ${(engine.echoMix * 100).roundToInt()}%", fx.delayEnabled, amberColor,
            onToggle = { fx.delayEnabled = !fx.delayEnabled; refreshAll() },
            onEdit = { showPluginSlotDialog(2, "2_s2", "Delay/Echo", fx.delayEnabled) { fx.delayEnabled = !fx.delayEnabled; refreshAll() } }
        )
        val ppColor = Color.parseColor("#f472b6")
        val fPp = makeFxToggleTile(
            "PING PONG", "${engine.pingPongDelayMs} ms • ${(engine.pingPongMix * 100).roundToInt()}%", fx.pingPongEnabled || ch0.pingPongEnabled, ppColor,
            onToggle = {
                val next = !(fx.pingPongEnabled || ch0.pingPongEnabled)
                fx.pingPongEnabled = next
                ch0.pingPongEnabled = next
                refreshAll()
            },
            onEdit = { showPluginSlotDialog(2, "2_s3", "Ping Pong Delay", fx.pingPongEnabled) { fx.pingPongEnabled = !fx.pingPongEnabled; ch0.pingPongEnabled = fx.pingPongEnabled; refreshAll() } }
        )
        addFxTilePair(vocalFxGrid, fDly, fPp)

        val chColor = Color.parseColor("#2dd4bf")
        val wdColor = Color.parseColor("#38bdf8")
        val fCh = makeFxToggleTile(
            "CHORUS", "${String.format("%.1f", engine.chorusRateHz)} Hz • ${(engine.chorusMix * 100).roundToInt()}%", fx.chorusEnabled || ch0.chorusEnabled, chColor,
            onToggle = {
                val next = !(fx.chorusEnabled || ch0.chorusEnabled)
                fx.chorusEnabled = next
                ch0.chorusEnabled = next
                refreshAll()
            },
            onEdit = { showPluginSlotDialog(2, "2_s4", "Chorus", fx.chorusEnabled) { fx.chorusEnabled = !fx.chorusEnabled; ch0.chorusEnabled = fx.chorusEnabled; refreshAll() } }
        )
        val fWd = makeFxToggleTile(
            "STEREO WIDENER", "WIDTH ${(engine.widenerWidth * 100).roundToInt()}%", fx.widenerEnabled || ch0.widenerEnabled, wdColor,
            onToggle = {
                val next = !(fx.widenerEnabled || ch0.widenerEnabled)
                fx.widenerEnabled = next
                ch0.widenerEnabled = next
                refreshAll()
            },
            onEdit = { showPluginSlotDialog(2, "2_s5", "Stereo Widener", fx.widenerEnabled) { fx.widenerEnabled = !fx.widenerEnabled; ch0.widenerEnabled = fx.widenerEnabled; refreshAll() } }
        )
        addFxTilePair(vocalFxGrid, fCh, fWd)

        // Harmony Mode selector (2 clean rows for all 9 modes) + Auto-Harmony Key/Scale bar
        hrmModeRow.removeAllViews()
        hrmModeRow.orientation = LinearLayout.VERTICAL
        VocalHarmony.MODE_LABELS.toList().chunked(5).forEachIndexed { rIdx, chunk ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                if (rIdx > 0) setPadding(0, dp(4), 0, 0)
            }
            chunk.forEachIndexed { cIdx, label ->
                val idx = VocalHarmony.MODE_LABELS.indexOf(label)
                val on = engine.harmonyMode == idx
                val btn = makePillBtn(label, on, indigoColor) {
                    engine.harmonyMode = idx
                    buildFxTab()
                }
                btn.textSize = 9.5f
                row.addView(btn, LinearLayout.LayoutParams(0, dp(33), 1f).apply {
                    if (cIdx < chunk.lastIndex) rightMargin = dp(4)
                })
            }
            hrmModeRow.addView(row)
        }
        val hrmSubBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        val keyLbl = if (engine.harmonyKeyRoot < 0) "KEY: OFF" else "KEY: ${VocalHarmony.KEY_LABELS[engine.harmonyKeyRoot + 1]} ${VocalHarmony.SCALE_LABELS[engine.harmonyScaleType]}"
        hrmSubBar.addView(makePillBtn(keyLbl, engine.harmonyKeyRoot >= 0, emeraldColor) {
            val next = engine.harmonyKeyRoot + 1
            engine.harmonyKeyRoot = if (next > 11) -1 else next
            buildFxTab()
        }, LinearLayout.LayoutParams(0, dp(30), 1f).apply { rightMargin = dp(4) })
        hrmSubBar.addView(makePillBtn(if (engine.harmonyScaleType == 0) "MAJOR" else "MINOR", engine.harmonyKeyRoot >= 0, cyanColor) {
            engine.harmonyScaleType = if (engine.harmonyScaleType == 0) 1 else 0
            buildFxTab()
        }, LinearLayout.LayoutParams(0, dp(30), 0.8f).apply { rightMargin = dp(4) })
        hrmSubBar.addView(makePillBtn("ATUR ▾", false, indigoColor) {
            showPluginSlotDialog(0, "0_s7", "Harmony", ch0.harmonyEnabled) {
                val next = !ch0.harmonyEnabled
                ch0.harmonyEnabled = next; fx.harmonyEnabled = next
                if (next) ensureHarmonyAudible()
                refreshAll()
            }
        }, LinearLayout.LayoutParams(0, dp(30), 0.85f))
        hrmModeRow.addView(hrmSubBar)

        // Compact full-width TAP BPM bar
        tapBarSlot.removeAllViews()
        val tapBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg(Color.parseColor("#182534"), amberColor, 9, 1)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val now = System.currentTimeMillis()
                val delta = now - lastTapMs
                lastTapMs = now
                if (delta in 180L..1200L) {
                    val ms = delta.coerceIn(60L, 900L).toInt()
                    val bpm = (60000f / delta).roundToInt()
                    engine.echoDelayMs = ms.coerceIn(60, 600)
                    engine.pingPongDelayMs = ms
                    tapBpmText = "TAP $bpm BPM"
                    buildFxTab()
                }
            }
        }
        tapBar.addView(TextView(this).apply {
            text = tapBpmText
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(amberColor)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        tapBar.addView(TextView(this).apply {
            text = "Ketuk 2× sinkron tempo delay"
            textSize = 9f
            setTextColor(mutedText)
        })
        tapBarSlot.addView(tapBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8)
        })

        // Card 2: SOUND PAD (MPC/MIDI controller style — 4x2 = 8 neon-violet pads PAD1..PAD8)
        sfxPadGrid.removeAllViews()
        val padIdleFill = Color.parseColor("#111520")
        val padIdleStroke = Color.parseColor("#6D4AA8")
        val padHitFill = Color.parseColor("#2E1A4D")
        val padHitStroke = Color.parseColor("#C084FC")
        val padTextCol = Color.parseColor("#E2E8F0")
        val padTagCol = Color.parseColor("#7C6FA6")
        (1..8).toList().chunked(4).forEachIndexed { rowIdx, chunk ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            chunk.forEachIndexed { colIdx, num ->
                val key = num.toString()
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                }
                // Tiny top-left hardware label "PAD1".."PAD8" above each pad
                cell.addView(TextView(this).apply {
                    text = "PAD$num"
                    textSize = 8.5f
                    typeface = Typeface.MONOSPACE
                    setTextColor(mutedText)
                    setPadding(dp(2), 0, 0, dp(2))
                })
                val pad = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = cardBg(padIdleFill, padIdleStroke, 7, 1)
                    setPadding(dp(6), dp(14), dp(6), dp(14))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        background = cardBg(padHitFill, padHitStroke, 7, 2)
                        if (hapticEnabled) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        playSfxPad(key)
                        uiHandler.postDelayed({
                            background = cardBg(padIdleFill, padIdleStroke, 7, 1)
                        }, 240L)
                    }
                }
                pad.addView(TextView(this).apply {
                    text = "SFX $num"
                    textSize = 7.5f
                    typeface = Typeface.MONOSPACE
                    setTextColor(padTagCol)
                    gravity = Gravity.START
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                })
                pad.addView(TextView(this).apply {
                    text = key
                    textSize = 20f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(padTextCol)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(2), 0, dp(2))
                })
                cell.addView(pad, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                row.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (colIdx < 3) rightMargin = dp(7)
                })
            }
            sfxPadGrid.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                if (rowIdx == 0) bottomMargin = dp(9)
            })
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun buildYoutubeTab(): View {
        // Scrollable MEDIA layout: YouTube opens expanded right away; scroll down manually for Parametric EQ & REAL RTA
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(10))
        }
        scroll.addView(col, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 11, 1)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(6)
            }
        }

        val eqCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 10, 1)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(4)
                bottomMargin = dp(8)
            }
        }
        // Subtle scroll hint bar between expanded YouTube and Parametric EQ below
        val eqPeekBar = TextView(this).apply {
            text = "⌄  SCROLL KE BAWAH • PARAMETRIC EQ & REAL RTA  ⌄"
            textSize = 8.8f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(emeraldColor)
            gravity = Gravity.CENTER
            background = cardBg(surfaceColor, borderColor, 8, 1)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            visibility = View.VISIBLE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener {
                scroll.post { scroll.smoothScrollTo(0, eqCard.top) }
            }
        }


        val headerTv = makePanelTitle("MEDIA PLAYER — CH 2 (STEREO)", accentColor)
        card.addView(headerTv)

        val inputRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(6)) }
        ytInput = EditText(this).apply {
            hint = "Paste URL or search backing track..."
            setHintTextColor(mutedText); setTextColor(textColor); textSize = 11.5f; isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            background = cardBg(slotBg, borderColor, 8, 1); setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) }
            setOnEditorActionListener { _, actionId, event ->
                val isSearchOrEnter = actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH ||
                    actionId == android.view.inputmethod.EditorInfo.IME_ACTION_GO ||
                    actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE ||
                    (event != null && event.keyCode == android.view.KeyEvent.KEYCODE_ENTER && event.action == android.view.KeyEvent.ACTION_DOWN)
                if (isSearchOrEnter) {
                    loadYoutubeFromInput()
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                    imm?.hideSoftInputFromWindow(windowToken, 0)
                    clearFocus()
                    true
                } else false
            }
            setOnKeyListener { _, keyCode, event ->
                if (keyCode == android.view.KeyEvent.KEYCODE_ENTER && event.action == android.view.KeyEvent.ACTION_UP) {
                    loadYoutubeFromInput()
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                    imm?.hideSoftInputFromWindow(windowToken, 0)
                    clearFocus()
                    true
                } else false
            }
        }
        inputRow.addView(ytInput)
        inputRow.addView(makePillBtn("LOAD", true) { loadYoutubeFromInput() }, LinearLayout.LayoutParams(dp(60), dp(34)))
        card.addView(inputRow)

        val ctrlRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(6)) }
        ctrlRow.addView(makePillBtn("RELOAD", false) { ytWebView.reload() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(30)).apply { rightMargin = dp(5) })

        val expandBtn = Button(this).apply {
            text = "EQ ▾"
            textSize = 9.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(emeraldColor)
            background = cardBg(slotBg, emeraldColor, 7, 1)
            setPadding(dp(10), dp(2), dp(10), dp(2))
            minHeight = dp(30)
            minimumWidth = 0
            setOnClickListener {
                scroll.post { scroll.smoothScrollTo(0, eqCard.top) }
            }
        }
        ctrlRow.addView(expandBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(30)).apply { rightMargin = dp(5) })

        val cueBtn = Button(this).apply {
            text = if (autoCueEnabled) "CUE ●" else "CUE"
            textSize = 9.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (autoCueEnabled) emeraldColor else accentColor)
            background = cardBg(if (autoCueEnabled) Color.parseColor("#18322b") else slotBg, if (autoCueEnabled) emeraldColor else borderColor, 7, 1)
            setPadding(dp(10), dp(2), dp(10), dp(2))
            minHeight = dp(30)
            minimumWidth = 0
            setOnClickListener { showAutoCueDialog() }
        }
        cueBtnRef = cueBtn
        ctrlRow.addView(cueBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(30)).apply { rightMargin = dp(5) })

        ytVolPill = TextView(this).apply {
            text = "VOL YT: ${engine.getEffectiveYoutubeVolumePercent()}%"
            textSize = 9.5f; typeface = Typeface.MONOSPACE; setTextColor(cyanColor); gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        ctrlRow.addView(ytVolPill)
        card.addView(ctrlRow)

        ytWebView = WebView(this).apply {
            setBackgroundColor(slotBg)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    pushYoutubeVolume(engine.getEffectiveYoutubeVolumePercent())
                    if (activeMusicEq != "FLAT" || engine.channels[1].eqEnabled) applyMusicSystemEq(engine.channels[1])
                }
            }
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN,
                    android.view.MotionEvent.ACTION_MOVE -> v.parent?.requestDisallowInterceptTouchEvent(true)
                    android.view.MotionEvent.ACTION_UP,
                    android.view.MotionEvent.ACTION_CANCEL -> v.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
            loadUrl("https://m.youtube.com/results?search_query=karaoke+minus+one")
        }
        val isLandYt = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val ytExpandedH = dp(if (isLandYt) 300 else 540)
        card.addView(ytWebView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ytExpandedH))
        col.addView(card)

        val mEqHdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        mEqHdr.addView(makePanelTitle("PARAMETRIC EQ • CH 2", emeraldColor).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        mEqHdr.addView(makePillBtn("YT ▴", false, accentColor) {
            scroll.post { scroll.smoothScrollTo(0, 0) }
        }.apply {
            textSize = 8f
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(24)).apply { rightMargin = dp(4) })
        val flatMusicBtn = makePillBtn("FLAT", false, mutedText) {
            val ch1 = engine.channels[1]
            ch1.setEqArrays(floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f), null, null)
            ch1.eqEnabled = false
            activeMusicEq = "FLAT"
            applyMusicSystemEq(ch1)
            buildMusicEqRow()
        }.apply {
            textSize = 8f
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }
        mEqHdr.addView(flatMusicBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(24)).apply { rightMargin = dp(4) })
        mEqHdr.addView(makePillBtn("EXPAND ▾", false, cyanColor) {
            showVisualEqDialog(1, "1_eq", "Pro EQ 7-Band")
        }.apply {
            textSize = 8f
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(24)))
        eqCard.addView(mEqHdr)

        // Direct interactive 7-band parametric EQ (no preset chips)
        val ch1Init = engine.channels[1]
        val embeddedEq = ParametricEqView(
            this,
            hpfEnabled = ch1Init.hpfEnabled,
            hpfFreq = ch1Init.hpfFreq,
            subFreq = ch1Init.eqSubFreq,
            subDb = ch1Init.eqSubDb,
            lowFreq = ch1Init.eqLowFreq,
            lowDb = ch1Init.eqLowDb,
            lowMidFreq = ch1Init.eqLowMidFreq,
            lowMidDb = ch1Init.eqLowMidDb,
            midFreq = ch1Init.eqMidFreq,
            midDb = ch1Init.eqMidDb,
            upperMidFreq = ch1Init.eqUpperMidFreq,
            upperMidDb = ch1Init.eqUpperMidDb,
            presFreq = ch1Init.eqPresFreq,
            presDb = ch1Init.eqPresenceDb,
            highFreq = ch1Init.eqHighFreq,
            highDb = ch1Init.eqHighDb,
            qs = ch1Init.getEqQs()
        ) { gains, freqs ->
            val ch1 = engine.channels[1]
            ch1.setEqArrays(gains, freqs, null)
            ch1.eqEnabled = true
            activeMusicEq = "CUSTOM"
            applyMusicSystemEq(ch1)
        }
        musicEqView = embeddedEq
        val eqHeightDp = if (isLandscape()) 145 else 192
        eqCard.addView(embeddedEq, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(eqHeightDp)).apply {
            topMargin = dp(4)
            bottomMargin = dp(2)
        })
        musicEqRow = LinearLayout(this).apply { visibility = View.GONE }

        val rtaRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(6), dp(2), dp(2))
        }
        val rtaStatus = TextView(this).apply {
            text = if (playbackRta.isRunning) "REAL RTA: AKTIF • FFT 1024-bin Asli (YouTube)" else "REAL RTA: OFF (Ketuk untuk FFT asli YouTube)"
            textSize = 8.5f
            setTextColor(if (playbackRta.isRunning) emeraldColor else mutedText)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        realRtaStatusTv = rtaStatus
        val rtaToggleBtn = makePillBtn(
            if (playbackRta.isRunning) "STOP RTA" else "REAL RTA",
            playbackRta.isRunning,
            if (playbackRta.isRunning) redColor else cyanColor
        ) { toggleRealRtaCapture() }
        rtaToggleBtn.textSize = 8.2f
        realRtaBtn = rtaToggleBtn
        rtaRow.addView(rtaStatus, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        rtaRow.addView(rtaToggleBtn, LinearLayout.LayoutParams(dp(92), dp(27)))
        eqCard.addView(rtaRow)
        col.addView(eqPeekBar)
        col.addView(eqCard)

        // Keep topbar clean when soft keyboard opens while preserving manual scroll below
        var lastKbOpen = false
        col.viewTreeObserver.addOnGlobalLayoutListener {
            if (!col.isShown) return@addOnGlobalLayoutListener
            val rect = android.graphics.Rect()
            col.rootView.getWindowVisibleDisplayFrame(rect)
            val screenH = col.rootView.height
            if (screenH <= 0) return@addOnGlobalLayoutListener
            val kbOpen = (screenH - rect.bottom) > (screenH * 0.16f)
            if (kbOpen != lastKbOpen) {
                lastKbOpen = kbOpen
                eqCard.visibility = View.VISIBLE
                eqPeekBar.visibility = View.VISIBLE
                headerTv.visibility = View.VISIBLE
                inputRow.visibility = View.VISIBLE
            }
        }

        return scroll
    }

    private fun buildMusicEqRow() {
        val ch1 = engine.channels[1]
        musicEqView?.setParams(ch1.hpfEnabled, ch1.hpfFreq, ch1.getEqGains(), ch1.getEqFreqs(), ch1.getEqQs())
    }

    private fun updateFaderLockUi() {
        topFaderLockBtn?.apply {
            text = if (faderLocked) "LOCKED" else "LOCK"
            setTextColor(if (faderLocked) amberColor else mutedText)
            background = cardBg(if (faderLocked) Color.parseColor("#332919") else slotBg, if (faderLocked) amberColor else borderColor, 7, 1)
        }
        btnFaderLockRef?.let { styleSettingToggle(it, "FADER LOCK", faderLocked, amberColor) }
    }

    private fun applyFaderLockState() {
        faderViews.forEach { it.isLocked = faderLocked }
        updateFaderLockUi()
    }

    private fun notifyFaderLocked() {
        val now = System.currentTimeMillis()
        if (now - lastLockToastMs > 1800L) {
            lastLockToastMs = now
            Toast.makeText(this, "Fader terkunci • buka di tab SYSTEM", Toast.LENGTH_SHORT).show()
        }
    }

    private fun buildPresetTab() {
        presetListContainer.removeAllViews()
        val names = presetManager.listAllPresetNames()
        var idx = 0
        while (idx < names.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(5) }
            }
            for (col in 0..1) {
                if (idx < names.size) {
                    val name = names[idx]
                    val b = makePillBtn(name, name == activePresetName, accentColor) {
                        if (presetManager.applyPreset(name, engine)) {
                            activePresetName = name
                            buildMixerStrips()
                            buildFxTab()
                            buildPresetTab()
                            Toast.makeText(this, "Preset \"$name\" aktif", Toast.LENGTH_SHORT).show()
                        }
                    }.apply {
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        includeFontPadding = false
                        minWidth = 0
                        setPadding(dp(8), dp(2), dp(8), dp(2))
                        setAutoSizeTextTypeUniformWithConfiguration(7, 10, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                    }
                    row.addView(b, LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                        if (col == 0) rightMargin = dp(5)
                    })
                    idx++
                } else {
                    row.addView(View(this), LinearLayout.LayoutParams(0, dp(36), 1f))
                }
            }
            presetListContainer.addView(row)
        }
    }

    private fun extractYoutubeVideoId(input: String): String? {
        val clean = input.trim()
        if (Regex("^[a-zA-Z0-9_-]{11}$").matches(clean)) return clean
        val patterns = listOf(
            Regex("(?:v=|/)([a-zA-Z0-9_-]{11})(?:[?&/#]|$)"),
            Regex("youtu\\.be/([a-zA-Z0-9_-]{11})")
        )
        for (p in patterns) {
            p.find(clean)?.let { return it.groupValues[1] }
        }
        return null
    }

    private fun loadYoutubeFromInput() {
        val raw = ytInput.text.toString().trim()
        if (raw.isEmpty()) return
        val id = extractYoutubeVideoId(raw)
        if (id != null) {
            ytIframeLoaded = true
            val vol = engine.getEffectiveYoutubeVolumePercent()
            val html = """
                <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
                <style>html,body{margin:0;padding:0;background:#16212c;height:100%;overflow:hidden;}#player{width:100%;height:100%;border:0;}</style>
                </head><body><div id="player"></div>
                <script src="https://www.youtube.com/iframe_api"></script>
                <script>
                  var player;
                  function onYouTubeIframeAPIReady() {
                    player = new YT.Player('player', {
                      videoId: '$id',
                      playerVars: { autoplay: 1, playsinline: 1, rel: 0, modestbranding: 1 },
                      events: { onReady: function(e){ e.target.setVolume($vol); } }
                    });
                  }
                  window.setGladmixVolume = function(v) {
                    if (player && player.setVolume) {
                      if (v <= 0) player.mute(); else { player.unMute(); player.setVolume(v); }
                    }
                  };
                </script></body></html>
            """.trimIndent()
            ytWebView.loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "utf-8", null)
        } else {
            ytIframeLoaded = false
            ytWebView.loadUrl("https://m.youtube.com/results?search_query=${URLEncoder.encode(raw, "UTF-8")}")
        }
    }

    private fun pushYoutubeVolume(percent: Int) {
        lastSentYtVolume = percent
        ytVolPill.text = "VOL YT: $percent%"
        if (ytIframeLoaded) {
            ytWebView.evaluateJavascript("if(window.setGladmixVolume){window.setGladmixVolume($percent);}", null)
        } else {
            val f = (percent / 100f).coerceIn(0f, 1f)
            ytWebView.evaluateJavascript("document.querySelectorAll('video,audio').forEach(function(m){m.volume=$f;m.muted=${percent <= 0};});", null)
        }
    }

    private fun createBrandWordmark(sizeSp: Float, spacingEm: Float, textGravity: Int): TextView =
        TextView(this).apply {
            text = "GLADMIX"
            textSize = sizeSp
            typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
            letterSpacing = spacingEm
            gravity = textGravity
            includeFontPadding = false
            maxLines = 1
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextColor(Color.parseColor("#d8effe"))
            setShadowLayer(8f, 0f, 1.5f, Color.argb(145, 87, 179, 230))
            post {
                val h = height.toFloat().coerceAtLeast(1f)
                paint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        Color.parseColor("#f7fcff"),
                        Color.parseColor("#c8e6fb"),
                        Color.parseColor("#59aee6")
                    ),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
                invalidate()
            }
        }

    private fun buildSplashOverlay(): FrameLayout = FrameLayout(this).apply {
        setBackgroundColor(Color.parseColor("#0c1420"))
        isClickable = true
        isFocusable = true
        setOnClickListener { hideSplash() }

        val centerCol = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        splashEmblem = ImageView(this@MainActivity).apply {
            setImageResource(R.drawable.splash_emblem)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        centerCol.addView(splashEmblem, LinearLayout.LayoutParams(dp(168), dp(168)).apply { bottomMargin = dp(18) })

        splashWordmark = TextView(this@MainActivity).apply {
            text = "GLADMIX"
            textSize = 33f
            typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
            letterSpacing = 0.26f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(Color.parseColor("#38bdf8"))
            setShadowLayer(14f, 0f, 0f, Color.argb(175, 0, 229, 255))
        }
        centerCol.addView(splashWordmark)

        centerCol.addView(TextView(this@MainActivity).apply {
            text = "MIX YOUR VOICE - MIX YOUR LIVE"
            textSize = 9.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = 0.22f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(Color.parseColor("#94d8f8"))
            setPadding(dp(8), dp(6), dp(8), 0)
        })

        val scanTrack = View(this@MainActivity).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.TRANSPARENT, Color.parseColor("#2563eb"), Color.parseColor("#22f3ff"), Color.parseColor("#2563eb"), Color.TRANSPARENT)
            )
            layoutParams = LinearLayout.LayoutParams(dp(186), dp(2)).apply {
                topMargin = dp(10)
                bottomMargin = dp(12)
            }
        }
        centerCol.addView(scanTrack)

        splashLoadingText = TextView(this@MainActivity).apply {
            text = "LOADING ENGINE..."
            textSize = 10f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.24f
            setTextColor(Color.parseColor("#7dd3fc"))
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(8), dp(16))
        }
        centerCol.addView(splashLoadingText)

        centerCol.addView(ProgressBar(this@MainActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            layoutParams = LinearLayout.LayoutParams(dp(190), dp(4)).apply { bottomMargin = dp(14) }
        })

        centerCol.addView(TextView(this@MainActivity).apply {
            text = "Ketuk layar untuk langsung masuk"
            textSize = 10.5f
            setTextColor(mutedText)
            gravity = Gravity.CENTER
        })

        addView(centerCol, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
            Gravity.CENTER
        ))

        // Bottom-right corner credit: BY GLADYS
        addView(TextView(this@MainActivity).apply {
            text = "BY GLADYS"
            textSize = 10.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.22f
            setTextColor(Color.parseColor("#8ab8d9"))
            setShadowLayer(6f, 0f, 0f, Color.argb(120, 0, 229, 255))
        }, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.END
        ).apply {
            rightMargin = dp(20)
            bottomMargin = dp(22)
        })
    }

    private fun startSplashWordmarkShimmer() {
        splashShimmerAnimator?.cancel()
        splashWordmark.post {
            val w = splashWordmark.width.toFloat().coerceAtLeast(180f)
            val shimmerShader = LinearGradient(
                -w * 0.6f, 0f, w * 0.6f, 0f,
                intArrayOf(
                    Color.parseColor("#1d4ed8"),
                    Color.parseColor("#38bdf8"),
                    Color.parseColor("#ffffff"),
                    Color.parseColor("#00f0ff"),
                    Color.parseColor("#1d4ed8")
                ),
                floatArrayOf(0f, 0.34f, 0.5f, 0.66f, 1f),
                Shader.TileMode.CLAMP
            )
            val shaderMatrix = Matrix()
            splashWordmark.paint.shader = shimmerShader
            splashShimmerAnimator = ValueAnimator.ofFloat(-w * 0.8f, w * 1.4f).apply {
                duration = 1150L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener { anim ->
                    val tx = anim.animatedValue as Float
                    shaderMatrix.setTranslate(tx, 0f)
                    shimmerShader.setLocalMatrix(shaderMatrix)
                    splashWordmark.invalidate()
                }
                start()
            }
        }
    }

    private fun playSplash(autoHide: Boolean) {
        splashOverlay.visibility = View.VISIBLE
        splashOverlay.alpha = 1f
        playFuturisticStartupSound()
        splashEmblem.startAnimation(AnimationSet(true).apply {
            addAnimation(ScaleAnimation(0.78f, 1f, 0.78f, 1f, ScaleAnimation.RELATIVE_TO_SELF, 0.5f, ScaleAnimation.RELATIVE_TO_SELF, 0.5f).apply { duration = 620 })
            addAnimation(AlphaAnimation(0f, 1f).apply { duration = 460 })
        })
        startSplashWordmarkShimmer()
        splashDotStep = 0
        uiHandler.removeCallbacks(splashDotsRunnable)
        uiHandler.post(splashDotsRunnable)
        if (autoHide) uiHandler.postDelayed({ hideSplash() }, 2600L)
    }

    private fun hideSplash() {
        if (splashOverlay.visibility != View.VISIBLE) return
        uiHandler.removeCallbacks(splashDotsRunnable)
        splashShimmerAnimator?.cancel()
        splashOverlay.animate().alpha(0f).setDuration(380L).withEndAction {
            splashOverlay.visibility = View.GONE
        }.start()
    }

    private fun updateLicenseCardUi() {
        val tv = licenseStatusTv ?: return
        tv.text = LicenseManager.getStatusLabel(this)
        tv.setTextColor(
            when {
                LicenseManager.isActivated(this) -> emeraldColor
                LicenseManager.isTrialActive(this) -> amberColor
                else -> redColor
            }
        )
    }

    private fun showLicenseDialog() {
        val devId = LicenseManager.getDeviceId(this)
        val activated = LicenseManager.isActivated(this)
        val trialOk = LicenseManager.isTrialActive(this)
        val statusCol = when {
            activated -> emeraldColor
            trialOk -> amberColor
            else -> redColor
        }

        val dialog = android.app.Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.setCanceledOnTouchOutside(true)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(bgColor, borderColor, 14, 1)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        root.addView(TextView(this).apply {
            text = "GLADMIX • LISENSI & AKTIVASI"
            textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(accentColor)
        })
        root.addView(TextView(this).apply {
            text = LicenseManager.getStatusLabel(this@MainActivity)
            textSize = 11.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(statusCol)
            setPadding(0, dp(4), 0, dp(10))
        })

        val idBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg(slotBg, borderColor, 9, 1)
            setPadding(dp(10), dp(8), dp(8), dp(8))
        }
        idBox.addView(TextView(this).apply {
            text = devId
            textSize = 13.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(textColor)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        idBox.addView(makePillBtn("SALIN ID", true, cyanColor) {
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cb.setPrimaryClip(android.content.ClipData.newPlainText("GLADMIX Device ID", devId))
            Toast.makeText(this@MainActivity, "ID Perangkat disalin: $devId", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(30)))
        root.addView(idBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        if (!activated) {
            val input = android.widget.EditText(this).apply {
                hint = "GLAD-XXXX-XXXX-XXXX"
                setHintTextColor(mutedText)
                setTextColor(textColor)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                isSingleLine = true
                background = cardBg(surfaceColor, borderColor, 9, 1)
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }
            root.addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
            root.addView(makePillBtn("AKTIFKAN SEKARANG", true, emeraldColor) {
                val entered = input.text?.toString() ?: ""
                if (LicenseManager.activateWithCode(this@MainActivity, entered)) {
                    updateLicenseCardUi()
                    Toast.makeText(this@MainActivity, "Aktivasi berhasil! GLADMIX FULL aktif permanen.", Toast.LENGTH_LONG).show()
                    dialog.dismiss()
                } else {
                    Toast.makeText(this@MainActivity, "Kode aktivasi tidak cocok dengan perangkat ini.", Toast.LENGTH_LONG).show()
                }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)).apply { bottomMargin = dp(6) })
            root.addView(makePillBtn("SALIN PESAN ORDER", false, amberColor) {
                val msg = "Halo, saya mau aktivasi GLADMIX Full. ID Perangkat: $devId"
                val cb = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cb.setPrimaryClip(android.content.ClipData.newPlainText("Order GLADMIX", msg))
                Toast.makeText(this@MainActivity, "Pesan order disalin — silakan kirim ke penjual.", Toast.LENGTH_SHORT).show()
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34)).apply { bottomMargin = dp(6) })
        }

        root.addView(makePillBtn("TUTUP", false, mutedText) { dialog.dismiss() },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34)))

        dialog.setContentView(root)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.90f).toInt(), android.view.WindowManager.LayoutParams.WRAP_CONTENT)
        dialog.show()
    }

    private fun toggleEngine() {
        if (engine.isRunning) {
            engine.stop()
        try { MixerService.stop(this) } catch (_: Exception) {}; try { MixerService.stop(this) } catch (_: Exception) {}; updateStatus(false); return
        }
        if (!LicenseManager.hasFullAccess(this)) {
            Toast.makeText(this, "Trial 24 jam berakhir. Masukkan kode aktivasi untuk melanjutkan.", Toast.LENGTH_LONG).show()
            showLicenseDialog()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 101); return
        }
        val ok = engine.start()
        if (ok) { try { MixerService.start(this) } catch (_: Exception) {} }
        updateStatus(ok)
        if (!ok) Toast.makeText(this, "Gagal membuka perangkat mikrofon.", Toast.LENGTH_LONG).show()
    }

    private fun updateStatus(running: Boolean) {
        val khz = if (engine.sampleRate == 48000) "48 kHz" else "${engine.sampleRate / 1000.0} kHz"
        (statusLed.background as? GradientDrawable)?.setColor(if (running) emeraldColor else Color.parseColor("#4d647a"))
        statusText.text = if (running) "LIVE • $khz" else "STANDBY • $khz"
        statusText.setTextColor(if (running) emeraldColor else mutedText)
        engineBtn.text = if (running) "STOP" else "MULAI"
        engineBtn.background = cardBg(if (running) redColor else accentColor, if (running) Color.parseColor("#f08080") else Color.parseColor("#7ec9f5"), 8, 1)
        engineBtn.setTextColor(if (running) Color.WHITE else Color.parseColor("#0a1724"))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) toggleEngine()
        else Toast.makeText(this, "Izin mikrofon diperlukan untuk memproses vokal.", Toast.LENGTH_LONG).show()
    }

    private fun refreshDeviceSummary() {
        val inName = engine.preferredInputDevice?.productName?.toString() ?: "Default Mic"
        val outName = engine.preferredOutputDevice?.productName?.toString() ?: "Default Out"
        deviceSummary.text = "IN: $inName  •  OUT: $outName"
    }

    private fun showAudioDeviceDialog() {
        val dialog = android.app.Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.setCanceledOnTouchOutside(true)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(Color.parseColor("#141923"), borderColor, 14, 1)
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }
        val hdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(this).apply {
            text = "USB AUDIO ROUTING"; textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(textColor)
        })
        titleCol.addView(TextView(this).apply {
            text = "Pilih perangkat Input & Output"; textSize = 9.5f; setTextColor(mutedText)
        })
        hdr.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        hdr.addView(TextView(this).apply {
            text = "✕"; textSize = 15f; setTextColor(mutedText); setPadding(dp(8), dp(2), dp(4), dp(2))
            setOnClickListener { dialog.dismiss() }
        })
        root.addView(hdr, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        val scrollD = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scrollD.addView(body)

        fun rebuildDevices() {
            body.removeAllViews()
            val inputs = engine.getAvailableInputDevices()
            val outputs = engine.getAvailableOutputDevices()

            body.addView(TextView(this).apply {
                text = "INPUT (MIC / USB IN)"; textSize = 9f; typeface = Typeface.DEFAULT_BOLD; setTextColor(cyanColor)
                setPadding(dp(2), dp(4), dp(2), dp(5))
            })
            fun addDevRow(label: String, active: Boolean, col: Int, onClick: () -> Unit) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = cardBg(if (active) Color.parseColor("#182834") else slotBg, if (active) col else borderColor, 8, 1)
                    setPadding(dp(11), dp(9), dp(10), dp(9))
                    setOnClickListener { onClick() }
                }
                row.addView(TextView(this).apply {
                    text = label; textSize = 10.2f; typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    setTextColor(if (active) Color.WHITE else textColor); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
                if (active) {
                    row.addView(TextView(this).apply {
                        text = "● AKTIF"; textSize = 8f; typeface = Typeface.DEFAULT_BOLD; setTextColor(col)
                        background = cardBg(Color.parseColor("#0f2222"), col, 6, 1)
                        setPadding(dp(6), dp(2), dp(6), dp(2))
                    })
                }
                body.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(5) })
            }

            addDevRow("Default (Otomatis)", engine.preferredInputDevice == null, cyanColor) {
                engine.preferredInputDevice = null; engine.applyLiveDeviceRouting(); refreshDeviceSummary(); rebuildDevices()
            }
            inputs.forEach { dev ->
                val active = engine.preferredInputDevice?.id == dev.id
                addDevRow(dev.productName?.toString().orEmpty().ifBlank { "Input #${dev.id}" }, active, cyanColor) {
                    engine.preferredInputDevice = dev; engine.applyLiveDeviceRouting(); refreshDeviceSummary(); rebuildDevices()
                }
            }

            body.addView(TextView(this).apply {
                text = "OUTPUT (HEADSET / USB OUT)"; textSize = 9f; typeface = Typeface.DEFAULT_BOLD; setTextColor(emeraldColor)
                setPadding(dp(2), dp(10), dp(2), dp(5))
            })
            addDevRow("Default (Otomatis)", engine.preferredOutputDevice == null, emeraldColor) {
                engine.preferredOutputDevice = null; engine.applyLiveDeviceRouting(); refreshDeviceSummary(); rebuildDevices()
            }
            outputs.forEach { dev ->
                val active = engine.preferredOutputDevice?.id == dev.id
                addDevRow(dev.productName?.toString().orEmpty().ifBlank { "Output #${dev.id}" }, active, emeraldColor) {
                    engine.preferredOutputDevice = dev; engine.applyLiveDeviceRouting(); refreshDeviceSummary(); rebuildDevices()
                }
            }
        }
        rebuildDevices()

        root.addView(scrollD, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(340)))
        root.addView(makePillBtn("SELESAI", true, cyanColor) { dialog.dismiss() }.apply {
            textSize = 10f
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)).apply { topMargin = dp(10) })

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.90f).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    private fun showSavePresetDialog() {
        val input = EditText(this).apply { hint = "Nama preset" }
        AlertDialog.Builder(this)
            .setTitle("Simpan Preset Custom")
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    presetManager.saveCustomPreset(name, engine)
                    activePresetName = name
                    buildPresetTab()
                    Toast.makeText(this, "Preset \"$name\" tersimpan.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun playFuturisticStartupSound() {
        if (!startupSfxEnabled) return
        // Strong class reference prevents GC from cutting off "Mix your voice! Mix your live!" mid-playback
        uiHandler.postDelayed({
            if (!startupSfxEnabled || isFinishing || isDestroyed) return@postDelayed
            try {
                try { startupVoPlayer?.release() } catch (_: Throwable) {}
                startupVoPlayer = null
                val mp = MediaPlayer()
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                val afd = resources.openRawResourceFd(R.raw.startup_vo) ?: return@postDelayed
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                mp.setVolume(1.0f, 1.0f)
                mp.isLooping = false
                mp.setOnCompletionListener { player ->
                    try { player.release() } catch (_: Throwable) {}
                    if (startupVoPlayer === player) startupVoPlayer = null
                }
                mp.setOnErrorListener { player, _, _ ->
                    try { player.release() } catch (_: Throwable) {}
                    if (startupVoPlayer === player) startupVoPlayer = null
                    true
                }
                mp.prepare()
                startupVoPlayer = mp
                mp.start()
            } catch (_: Throwable) {}
        }, 220L)
    }

    private fun saveMixerState(showToast: Boolean) {
        val prefs = getSharedPreferences("gladmix_autosave", Context.MODE_PRIVATE).edit()
        engine.channels.forEachIndexed { idx, ch ->
            prefs.putFloat("ch_${idx}_gain", ch.gain)
            prefs.putFloat("ch_${idx}_ingain", ch.inputGainDb)
            prefs.putFloat("ch_${idx}_pan", ch.pan)
            prefs.putBoolean("ch_${idx}_mute", ch.muted)
            prefs.putBoolean("ch_${idx}_solo", ch.solo)
            prefs.putFloat("ch_${idx}_aux1", ch.aux1Send)
            prefs.putFloat("ch_${idx}_aux2", ch.aux2FxSend)
            prefs.putFloat("ch_${idx}_eqSub", ch.eqSubDb)
            prefs.putFloat("ch_${idx}_eqUM", ch.eqUpperMidDb)
            prefs.putFloat("ch_${idx}_eqSubF", ch.eqSubFreq)
            prefs.putFloat("ch_${idx}_eqLF", ch.eqLowFreq)
            prefs.putFloat("ch_${idx}_eqLMF", ch.eqLowMidFreq)
            prefs.putFloat("ch_${idx}_eqMF", ch.eqMidFreq)
            prefs.putFloat("ch_${idx}_eqUMF", ch.eqUpperMidFreq)
            prefs.putFloat("ch_${idx}_eqPF", ch.eqPresFreq)
            prefs.putFloat("ch_${idx}_eqHF", ch.eqHighFreq)
            prefs.putFloat("ch_${idx}_eqSubQ", ch.eqSubQ)
            prefs.putFloat("ch_${idx}_eqLQ", ch.eqLowQ)
            prefs.putFloat("ch_${idx}_eqLMQ", ch.eqLowMidQ)
            prefs.putFloat("ch_${idx}_eqMQ", ch.eqMidQ)
            prefs.putFloat("ch_${idx}_eqUMQ", ch.eqUpperMidQ)
            prefs.putFloat("ch_${idx}_eqPQ", ch.eqPresQ)
            prefs.putFloat("ch_${idx}_eqHQ", ch.eqHighQ)
            prefs.putFloat("ch_${idx}_mVC", ch.musicVocalCut)
            prefs.putFloat("ch_${idx}_mBP", ch.musicBassPunch)
            prefs.putFloat("ch_${idx}_mSW", ch.musicStereoWidth)
            prefs.putBoolean("ch_${idx}_ppEn", ch.pingPongEnabled)
            prefs.putBoolean("ch_${idx}_chEn", ch.chorusEnabled)
            prefs.putBoolean("ch_${idx}_wdEn", ch.widenerEnabled)
            prefs.putFloat("ch_${idx}_eqL", ch.eqLowDb)
            prefs.putFloat("ch_${idx}_eqM", ch.eqMidDb)
            prefs.putFloat("ch_${idx}_eqLM", ch.eqLowMidDb)
            prefs.putFloat("ch_${idx}_eqP", ch.eqPresenceDb)
            prefs.putFloat("ch_${idx}_eqH", ch.eqHighDb)
            prefs.putFloat("ch_${idx}_hpfF", ch.hpfFreq)
            prefs.putBoolean("ch_${idx}_clarEn", ch.clarityEnabled)
            prefs.putFloat("ch_${idx}_clarAmt", ch.clarityAmount)
            prefs.putBoolean("ch_${idx}_gateEn", ch.gateEnabled)
            prefs.putBoolean("ch_${idx}_hpfEn", ch.hpfEnabled)
            prefs.putBoolean("ch_${idx}_eqEn", ch.eqEnabled)
            prefs.putBoolean("ch_${idx}_deEssEn", ch.deEsserEnabled)
            prefs.putBoolean("ch_${idx}_compEn", ch.compEnabled)
            prefs.putBoolean("ch_${idx}_hrmEn", ch.harmonyEnabled)
            prefs.putFloat("ch_${idx}_revSend", ch.reverbSend)
            prefs.putFloat("ch_${idx}_echoSend", ch.echoSend)
            prefs.putFloat("ch_${idx}_hrmSend", ch.harmonySend)
            prefs.putBoolean("ch_${idx}_revEn", ch.reverbEnabled)
            prefs.putBoolean("ch_${idx}_dynEn", ch.dynEqEnabled)
            prefs.putFloat("ch_${idx}_dynFreq", ch.dynEqFreqHz)
            prefs.putFloat("ch_${idx}_dynThr", ch.dynEqThresholdDb)
            prefs.putFloat("ch_${idx}_dynCut", ch.dynEqMaxCutDb)
            prefs.putFloat("ch_${idx}_dynQ", ch.dynEqQ)
            prefs.putBoolean("ch_${idx}_dlyEn", ch.delayEnabled)
        }
        prefs.putFloat("m_gainL", engine.masterGainL)
        prefs.putFloat("m_gainR", engine.masterGainR)
        prefs.putFloat("m_revMix", engine.reverbMix)
        prefs.putInt("m_revMode", engine.reverbMode)
        prefs.putFloat("m_dlyMix", engine.echoMix)
        prefs.putFloat("m_hrmMix", engine.harmonyMix)
        prefs.putInt("m_hrmMode", engine.harmonyMode)
        prefs.putInt("m_hrmKey", engine.harmonyKeyRoot)
        prefs.putInt("m_hrmScale", engine.harmonyScaleType)
        prefs.putFloat("m_hrmTone", engine.harmonyTone)
        prefs.putFloat("m_hrmSpread", engine.harmonySpread)
        prefs.putFloat("m_hrmHum", engine.harmonyHumanize)
        prefs.putString("active_music_eq", activeMusicEq)
        prefs.putString("active_vocal_eq", activeVocalEq)
        prefs.putBoolean("direct_mon_wet", engine.directMonitorWetOnly)
        prefs.putBoolean("use_aaudio_basic", engine.useAaudio)
        prefs.putBoolean("auto_duck_en", engine.autoDuckEnabled)
        prefs.putFloat("auto_duck_db", engine.autoDuckDepthDb)
        prefs.putInt("orientation_mode", orientationMode)
        prefs.putBoolean("cfg_keepScreen", keepScreenOnEnabled)
        prefs.putBoolean("cfg_haptic", hapticEnabled)
        prefs.putBoolean("cfg_startupSfx", startupSfxEnabled)
        prefs.putBoolean("cfg_faderLocked", faderLocked)
        autoFxEnabled = getSharedPreferences("gladmix_prefs", Context.MODE_PRIVATE).getBoolean("cfg_autoFxEnabled", false)
        getSharedPreferences("gladmix_prefs", Context.MODE_PRIVATE).let { gp ->
            stageThemeIdx = gp.getInt("cfg_stageThemeIdx", 0).coerceIn(0, 3)
            stageNameText = gp.getString("cfg_stageName", "STAGE")?.ifBlank { "STAGE" } ?: "STAGE"
            stageBgDimPct = gp.getInt("cfg_stageBgDim", 65).coerceIn(30, 85)
            stageBgPath = gp.getString("cfg_stageBgPath", "") ?: ""
        }
        prefs.putFloat("cfg_sfxVol", sfxVolume)
        prefs.putString("lbl_vocal", vocalInputLabel)
        prefs.putString("lbl_music", musicInputLabel)
        prefs.putString("lbl_out", masterOutputLabel)
        prefs.putInt("plugin_schema", 9)
        prefs.putInt("buffer_mode", engine.bufferMode)
        prefs.putFloat("pp_mix", engine.pingPongMix)
        prefs.putFloat("pp_fb", engine.pingPongFeedback)
        prefs.putInt("pp_ms", engine.pingPongDelayMs)
        prefs.putFloat("pp_spread", engine.pingPongSpread)
        prefs.putFloat("ch_mix", engine.chorusMix)
        prefs.putFloat("ch_rate", engine.chorusRateHz)
        prefs.putFloat("ch_depth", engine.chorusDepth)
        prefs.putFloat("wd_width", engine.widenerWidth)
        prefs.putString("active_preset", activePresetName)
        sendTargets.forEach { (k, v) -> prefs.putString("st_$k", v) }
        customPluginNames.forEach { (k, v) -> prefs.putString("cp_$k", v) }
        prefs.apply()
        if (showToast) {
            Toast.makeText(this, "Setting mixer tersimpan!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadMixerState() {
        val p = getSharedPreferences("gladmix_autosave", Context.MODE_PRIVATE)
        if (!p.contains("m_gainL")) return
        engine.channels.forEachIndexed { idx, ch ->
            ch.gain = p.getFloat("ch_${idx}_gain", ch.gain)
            ch.inputGainDb = p.getFloat("ch_${idx}_ingain", ch.inputGainDb)
            ch.pan = p.getFloat("ch_${idx}_pan", ch.pan)
            ch.muted = p.getBoolean("ch_${idx}_mute", ch.muted)
            ch.solo = p.getBoolean("ch_${idx}_solo", ch.solo)
            ch.aux1Send = p.getFloat("ch_${idx}_aux1", ch.aux1Send)
            ch.aux2FxSend = p.getFloat("ch_${idx}_aux2", ch.aux2FxSend)
            ch.eqSubDb = p.getFloat("ch_${idx}_eqSub", ch.eqSubDb)
            ch.eqUpperMidDb = p.getFloat("ch_${idx}_eqUM", ch.eqUpperMidDb)
            ch.eqSubFreq = p.getFloat("ch_${idx}_eqSubF", ch.eqSubFreq)
            ch.eqLowFreq = p.getFloat("ch_${idx}_eqLF", ch.eqLowFreq)
            ch.eqLowMidFreq = p.getFloat("ch_${idx}_eqLMF", ch.eqLowMidFreq)
            ch.eqMidFreq = p.getFloat("ch_${idx}_eqMF", ch.eqMidFreq)
            ch.eqUpperMidFreq = p.getFloat("ch_${idx}_eqUMF", ch.eqUpperMidFreq)
            ch.eqPresFreq = p.getFloat("ch_${idx}_eqPF", ch.eqPresFreq)
            ch.eqHighFreq = p.getFloat("ch_${idx}_eqHF", ch.eqHighFreq)
            ch.eqSubQ = p.getFloat("ch_${idx}_eqSubQ", ch.eqSubQ)
            ch.eqLowQ = p.getFloat("ch_${idx}_eqLQ", ch.eqLowQ)
            ch.eqLowMidQ = p.getFloat("ch_${idx}_eqLMQ", ch.eqLowMidQ)
            ch.eqMidQ = p.getFloat("ch_${idx}_eqMQ", ch.eqMidQ)
            ch.eqUpperMidQ = p.getFloat("ch_${idx}_eqUMQ", ch.eqUpperMidQ)
            ch.eqPresQ = p.getFloat("ch_${idx}_eqPQ", ch.eqPresQ)
            ch.eqHighQ = p.getFloat("ch_${idx}_eqHQ", ch.eqHighQ)
            ch.musicVocalCut = 0f
            ch.musicBassPunch = p.getFloat("ch_${idx}_mBP", ch.musicBassPunch)
            ch.musicStereoWidth = p.getFloat("ch_${idx}_mSW", ch.musicStereoWidth)
            ch.pingPongEnabled = p.getBoolean("ch_${idx}_ppEn", ch.pingPongEnabled)
            ch.chorusEnabled = p.getBoolean("ch_${idx}_chEn", ch.chorusEnabled)
            ch.widenerEnabled = p.getBoolean("ch_${idx}_wdEn", ch.widenerEnabled)
            ch.eqLowDb = p.getFloat("ch_${idx}_eqL", ch.eqLowDb)
            ch.eqMidDb = p.getFloat("ch_${idx}_eqM", ch.eqMidDb)
            ch.eqLowMidDb = p.getFloat("ch_${idx}_eqLM", ch.eqLowMidDb)
            ch.eqPresenceDb = p.getFloat("ch_${idx}_eqP", ch.eqPresenceDb)
            ch.eqHighDb = p.getFloat("ch_${idx}_eqH", ch.eqHighDb)
            ch.hpfFreq = p.getFloat("ch_${idx}_hpfF", ch.hpfFreq)
            ch.clarityEnabled = p.getBoolean("ch_${idx}_clarEn", ch.clarityEnabled)
            ch.clarityAmount = p.getFloat("ch_${idx}_clarAmt", ch.clarityAmount)
            ch.gateEnabled = p.getBoolean("ch_${idx}_gateEn", ch.gateEnabled)
            ch.hpfEnabled = p.getBoolean("ch_${idx}_hpfEn", ch.hpfEnabled)
            ch.eqEnabled = p.getBoolean("ch_${idx}_eqEn", ch.eqEnabled)
            ch.deEsserEnabled = p.getBoolean("ch_${idx}_deEssEn", ch.deEsserEnabled)
            ch.compEnabled = p.getBoolean("ch_${idx}_compEn", ch.compEnabled)
            ch.harmonyEnabled = p.getBoolean("ch_${idx}_hrmEn", ch.harmonyEnabled)
            ch.reverbSend = p.getFloat("ch_${idx}_revSend", ch.reverbSend).coerceIn(0f, 1f)
            ch.echoSend = p.getFloat("ch_${idx}_echoSend", ch.echoSend).coerceIn(0f, 1f)
            ch.harmonySend = p.getFloat("ch_${idx}_hrmSend", ch.harmonySend).coerceIn(0f, 1f)
            ch.reverbEnabled = p.getBoolean("ch_${idx}_revEn", ch.reverbEnabled)
            ch.dynEqEnabled = p.getBoolean("ch_${idx}_dynEn", ch.dynEqEnabled)
            ch.dynEqFreqHz = p.getFloat("ch_${idx}_dynFreq", ch.dynEqFreqHz)
            ch.dynEqThresholdDb = p.getFloat("ch_${idx}_dynThr", ch.dynEqThresholdDb)
            ch.dynEqMaxCutDb = p.getFloat("ch_${idx}_dynCut", ch.dynEqMaxCutDb)
            ch.dynEqQ = p.getFloat("ch_${idx}_dynQ", ch.dynEqQ)
            ch.delayEnabled = p.getBoolean("ch_${idx}_dlyEn", ch.delayEnabled)
            engine.syncFilters(idx)
        }
        engine.masterGainL = p.getFloat("m_gainL", engine.masterGainL)
        engine.masterGainR = p.getFloat("m_gainR", engine.masterGainR)
        engine.reverbMix = p.getFloat("m_revMix", engine.reverbMix)
        engine.reverbMode = p.getInt("m_revMode", engine.reverbMode).coerceIn(0, 3)
        engine.echoMix = p.getFloat("m_dlyMix", engine.echoMix)
        engine.harmonyMix = p.getFloat("m_hrmMix", engine.harmonyMix)
        engine.harmonyMode = p.getInt("m_hrmMode", engine.harmonyMode).coerceIn(0, VocalHarmony.MODE_LABELS.lastIndex)
        engine.harmonyKeyRoot = p.getInt("m_hrmKey", engine.harmonyKeyRoot).coerceIn(-1, 11)
        engine.harmonyScaleType = p.getInt("m_hrmScale", engine.harmonyScaleType).coerceIn(0, 1)
        engine.harmonyTone = p.getFloat("m_hrmTone", engine.harmonyTone).coerceIn(0f, 1f)
        engine.harmonySpread = p.getFloat("m_hrmSpread", engine.harmonySpread).coerceIn(0f, 1f)
        engine.harmonyHumanize = p.getFloat("m_hrmHum", engine.harmonyHumanize).coerceIn(0f, 1f)
        activeMusicEq = p.getString("active_music_eq", activeMusicEq) ?: activeMusicEq
        activeVocalEq = p.getString("active_vocal_eq", activeVocalEq) ?: activeVocalEq
        engine.directMonitorWetOnly = p.getBoolean("direct_mon_wet", false)
        engine.useAaudio = p.getBoolean("use_aaudio_basic", false)
        engine.autoDuckEnabled = p.getBoolean("auto_duck_en", false)
        engine.autoDuckDepthDb = p.getFloat("auto_duck_db", 6f).coerceIn(3f, 9f)
        orientationMode = p.getInt("orientation_mode", 0).coerceIn(0, 2)
        applyOrientationMode()
        keepScreenOnEnabled = p.getBoolean("cfg_keepScreen", true)
        hapticEnabled = p.getBoolean("cfg_haptic", true)
        startupSfxEnabled = p.getBoolean("cfg_startupSfx", true)
        faderLocked = p.getBoolean("cfg_faderLocked", false)
        sfxVolume = p.getFloat("cfg_sfxVol", 0.90f).coerceIn(0f, 1f)
        applyKeepScreenOn()
        vocalInputLabel = p.getString("lbl_vocal", vocalInputLabel) ?: "INSERT"
        musicInputLabel = p.getString("lbl_music", musicInputLabel) ?: "INSERT"
        masterOutputLabel = p.getString("lbl_out", masterOutputLabel) ?: "STEREO BUS"
        activePresetName = p.getString("active_preset", activePresetName) ?: activePresetName
        sendTargets.keys.toList().forEach { k ->
            p.getString("st_$k", null)?.let { sendTargets[k] = it }
        }
        engine.bufferMode = p.getInt("buffer_mode", engine.bufferMode).coerceIn(0, 2)
        if (p.getInt("plugin_schema", 0) >= 8) {
            engine.pingPongMix = p.getFloat("pp_mix", engine.pingPongMix)
            engine.pingPongFeedback = p.getFloat("pp_fb", engine.pingPongFeedback)
            engine.pingPongDelayMs = p.getInt("pp_ms", engine.pingPongDelayMs)
            engine.pingPongSpread = p.getFloat("pp_spread", engine.pingPongSpread)
            engine.chorusMix = p.getFloat("ch_mix", engine.chorusMix)
            engine.chorusRateHz = p.getFloat("ch_rate", engine.chorusRateHz)
            engine.chorusDepth = p.getFloat("ch_depth", engine.chorusDepth)
            engine.widenerWidth = p.getFloat("wd_width", engine.widenerWidth)
            p.all.forEach { (k, v) ->
                if (k.startsWith("cp_") && v is String) {
                    customPluginNames[k.removePrefix("cp_")] = v
                }
            }
        } else {
            // Fresh upgrade to v0.8.0: keep plugin rack empty so user picks EQ & FX freely
            customPluginNames.clear()
            engine.channels.forEach { ch ->
                ch.hpfEnabled = false; ch.gateEnabled = false; ch.eqEnabled = false
                ch.compEnabled = false; ch.deEsserEnabled = false; ch.clarityEnabled = false
                ch.harmonyEnabled = false; ch.reverbEnabled = false; ch.delayEnabled = false
                ch.pingPongEnabled = false
            }
        }
    }

    private fun styleSettingToggle(b: Button, label: String, on: Boolean, color: Int) {
        b.text = "$label: ${if (on) "ON" else "OFF"}"
        b.maxLines = 1
        b.ellipsize = android.text.TextUtils.TruncateAt.END
        b.includeFontPadding = false
        b.minWidth = 0
        b.minimumWidth = 0
        b.setPadding(dp(4), 0, dp(4), 0)
        b.setAutoSizeTextTypeUniformWithConfiguration(7, 10, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        b.setTextColor(if (on) Color.WHITE else mutedText)
        b.background = cardBg(if (on) Color.parseColor("#1a2533") else slotBg, if (on) color else borderColor, 8, 1)
    }

    private fun isLandscape(): Boolean {
        return resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        mixerContainer.post {
            buildMixerStrips()
            buildFxTab()
        }
        mixerContainer.postDelayed({
            buildMixerStrips()
        }, 120L)
    }

    private fun applyOrientationMode() {
        requestedOrientation = when (orientationMode) {
            1 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            2 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            else -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun formatRecTime(sec: Int): String {
        val m = (sec / 60).coerceAtLeast(0)
        val s = (sec % 60).coerceAtLeast(0)
        return String.format(java.util.Locale.US, "%02d:%02d", m, s)
    }

    private fun createWavTargetFile(): java.io.File {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
        val dir = java.io.File(getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC) ?: filesDir, "GLADMIX")
        return java.io.File(dir, "GLADMIX_$stamp.wav")
    }

    private fun startWavVocalOnlyFallback(toastMsg: String) {
        val target = createWavTargetFile()
        if (engine.startRecording(target, null)) {
            recBtnRef?.let { styleSettingToggle(it, "STOP • 00:00", true, redColor) }
            recStatusTv?.text = "Merekam (Vokal+FX): ${target.name}"
            Toast.makeText(this, toastMsg, Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(this, "Gagal memulai rekaman WAV", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startWavWithPlaybackCapture(resultCode: Int, data: Intent) {
        try {
            MixerService.startCapture(this)
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
            val mp = mpm.getMediaProjection(resultCode, data)
            if (mp == null) {
                startWavVocalOnlyFallback("AudioCapture tidak tersedia — merekam vokal + efek")
                return
            }
            mediaProjection = mp
            val pbCapture = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val cfg = android.media.AudioPlaybackCaptureConfiguration.Builder(mp)
                    .addMatchingUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(android.media.AudioAttributes.USAGE_GAME)
                    .build()
                val fmt = android.media.AudioFormat.Builder()
                    .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(engine.sampleRate)
                    .setChannelMask(android.media.AudioFormat.CHANNEL_IN_STEREO)
                    .build()
                val minBuf = android.media.AudioRecord.getMinBufferSize(
                    engine.sampleRate,
                    android.media.AudioFormat.CHANNEL_IN_STEREO,
                    android.media.AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)
                android.media.AudioRecord.Builder()
                    .setAudioPlaybackCaptureConfig(cfg)
                    .setAudioFormat(fmt)
                    .setBufferSizeInBytes(minBuf * 2)
                    .build()
            } else {
                null
            }
            val target = createWavTargetFile()
            if (engine.startRecording(target, pbCapture)) {
                recBtnRef?.let { styleSettingToggle(it, "STOP • 00:00", true, redColor) }
                recStatusTv?.text = "Merekam (Vokal+FX+YouTube): ${target.name}"
                Toast.makeText(this, "Rekam WAV aktif (Vokal + Musik/YouTube)!", Toast.LENGTH_SHORT).show()
            } else {
                try { pbCapture?.release() } catch (_: Throwable) {}
                try { mp.stop() } catch (_: Throwable) {}
                mediaProjection = null
                Toast.makeText(this, "Gagal memulai rekaman WAV", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Throwable) {
            try { mediaProjection?.stop() } catch (_: Throwable) {}
            mediaProjection = null
            startWavVocalOnlyFallback("Capture YouTube diblokir sistem — merekam vokal + efek")
        }
    }

    private fun updateRealRtaUi(active: Boolean, statusText: String) {
        realRtaStatusTv?.text = statusText
        realRtaStatusTv?.setTextColor(if (active) emeraldColor else mutedText)
        realRtaBtn?.let { btn ->
            btn.text = if (active) "STOP RTA" else "REAL RTA"
            val col = if (active) redColor else cyanColor
            btn.setTextColor(col)
            btn.background = cardBg(if (active) 0xFF2B1B20.toInt() else slotBg, col, 14, 1)
        }
    }

    private fun toggleRealRtaCapture() {
        if (playbackRta.isRunning) {
            playbackRta.stop()
            updateRealRtaUi(false, "REAL RTA: OFF (Ketuk untuk FFT asli YouTube)")
            Toast.makeText(this, "REAL RTA dihentikan", Toast.LENGTH_SHORT).show()
            return
        }
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
            Toast.makeText(this, "REAL RTA membutuhkan Android 10+", Toast.LENGTH_SHORT).show()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            Toast.makeText(this, "Izinkan mikrofon/audio dulu lalu ketuk REAL RTA lagi", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
            startActivityForResult(mpm.createScreenCaptureIntent(), 304)
        } catch (_: Throwable) {
            updateRealRtaUi(false, "REAL RTA tidak didukung di perangkat ini")
            Toast.makeText(this, "Perangkat tidak mendukung AudioPlaybackCapture", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startRealRtaCapture(resultCode: Int, data: Intent) {
        MixerService.startCapture(this)
        updateRealRtaUi(false, "REAL RTA: Mengaktifkan capture audio...")
        // Delay slightly so ForegroundService with mediaProjection type is active (required on Android 14+)
        uiHandler.postDelayed({
            try {
                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
                val mp = mpm.getMediaProjection(resultCode, data)
                if (mp == null) {
                    updateRealRtaUi(false, "REAL RTA gagal dimulai")
                    return@postDelayed
                }
                mp.registerCallback(object : android.media.projection.MediaProjection.Callback() {
                    override fun onStop() {
                        uiHandler.post {
                            if (playbackRta.isRunning) {
                                playbackRta.stop()
                                updateRealRtaUi(false, "REAL RTA: Dihentikan sistem")
                            }
                        }
                    }
                }, uiHandler)
                val sr = if (engine.sampleRate in 16000..96000) engine.sampleRate else 48000
                if (playbackRta.start(mp, sr)) {
                    updateRealRtaUi(true, "REAL RTA: AKTIF • FFT 1024-bin Asli (YouTube)")
                    Toast.makeText(this, "REAL RTA aktif! Spektrum & meter memakai FFT asli.", Toast.LENGTH_SHORT).show()
                } else {
                    try { mp.stop() } catch (_: Throwable) {}
                    updateRealRtaUi(false, "REAL RTA diblokir sistem / DRM")
                    Toast.makeText(this, "AudioPlaybackCapture gagal dibuka di perangkat ini", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Throwable) {
                updateRealRtaUi(false, "REAL RTA diblokir sistem (Android 14+)")
                Toast.makeText(this, "Gagal mengaktifkan AudioPlaybackCapture", Toast.LENGTH_SHORT).show()
            }
        }, 220L)
    }

    private fun toggleWavRecording() {
        if (engine.isRecording) {
            val saved = engine.stopRecording()
            try { mediaProjection?.stop() } catch (_: Throwable) {}
            mediaProjection = null
            recBtnRef?.let { styleSettingToggle(it, "MASTER REC", false, redColor) }
            val msg = if (saved != null) "Tersimpan: ${saved.name}" else "Rekaman dihentikan"
            recStatusTv?.text = msg
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            return
        }
        if (!engine.isRunning) {
            Toast.makeText(this, "Nyalakan ENGINE dulu sebelum mulai rekam WAV", Toast.LENGTH_SHORT).show()
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            try {
                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
                startActivityForResult(mpm.createScreenCaptureIntent(), 303)
            } catch (_: Throwable) {
                startWavVocalOnlyFallback("Merekam vokal + efek (tanpa audio sistem)")
            }
        } else {
            startWavVocalOnlyFallback("Android < 10 — merekam vokal + efek")
        }
    }

    private fun floatArrayToJson(arr: FloatArray): org.json.JSONArray {
        val j = org.json.JSONArray()
        for (v in arr) j.put(v.toDouble())
        return j
    }

    private fun jsonToFloatArray(j: org.json.JSONArray?, fallback: FloatArray): FloatArray {
        if (j == null || j.length() != fallback.size) return fallback
        return FloatArray(fallback.size) { i -> j.optDouble(i, fallback[i].toDouble()).toFloat() }
    }

    private fun showSceneRecallDialog() {
        val sp = getSharedPreferences("gladmix_scenes", Context.MODE_PRIVATE)
        val arr = try { org.json.JSONArray(sp.getString("scenes_json", "[]")) } catch (_: Throwable) { org.json.JSONArray() }

        val d = android.app.Dialog(this)
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        d.setCanceledOnTouchOutside(true)

        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 16, 1)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val hdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(10))
        }
        hdr.addView(TextView(this).apply {
            text = "SCENE RECALL  (${arr.length()}/12)"
            textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(amberColor)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        hdr.addView(TextView(this).apply {
            text = "×"; textSize = 18f; typeface = Typeface.DEFAULT_BOLD; setTextColor(mutedText)
            setPadding(dp(8), 0, dp(4), 0); setOnClickListener { d.dismiss() }
        })
        shell.addView(hdr)

        // Quick inline store new scene row
        val saveRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        val nameInput = EditText(this).apply {
            hint = "Nama scene baru (mis. Dangdut Live)"
            setHintTextColor(mutedText); setTextColor(textColor); textSize = 12f; isSingleLine = true
            background = cardBg(Color.parseColor("#0b0f16"), borderColor, 9, 1)
            setPadding(dp(10), dp(9), dp(10), dp(9))
        }
        saveRow.addView(nameInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        saveRow.addView(makePillBtn("+ SIMPAN", true, emeraldColor) {
            val ch0 = engine.channels[0]; val ch1 = engine.channels[1]; val fx = engine.channels[2]
            val name = nameInput.text?.toString()?.trim().orEmpty().ifBlank { "Scene ${arr.length() + 1}" }
            val o = org.json.JSONObject().apply {
                put("name", name)
                put("vGain", ch0.gain.toDouble()); put("vInDb", ch0.inputGainDb.toDouble()); put("vMute", ch0.muted)
                put("vHpfEn", ch0.hpfEnabled); put("vHpfHz", ch0.hpfFreq.toDouble())
                put("vGateEn", ch0.gateEnabled); put("vCompEn", ch0.compEnabled)
                put("vDeEssEn", ch0.deEsserEnabled); put("vClarityEn", ch0.clarityEnabled)
                put("vDynEqEn", ch0.dynEqEnabled); put("vEqEn", ch0.eqEnabled)
                put("vEqG", floatArrayToJson(ch0.getEqGains())); put("vEqF", floatArrayToJson(ch0.getEqFreqs())); put("vEqQ", floatArrayToJson(ch0.getEqQs()))
                put("vRevEn", ch0.reverbEnabled); put("vRevSend", ch0.reverbSend.toDouble())
                put("vDlyEn", ch0.delayEnabled); put("vDlySend", ch0.echoSend.toDouble())
                put("vHrmEn", ch0.harmonyEnabled); put("vHrmSend", ch0.harmonySend.toDouble())
                put("mGain", ch1.gain.toDouble()); put("mMute", ch1.muted); put("mEqEn", ch1.eqEnabled)
                put("mEqG", floatArrayToJson(ch1.getEqGains())); put("mEqF", floatArrayToJson(ch1.getEqFreqs())); put("mEqQ", floatArrayToJson(ch1.getEqQs()))
                put("mEqName", activeMusicEq)
                put("fxGain", fx.gain.toDouble()); put("fxMute", fx.muted)
                put("fxRevEn", fx.reverbEnabled); put("fxRevSend", fx.reverbSend.toDouble())
                put("fxDlyEn", fx.delayEnabled); put("fxDlySend", fx.echoSend.toDouble())
                put("fxHrmEn", fx.harmonyEnabled); put("fxHrmSend", fx.harmonySend.toDouble())
                put("fxPpEn", fx.pingPongEnabled); put("fxChoEn", fx.chorusEnabled); put("fxWidEn", fx.widenerEnabled)
                put("mL", engine.masterGainL.toDouble()); put("mR", engine.masterGainR.toDouble())
                put("revMix", engine.reverbMix.toDouble()); put("revMode", engine.reverbMode)
                put("dlyMix", engine.echoMix.toDouble()); put("dlyMs", engine.echoDelayMs)
                put("hrmMix", engine.harmonyMix.toDouble()); put("hrmMode", engine.harmonyMode); put("hrmKey", engine.harmonyKeyRoot)
                put("duckEn", engine.autoDuckEnabled); put("duckDb", engine.autoDuckDepthDb.toDouble())
            }
            val next = org.json.JSONArray()
            val startIdx = if (arr.length() >= 12) 1 else 0
            for (k in startIdx until arr.length()) next.put(arr.get(k))
            next.put(o)
            if (sp.edit().putString("scenes_json", next.toString()).commit()) {
                Toast.makeText(this, "Scene '$name' tersimpan! (${next.length()}/12)", Toast.LENGTH_SHORT).show()
                d.dismiss(); showSceneRecallDialog()
            } else {
                Toast.makeText(this, "Gagal menyimpan scene", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(36)))
        shell.addView(saveRow)

        val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (arr.length() == 0) {
            listCol.addView(TextView(this).apply {
                text = "Belum ada scene tersimpan. Ketik nama di atas lalu tekan + SIMPAN."
                textSize = 11f; setTextColor(mutedText); gravity = Gravity.CENTER; setPadding(dp(8), dp(14), dp(8), dp(14))
            })
        } else {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val sName = o.optString("name", "Scene ${i + 1}")
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = cardBg(slotBg, borderColor, 9, 1)
                    setPadding(dp(10), dp(8), dp(8), dp(8))
                }
                row.addView(TextView(this).apply {
                    text = "${i + 1}"
                    textSize = 10f; typeface = Typeface.DEFAULT_BOLD; setTextColor(amberColor); gravity = Gravity.CENTER
                    background = cardBg(Color.parseColor("#241e12"), amberColor, 6, 1)
                }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { rightMargin = dp(8) })
                row.addView(TextView(this).apply {
                    text = sName; textSize = 12f; typeface = Typeface.DEFAULT_BOLD; setTextColor(textColor)
                    setOnClickListener {
                        val ch0 = engine.channels[0]; val ch1 = engine.channels[1]; val fx = engine.channels[2]
                        ch0.gain = o.optDouble("vGain", ch0.gain.toDouble()).toFloat().coerceIn(0f, 1.5f)
                        ch0.inputGainDb = o.optDouble("vInDb", ch0.inputGainDb.toDouble()).toFloat()
                        ch0.muted = o.optBoolean("vMute", ch0.muted)
                        ch0.hpfEnabled = o.optBoolean("vHpfEn", ch0.hpfEnabled)
                        ch0.hpfFreq = o.optDouble("vHpfHz", ch0.hpfFreq.toDouble()).toFloat().coerceIn(40f, 220f)
                        ch0.gateEnabled = o.optBoolean("vGateEn", ch0.gateEnabled)
                        ch0.compEnabled = o.optBoolean("vCompEn", ch0.compEnabled)
                        ch0.deEsserEnabled = o.optBoolean("vDeEssEn", ch0.deEsserEnabled)
                        ch0.clarityEnabled = o.optBoolean("vClarityEn", ch0.clarityEnabled)
                        ch0.dynEqEnabled = o.optBoolean("vDynEqEn", ch0.dynEqEnabled)
                        ch0.eqEnabled = o.optBoolean("vEqEn", ch0.eqEnabled)
                        ch0.setEqArrays(jsonToFloatArray(o.optJSONArray("vEqG"), ch0.getEqGains()), jsonToFloatArray(o.optJSONArray("vEqF"), ch0.getEqFreqs()), jsonToFloatArray(o.optJSONArray("vEqQ"), ch0.getEqQs()))
                        ch0.reverbEnabled = o.optBoolean("vRevEn", ch0.reverbEnabled)
                        ch0.reverbSend = o.optDouble("vRevSend", ch0.reverbSend.toDouble()).toFloat().coerceIn(0f, 1f)
                        ch0.delayEnabled = o.optBoolean("vDlyEn", ch0.delayEnabled)
                        ch0.echoSend = o.optDouble("vDlySend", ch0.echoSend.toDouble()).toFloat().coerceIn(0f, 1f)
                        ch0.harmonyEnabled = o.optBoolean("vHrmEn", ch0.harmonyEnabled)
                        ch0.harmonySend = o.optDouble("vHrmSend", ch0.harmonySend.toDouble()).toFloat().coerceIn(0f, 1f)
                        ch1.gain = o.optDouble("mGain", ch1.gain.toDouble()).toFloat().coerceIn(0f, 1.5f)
                        ch1.muted = o.optBoolean("mMute", ch1.muted)
                        ch1.eqEnabled = o.optBoolean("mEqEn", ch1.eqEnabled)
                        ch1.setEqArrays(jsonToFloatArray(o.optJSONArray("mEqG"), ch1.getEqGains()), jsonToFloatArray(o.optJSONArray("mEqF"), ch1.getEqFreqs()), jsonToFloatArray(o.optJSONArray("mEqQ"), ch1.getEqQs()))
                        activeMusicEq = o.optString("mEqName", activeMusicEq)
                        fx.gain = o.optDouble("fxGain", fx.gain.toDouble()).toFloat().coerceIn(0f, 1.5f)
                        fx.muted = o.optBoolean("fxMute", fx.muted)
                        fx.reverbEnabled = o.optBoolean("fxRevEn", fx.reverbEnabled)
                        fx.reverbSend = o.optDouble("fxRevSend", fx.reverbSend.toDouble()).toFloat().coerceIn(0f, 1f)
                        fx.delayEnabled = o.optBoolean("fxDlyEn", fx.delayEnabled)
                        fx.echoSend = o.optDouble("fxDlySend", fx.echoSend.toDouble()).toFloat().coerceIn(0f, 1f)
                        fx.harmonyEnabled = o.optBoolean("fxHrmEn", fx.harmonyEnabled)
                        fx.harmonySend = o.optDouble("fxHrmSend", fx.harmonySend.toDouble()).toFloat().coerceIn(0f, 1f)
                        fx.pingPongEnabled = o.optBoolean("fxPpEn", fx.pingPongEnabled)
                        fx.chorusEnabled = o.optBoolean("fxChoEn", fx.chorusEnabled)
                        fx.widenerEnabled = o.optBoolean("fxWidEn", fx.widenerEnabled)
                        engine.masterGainL = o.optDouble("mL", engine.masterGainL.toDouble()).toFloat().coerceIn(0f, 1.5f)
                        engine.masterGainR = o.optDouble("mR", engine.masterGainR.toDouble()).toFloat().coerceIn(0f, 1.5f)
                        engine.reverbMix = o.optDouble("revMix", engine.reverbMix.toDouble()).toFloat().coerceIn(0f, 1f)
                        engine.reverbMode = o.optInt("revMode", engine.reverbMode).coerceIn(0, VocalReverb.MODE_LABELS.lastIndex)
                        engine.echoMix = o.optDouble("dlyMix", engine.echoMix.toDouble()).toFloat().coerceIn(0f, 1f)
                        engine.echoDelayMs = o.optInt("dlyMs", engine.echoDelayMs).coerceIn(60, 600)
                        engine.harmonyMix = o.optDouble("hrmMix", engine.harmonyMix.toDouble()).toFloat().coerceIn(0f, 1f)
                        engine.harmonyMode = o.optInt("hrmMode", engine.harmonyMode).coerceIn(0, VocalHarmony.MODE_LABELS.lastIndex)
                        engine.harmonyKeyRoot = o.optInt("hrmKey", engine.harmonyKeyRoot).coerceIn(-1, 11)
                        engine.autoDuckEnabled = o.optBoolean("duckEn", engine.autoDuckEnabled)
                        engine.autoDuckDepthDb = o.optDouble("duckDb", engine.autoDuckDepthDb.toDouble()).toFloat().coerceIn(3f, 9f)
                        applyMusicSystemEq(ch1); buildMusicEqRow()
                        pushYoutubeVolume(engine.getEffectiveYoutubeVolumePercent())
                        saveMixerState(false); refreshAll()
                        Toast.makeText(this@MainActivity, "Scene '$sName' aktif!", Toast.LENGTH_SHORT).show()
                        d.dismiss()
                    }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val delIdx = i
                row.addView(TextView(this).apply {
                    text = "×"; textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setTextColor(redColor); gravity = Gravity.CENTER
                    setPadding(dp(8), dp(2), dp(6), dp(2))
                    setOnClickListener {
                        val next = org.json.JSONArray()
                        for (k in 0 until arr.length()) if (k != delIdx) next.put(arr.get(k))
                        sp.edit().putString("scenes_json", next.toString()).commit()
                        Toast.makeText(this@MainActivity, "Scene '$sName' dihapus", Toast.LENGTH_SHORT).show()
                        d.dismiss(); showSceneRecallDialog()
                    }
                })
                listCol.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(5)
                })
            }
        }
        shell.addView(ScrollView(this).apply { addView(listCol) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        shell.addView(makePillBtn("TUTUP", false, mutedText) { d.dismiss() },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34)).apply { topMargin = dp(8) })
        d.setContentView(shell)
        d.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.92f).toInt(), android.view.WindowManager.LayoutParams.WRAP_CONTENT)
        }
        d.show()
    }

    private fun formatCueTime(sec: Double): String {
        val total = sec.toInt().coerceAtLeast(0)
        val m = total / 60
        val s = total % 60
        return String.format("%02d:%02d", m, s)
    }

    private fun extractYtVideoKey(url: String): String {
        val vMatch = Regex("[?&]v=([a-zA-Z0-9_-]{6,})").find(url)
        if (vMatch != null) return "yt_${vMatch.groupValues[1]}"
        val shortMatch = Regex("youtu\\.be/([a-zA-Z0-9_-]{6,})").find(url)
        if (shortMatch != null) return "yt_${shortMatch.groupValues[1]}"
        return "global"
    }

    private fun loadCuesForKey(key: String): org.json.JSONArray {
        val sp = getSharedPreferences("gladmix_cues", Context.MODE_PRIVATE)
        val raw = sp.getString("cues_$key", "[]") ?: "[]"
        return try { org.json.JSONArray(raw) } catch (_: Throwable) { org.json.JSONArray() }
    }

    private fun saveCuesForKey(key: String, arr: org.json.JSONArray) {
        // Keep cues sorted ascending by timeSec
        val list = mutableListOf<org.json.JSONObject>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { list.add(it) }
        list.sortBy { it.optInt("sec", 0) }
        val sorted = org.json.JSONArray()
        for (o in list) sorted.put(o)
        getSharedPreferences("gladmix_cues", Context.MODE_PRIVATE)
            .edit()
            .putString("cues_$key", sorted.toString())
            .commit()
    }

    private fun updateCueButtonUi() {
        cueBtnRef?.apply {
            text = if (autoCueEnabled) "CUE ●" else "CUE"
            setTextColor(if (autoCueEnabled) emeraldColor else accentColor)
            background = cardBg(if (autoCueEnabled) Color.parseColor("#18322b") else slotBg, if (autoCueEnabled) emeraldColor else borderColor, 7, 1)
        }
    }

    private fun applyQuickCuePreset(presetId: String) {
        val ch0 = engine.channels[0]
        val fx = engine.channels[2]
        when (presetId) {
            "dry" -> {
                ch0.reverbEnabled = false; fx.reverbEnabled = false
                ch0.delayEnabled = false; fx.delayEnabled = false
                ch0.harmonyEnabled = false; fx.harmonyEnabled = false
            }
            "crystal_air" -> {
                engine.reverbMode = 3 // CRYSTAL AIR
                engine.reverbMix = 0.42f
                ch0.reverbEnabled = true; fx.reverbEnabled = true
                if (fx.reverbSend < 0.25f) fx.reverbSend = 0.55f
                ch0.delayEnabled = false; fx.delayEnabled = false
                ch0.harmonyEnabled = false; fx.harmonyEnabled = false
            }
            "rev_hrm" -> {
                engine.reverbMode = 3 // CRYSTAL AIR
                engine.reverbMix = 0.46f
                engine.harmonyMix = 0.40f
                ch0.reverbEnabled = true; fx.reverbEnabled = true
                ch0.harmonyEnabled = true; fx.harmonyEnabled = true
                if (fx.reverbSend < 0.25f) fx.reverbSend = 0.58f
                if (fx.harmonySend < 0.25f) fx.harmonySend = 0.62f
            }
            "delay_wide" -> {
                engine.echoDelayMs = 340
                engine.echoMix = 0.36f
                ch0.delayEnabled = true; fx.delayEnabled = true
                if (fx.echoSend < 0.25f) fx.echoSend = 0.52f
                ch0.reverbEnabled = true; fx.reverbEnabled = true
            }
            "hall_live" -> {
                engine.reverbMode = 1 // HALL
                engine.reverbMix = 0.50f
                ch0.reverbEnabled = true; fx.reverbEnabled = true
                if (fx.reverbSend < 0.3f) fx.reverbSend = 0.65f
                ch0.delayEnabled = true; fx.delayEnabled = true
                engine.echoMix = 0.24f
            }
        }
        saveMixerState(false)
        refreshAll()
    }

    private fun applyCueTarget(cueObj: org.json.JSONObject) {
        val type = cueObj.optString("type", "quick")
        val targetId = cueObj.optString("targetId", "dry")
        if (type == "scene") {
            val sp = getSharedPreferences("gladmix_scenes", Context.MODE_PRIVATE)
            val arr = try { org.json.JSONArray(sp.getString("scenes_json", "[]")) } catch (_: Throwable) { org.json.JSONArray() }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("name") == targetId) {
                    val ch0 = engine.channels[0]
                    val ch1 = engine.channels[1]
                    val fx = engine.channels[2]
                    ch0.gain = o.optDouble("vGain", ch0.gain.toDouble()).toFloat().coerceIn(0f, 1.5f)
                    ch0.inputGainDb = o.optDouble("vInDb", ch0.inputGainDb.toDouble()).toFloat()
                    ch0.muted = o.optBoolean("vMute", ch0.muted)
                    ch0.hpfEnabled = o.optBoolean("vHpfEn", ch0.hpfEnabled)
                    ch0.hpfFreq = o.optDouble("vHpfHz", ch0.hpfFreq.toDouble()).toFloat().coerceIn(40f, 220f)
                    ch0.gateEnabled = o.optBoolean("vGateEn", ch0.gateEnabled)
                    ch0.compEnabled = o.optBoolean("vCompEn", ch0.compEnabled)
                    ch0.deEsserEnabled = o.optBoolean("vDeEssEn", ch0.deEsserEnabled)
                    ch0.clarityEnabled = o.optBoolean("vClarityEn", ch0.clarityEnabled)
                    ch0.dynEqEnabled = o.optBoolean("vDynEqEn", ch0.dynEqEnabled)
                    ch0.eqEnabled = o.optBoolean("vEqEn", ch0.eqEnabled)
                    ch0.setEqArrays(
                        jsonToFloatArray(o.optJSONArray("vEqG"), ch0.getEqGains()),
                        jsonToFloatArray(o.optJSONArray("vEqF"), ch0.getEqFreqs()),
                        jsonToFloatArray(o.optJSONArray("vEqQ"), ch0.getEqQs())
                    )
                    ch0.reverbEnabled = o.optBoolean("vRevEn", ch0.reverbEnabled)
                    ch0.reverbSend = o.optDouble("vRevSend", ch0.reverbSend.toDouble()).toFloat().coerceIn(0f, 1f)
                    ch0.delayEnabled = o.optBoolean("vDlyEn", ch0.delayEnabled)
                    ch0.echoSend = o.optDouble("vDlySend", ch0.echoSend.toDouble()).toFloat().coerceIn(0f, 1f)
                    ch0.harmonyEnabled = o.optBoolean("vHrmEn", ch0.harmonyEnabled)
                    ch0.harmonySend = o.optDouble("vHrmSend", ch0.harmonySend.toDouble()).toFloat().coerceIn(0f, 1f)
                    ch1.gain = o.optDouble("mGain", ch1.gain.toDouble()).toFloat().coerceIn(0f, 1.5f)
                    ch1.muted = o.optBoolean("mMute", ch1.muted)
                    ch1.eqEnabled = o.optBoolean("mEqEn", ch1.eqEnabled)
                    ch1.setEqArrays(
                        jsonToFloatArray(o.optJSONArray("mEqG"), ch1.getEqGains()),
                        jsonToFloatArray(o.optJSONArray("mEqF"), ch1.getEqFreqs()),
                        jsonToFloatArray(o.optJSONArray("mEqQ"), ch1.getEqQs())
                    )
                    fx.gain = o.optDouble("fxGain", fx.gain.toDouble()).toFloat().coerceIn(0f, 1.5f)
                    fx.muted = o.optBoolean("fxMute", fx.muted)
                    fx.reverbEnabled = o.optBoolean("fxRevEn", fx.reverbEnabled)
                    fx.reverbSend = o.optDouble("fxRevSend", fx.reverbSend.toDouble()).toFloat().coerceIn(0f, 1f)
                    fx.delayEnabled = o.optBoolean("fxDlyEn", fx.delayEnabled)
                    fx.echoSend = o.optDouble("fxDlySend", fx.echoSend.toDouble()).toFloat().coerceIn(0f, 1f)
                    fx.harmonyEnabled = o.optBoolean("fxHrmEn", fx.harmonyEnabled)
                    fx.harmonySend = o.optDouble("fxHrmSend", fx.harmonySend.toDouble()).toFloat().coerceIn(0f, 1f)
                    fx.pingPongEnabled = o.optBoolean("fxPpEn", fx.pingPongEnabled)
                    fx.chorusEnabled = o.optBoolean("fxChoEn", fx.chorusEnabled)
                    fx.widenerEnabled = o.optBoolean("fxWidEn", fx.widenerEnabled)
                    engine.masterGainL = o.optDouble("mL", engine.masterGainL.toDouble()).toFloat().coerceIn(0f, 1.5f)
                    engine.masterGainR = o.optDouble("mR", engine.masterGainR.toDouble()).toFloat().coerceIn(0f, 1.5f)
                    engine.reverbMix = o.optDouble("revMix", engine.reverbMix.toDouble()).toFloat().coerceIn(0f, 1f)
                    engine.reverbMode = o.optInt("revMode", engine.reverbMode).coerceIn(0, VocalReverb.MODE_LABELS.lastIndex)
                    engine.echoMix = o.optDouble("dlyMix", engine.echoMix.toDouble()).toFloat().coerceIn(0f, 1f)
                    engine.echoDelayMs = o.optInt("dlyMs", engine.echoDelayMs).coerceIn(60, 600)
                    engine.harmonyMix = o.optDouble("hrmMix", engine.harmonyMix.toDouble()).toFloat().coerceIn(0f, 1f)
                    engine.harmonyMode = o.optInt("hrmMode", engine.harmonyMode).coerceIn(0, VocalHarmony.MODE_LABELS.lastIndex)
                    engine.harmonyKeyRoot = o.optInt("hrmKey", engine.harmonyKeyRoot).coerceIn(-1, 11)
                    engine.autoDuckEnabled = o.optBoolean("duckEn", engine.autoDuckEnabled)
                    engine.autoDuckDepthDb = o.optDouble("duckDb", engine.autoDuckDepthDb.toDouble()).toFloat().coerceIn(3f, 9f)
                    applyMusicSystemEq(ch1)
                    buildMusicEqRow()
                    pushYoutubeVolume(engine.getEffectiveYoutubeVolumePercent())
                    saveMixerState(false)
                    refreshAll()
                    return
                }
            }
        }
        applyQuickCuePreset(targetId)
    }

    private fun checkAndFireAutoCue(currentSec: Double) {
        if (!autoCueEnabled || !ytVideoPlaying) return
        // Reset firing tracker when user seeks backward
        if (lastCueCheckSec >= 0.0 && currentSec + 1.5 < lastCueCheckSec) {
            lastFiredCueSec = -1
            lastFiredCueKey = ""
        }
        lastCueCheckSec = currentSec
        val cues = loadCuesForKey(ytVideoKey)
        if (cues.length() == 0) return

        var activeCue: org.json.JSONObject? = null
        var activeSec = -1
        for (i in 0 until cues.length()) {
            val o = cues.optJSONObject(i) ?: continue
            val s = o.optInt("sec", 0)
            if (currentSec.toInt() >= s && s >= activeSec) {
                activeSec = s
                activeCue = o
            }
        }
        if (activeCue != null && (activeSec != lastFiredCueSec || ytVideoKey != lastFiredCueKey)) {
            lastFiredCueSec = activeSec
            lastFiredCueKey = ytVideoKey
            applyCueTarget(activeCue)
            val lbl = activeCue.optString("label", "Cue")
            cueRefreshListFn?.invoke()
            Toast.makeText(this, "CUE ${formatCueTime(activeSec.toDouble())} → $lbl", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showCueEffectPicker(onPicked: (type: String, targetId: String, label: String) -> Unit) {
        val options = mutableListOf<Triple<String, String, String>>(
            Triple("quick", "dry", "Kering / Mic Only"),
            Triple("quick", "crystal_air", "CRYSTAL AIR (Reverb Terang)"),
            Triple("quick", "rev_hrm", "CRYSTAL AIR + Harmony"),
            Triple("quick", "delay_wide", "Delay Lebar + Reverb"),
            Triple("quick", "hall_live", "Hall Live Stage")
        )
        val sp = getSharedPreferences("gladmix_scenes", Context.MODE_PRIVATE)
        val arr = try { org.json.JSONArray(sp.getString("scenes_json", "[]")) } catch (_: Throwable) { org.json.JSONArray() }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val sName = o.optString("name", "Scene ${i + 1}")
            options.add(Triple("scene", sName, "Scene: $sName"))
        }
        val labels = options.map { it.third }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Pilih Efek / Scene")
            .setItems(labels) { _, which ->
                val p = options[which]
                onPicked(p.first, p.second, p.third)
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showAutoCueDialog() {
        val dialog = android.app.Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.setCanceledOnTouchOutside(true)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(Color.parseColor("#141923"), borderColor, 14, 1)
            setPadding(dp(12), dp(10), dp(12), dp(12))
        }

        // Header row: title + live timer + ON/OFF switch + close
        val hdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        val titleTv = TextView(this).apply {
            text = "AUTO-CUE TIMELINE"
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
        }
        val timerTv = TextView(this).apply {
            text = "${formatCueTime(ytCurrentTimeSec)} / ${formatCueTime(ytDurationSec)}"
            textSize = 10f
            typeface = Typeface.MONOSPACE
            setTextColor(amberColor)
            background = cardBg(Color.parseColor("#241e14"), amberColor, 8, 1)
            setPadding(dp(8), dp(2), dp(8), dp(2))
        }
        cueTimerTvRef = timerTv
        val toggleBtn = makePillBtn(if (autoCueEnabled) "ON" else "OFF", autoCueEnabled, if (autoCueEnabled) emeraldColor else mutedText) {
            autoCueEnabled = !autoCueEnabled
            updateCueButtonUi()
            lastFiredCueSec = -1
            dialog.dismiss()
            showAutoCueDialog()
        }.apply {
            textSize = 8.5f
            setPadding(dp(10), dp(2), dp(10), dp(2))
        }
        val closeTv = TextView(this).apply {
            text = "✕"
            textSize = 14f
            setTextColor(mutedText)
            setPadding(dp(8), dp(2), dp(4), dp(2))
            setOnClickListener { dialog.dismiss() }
        }
        hdr.addView(titleTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        hdr.addView(timerTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(6) })
        hdr.addView(toggleBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(26)).apply { rightMargin = dp(4) })
        hdr.addView(closeTv)
        root.addView(hdr)

        // Key indicator (per-video YouTube)
        val keyInfo = TextView(this).apply {
            text = if (ytVideoKey == "global") "Mode: Global (buka video lagu agar tersimpan per lagu)" else "Tersimpan khusus untuk video ini ($ytVideoKey)"
            textSize = 8.5f
            setTextColor(mutedText)
            setPadding(0, 0, 0, dp(6))
        }
        root.addView(keyInfo)

        // Scrollable cue list
        val listScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listScroll.addView(listCol)
        root.addView(listScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(165)).apply { bottomMargin = dp(8) })

        fun rebuildList() {
            listCol.removeAllViews()
            val arr = loadCuesForKey(ytVideoKey)
            if (arr.length() == 0) {
                val empty = TextView(this).apply {
                    text = "Belum ada cue. Putar lagu lalu ketuk + Tangkap Detik."
                    textSize = 9.5f
                    setTextColor(mutedText)
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(28), dp(8), dp(28))
                }
                listCol.addView(empty)
                return
            }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val sec = o.optInt("sec", 0)
                val lbl = o.optString("label", "Efek")
                val isActive = (sec == lastFiredCueSec && autoCueEnabled)
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = cardBg(if (isActive) Color.parseColor("#18322b") else slotBg, if (isActive) emeraldColor else borderColor, 8, 1)
                    setPadding(dp(10), dp(7), dp(8), dp(7))
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(5) }
                }
                val timeTv = TextView(this).apply {
                    text = formatCueTime(sec.toDouble())
                    textSize = 10.5f
                    typeface = Typeface.MONOSPACE
                    setTextColor(if (isActive) emeraldColor else cyanColor)
                    setPadding(0, 0, dp(10), 0)
                }
                val nameTv = TextView(this).apply {
                    text = if (isActive) "$lbl  • AKTIF" else lbl
                    textSize = 10f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (isActive) textColor else textColor)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setOnClickListener {
                        showCueEffectPicker { t, tid, newLbl ->
                            o.put("type", t); o.put("targetId", tid); o.put("label", newLbl)
                            saveCuesForKey(ytVideoKey, arr)
                            rebuildList()
                        }
                    }
                }
                val minusBtn = makePillBtn("-1", false, mutedText) {
                    o.put("sec", (sec - 1).coerceAtLeast(0))
                    saveCuesForKey(ytVideoKey, arr)
                    rebuildList()
                }.apply { textSize = 8f; setPadding(dp(6), dp(1), dp(6), dp(1)) }
                val plusBtn = makePillBtn("+1", false, mutedText) {
                    o.put("sec", sec + 1)
                    saveCuesForKey(ytVideoKey, arr)
                    rebuildList()
                }.apply { textSize = 8f; setPadding(dp(6), dp(1), dp(6), dp(1)) }
                val delBtn = makePillBtn("×", false, redColor) {
                    val next = org.json.JSONArray()
                    for (k in 0 until arr.length()) if (k != i) next.put(arr.get(k))
                    saveCuesForKey(ytVideoKey, next)
                    rebuildList()
                }.apply { textSize = 9f; setPadding(dp(7), dp(1), dp(7), dp(1)) }
                row.addView(timeTv)
                row.addView(nameTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(4) })
                row.addView(minusBtn, LinearLayout.LayoutParams(dp(34), dp(25)).apply { rightMargin = dp(3) })
                row.addView(plusBtn, LinearLayout.LayoutParams(dp(34), dp(25)).apply { rightMargin = dp(3) })
                row.addView(delBtn, LinearLayout.LayoutParams(dp(30), dp(25)))
                listCol.addView(row)
            }
        }
        cueRefreshListFn = { rebuildList() }
        rebuildList()

        // Bottom actions: + Tangkap Detik (mm:ss) | Reset
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val captureBtn = makePillBtn("+ Tangkap Detik (${formatCueTime(ytCurrentTimeSec)})", true, cyanColor) {
            val capturedSec = ytCurrentTimeSec.toInt().coerceAtLeast(0)
            showCueEffectPicker { t, tid, lbl ->
                val arr = loadCuesForKey(ytVideoKey)
                val obj = org.json.JSONObject().apply {
                    put("sec", capturedSec)
                    put("type", t)
                    put("targetId", tid)
                    put("label", lbl)
                }
                arr.put(obj)
                saveCuesForKey(ytVideoKey, arr)
                rebuildList()
                Toast.makeText(this, "Cue ${formatCueTime(capturedSec.toDouble())} → $lbl disimpan!", Toast.LENGTH_SHORT).show()
            }
        }.apply { textSize = 9.5f }
        cueCaptureBtnRef = captureBtn
        val resetBtn = makePillBtn("Reset", false, mutedText) {
            saveCuesForKey(ytVideoKey, org.json.JSONArray())
            lastFiredCueSec = -1
            rebuildList()
            Toast.makeText(this, "Semua cue video ini dihapus", Toast.LENGTH_SHORT).show()
        }.apply { textSize = 9f }
        actions.addView(captureBtn, LinearLayout.LayoutParams(0, dp(36), 1f).apply { rightMargin = dp(6) })
        actions.addView(resetBtn, LinearLayout.LayoutParams(dp(68), dp(36)))
        root.addView(actions)

        dialog.setContentView(root)
        dialog.setOnDismissListener {
            cueTimerTvRef = null
            cueCaptureBtnRef = null
            cueRefreshListFn = null
        }
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setDimAmount(0.0f) // Keep YouTube video bright, visible, and playing above!
            setLayout(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    private fun updateAutoFxButtonUi() {
        autoFxBtnRef?.let { btn ->
            val lbl = if (autoFxEnabled) {
                if (autoFxMutedByPause) "AUTO-FX: DRY" else "AUTO-FX: ON"
            } else {
                "AUTO-FX: OFF"
            }
            styleSettingToggle(btn, lbl, autoFxEnabled, if (autoFxMutedByPause && autoFxEnabled) amberColor else emeraldColor)
        }
    }

    private fun restoreAutoFxSnapshot(showToast: Boolean) {
        if (!autoFxMutedByPause) return
        val ch0 = engine.channels[0]
        val fx = engine.channels[2]
        ch0.reverbEnabled = autoFxSnap[0]
        fx.reverbEnabled = autoFxSnap[1]
        ch0.delayEnabled = autoFxSnap[2]
        fx.delayEnabled = autoFxSnap[3]
        ch0.harmonyEnabled = autoFxSnap[4]
        fx.harmonyEnabled = autoFxSnap[5]
        fx.pingPongEnabled = autoFxSnap[6]
        autoFxMutedByPause = false
        updateAutoFxButtonUi()
        buildFxTab()
        if (showToast) Toast.makeText(this, "AUTO-FX: Efek vokal aktif kembali", Toast.LENGTH_SHORT).show()
    }

    private fun toggleAutoFx() {
        autoFxEnabled = !autoFxEnabled
        getSharedPreferences("gladmix_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("cfg_autoFxEnabled", autoFxEnabled)
            .apply()
        if (!autoFxEnabled && autoFxMutedByPause) {
            restoreAutoFxSnapshot(showToast = false)
        } else if (autoFxEnabled) {
            lastYtPlayingTrueMs = if (ytVideoPlaying) System.currentTimeMillis() else 0L
        }
        updateAutoFxButtonUi()
        val msg = if (autoFxEnabled) "AUTO-FX aktif: Reverb/Delay/Harmony otomatis mati saat pause" else "AUTO-FX dimatikan"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun updateAutoFxState(isPlaying: Boolean) {
        val now = System.currentTimeMillis()
        if (isPlaying) {
            lastYtPlayingTrueMs = now
            if (autoFxEnabled && autoFxMutedByPause) {
                restoreAutoFxSnapshot(showToast = true)
            }
            return
        }
        if (!autoFxEnabled || autoFxMutedByPause) return
        // Wait 1.2s debounce so brief YouTube buffering never flickers vocal effects
        if (now - lastYtPlayingTrueMs < 1200L) return

        val ch0 = engine.channels[0]
        val fx = engine.channels[2]
        val anyOn = ch0.reverbEnabled || fx.reverbEnabled ||
            ch0.delayEnabled || fx.delayEnabled ||
            ch0.harmonyEnabled || fx.harmonyEnabled ||
            fx.pingPongEnabled
        if (!anyOn) return

        autoFxSnap[0] = ch0.reverbEnabled
        autoFxSnap[1] = fx.reverbEnabled
        autoFxSnap[2] = ch0.delayEnabled
        autoFxSnap[3] = fx.delayEnabled
        autoFxSnap[4] = ch0.harmonyEnabled
        autoFxSnap[5] = fx.harmonyEnabled
        autoFxSnap[6] = fx.pingPongEnabled

        ch0.reverbEnabled = false; fx.reverbEnabled = false
        ch0.delayEnabled = false; fx.delayEnabled = false
        ch0.harmonyEnabled = false; fx.harmonyEnabled = false
        fx.pingPongEnabled = false

        autoFxMutedByPause = true
        updateAutoFxButtonUi()
        buildFxTab()
        Toast.makeText(this, "AUTO-FX: Vokal kering (musik berhenti)", Toast.LENGTH_SHORT).show()
    }

    private data class StageTheme(
        val name: String,
        val bg: Int,
        val panel: Int,
        val border: Int,
        val vocal: Int,
        val music: Int,
        val accent: Int
    )

    private fun stageThemes(): List<StageTheme> = listOf(
        StageTheme("MIDNIGHT STUDIO", Color.parseColor("#0d1117"), Color.parseColor("#cc141923"), Color.parseColor("#242d3d"), Color.parseColor("#5b9ec4"), Color.parseColor("#4a8b7a"), Color.parseColor("#b08e57")),
        StageTheme("SAKURA PINK", Color.parseColor("#24101c"), Color.parseColor("#cc2c1422"), Color.parseColor("#5b2944"), Color.parseColor("#ff6ea8"), Color.parseColor("#ffa8cb"), Color.parseColor("#f9a8d4")),
        StageTheme("LAVENDER DREAM", Color.parseColor("#141221"), Color.parseColor("#cc1d1930"), Color.parseColor("#3c335e"), Color.parseColor("#b99cf0"), Color.parseColor("#89c4f4"), Color.parseColor("#c4b5fd")),
        StageTheme("BURGUNDY", Color.parseColor("#1f0b12"), Color.parseColor("#cc2b1019"), Color.parseColor("#542231"), Color.parseColor("#c23b5a"), Color.parseColor("#d48b94"), Color.parseColor("#d4a373"))
    )

    private fun applyStageBgPhoto() {
        val img = stageBgImgRef ?: return
        val dim = stageDimOverlayRef ?: return
        val f = if (stageBgPath.isNotBlank()) java.io.File(stageBgPath) else null
        if (f != null && f.exists()) {
            try {
                val bmp = android.graphics.BitmapFactory.decodeFile(f.absolutePath)
                img.setImageBitmap(bmp)
                img.visibility = View.VISIBLE
            } catch (_: Throwable) {
                img.setImageDrawable(null)
                img.visibility = View.GONE
            }
        } else {
            img.setImageDrawable(null)
            img.visibility = View.GONE
        }
        val alphaInt = ((stageBgDimPct.coerceIn(30, 85) / 100f) * 255).toInt().coerceIn(76, 220)
        val t = stageThemes()[stageThemeIdx.coerceIn(0, 3)]
        dim.setBackgroundColor(Color.argb(alphaInt, Color.red(t.bg), Color.green(t.bg), Color.blue(t.bg)))
    }

    private fun showStageBgDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(8))
        }
        val dimTv = TextView(this).apply {
            text = "Tingkat Gelap Overlay: $stageBgDimPct%"
            textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(textColor)
        }
        val seek = SeekBar(this).apply {
            max = 55 // 30..85
            progress = (stageBgDimPct - 30).coerceIn(0, 55)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    stageBgDimPct = 30 + p
                    dimTv.text = "Tingkat Gelap Overlay: $stageBgDimPct%"
                    applyStageBgPhoto()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    getSharedPreferences("gladmix_prefs", Context.MODE_PRIVATE)
                        .edit().putInt("cfg_stageBgDim", stageBgDimPct).apply()
                }
            })
        }
        box.addView(dimTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(4) })
        box.addView(seek, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(makePillBtn("PILIH FOTO", true, cyanColor) {
            try {
                val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                }
                startActivityForResult(i, 305)
            } catch (_: Throwable) {
                Toast.makeText(this, "Tidak bisa membuka galeri", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(0, dp(36), 1f).apply { rightMargin = dp(6) })
        row.addView(makePillBtn("RESET BG", false, redColor) {
            stageBgPath = ""
            getSharedPreferences("gladmix_prefs", Context.MODE_PRIVATE)
                .edit().putString("cfg_stageBgPath", "").apply()
            applyStageBgPhoto()
            Toast.makeText(this, "Background dikembalikan ke default", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(0, dp(36), 1f))
        box.addView(row)

        AlertDialog.Builder(this)
            .setTitle("BACKGROUND FOTO")
            .setView(box)
            .setPositiveButton("Selesai", null)
            .show()
    }

    private fun showStageNameDialog(onUpdated: () -> Unit) {
        val et = EditText(this).apply {
            setText(if (stageNameText == "STAGE") "" else stageNameText)
            hint = "Misal: RANI / SYIFA / CASP_"
            isSingleLine = true
        }
        AlertDialog.Builder(this)
            .setTitle("Ubah Nama Header Stage")
            .setView(et)
            .setPositiveButton("Simpan") { _, _ ->
                val n = et.text?.toString()?.trim()?.uppercase().orEmpty().ifBlank { "STAGE" }.take(14)
                stageNameText = n
                getSharedPreferences("gladmix_prefs", Context.MODE_PRIVATE)
                    .edit().putString("cfg_stageName", n).apply()
                onUpdated()
            }
            .setNeutralButton("Reset") { _, _ ->
                stageNameText = "STAGE"
                getSharedPreferences("gladmix_prefs", Context.MODE_PRIVATE)
                    .edit().putString("cfg_stageName", "STAGE").apply()
                onUpdated()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showStageModeDialog() {
        stageDialogRef?.dismiss()
        val themes = stageThemes()
        val t = themes[stageThemeIdx.coerceIn(0, themes.lastIndex)]

        val dialog = android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        stageDialogRef = dialog

        val frame = FrameLayout(this).apply { setBackgroundColor(t.bg) }
        val bgImg = android.widget.ImageView(this).apply {
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
        }
        stageBgImgRef = bgImg
        val dimOverlay = View(this)
        stageDimOverlayRef = dimOverlay
        frame.addView(bgImg, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        frame.addView(dimOverlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        applyStageBgPhoto()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(14), dp(12), dp(14))
        }
        frame.addView(root, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // Top Bar
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnClickListener {
                showStageNameDialog { dialog.dismiss(); showStageModeDialog() }
            }
        }
        val titleTv = TextView(this).apply {
            text = "GLADMIX • $stageNameText"
            textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
        }
        val liveTv = TextView(this).apply {
            text = if (engine.isRunning) "● LIVE • 48 kHz" else "● STANDBY"
            textSize = 9.5f; typeface = Typeface.MONOSPACE
            setTextColor(if (engine.isRunning) t.music else mutedText)
        }
        stageLiveDotTvRef = liveTv
        titleCol.addView(titleTv); titleCol.addView(liveTv)
        top.addView(titleCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        fun topChip(lbl: String, col: Int, onClick: () -> Unit): TextView = TextView(this).apply {
            text = lbl; textSize = 9f; typeface = Typeface.DEFAULT_BOLD; setTextColor(col)
            background = cardBg(t.panel, col, 12, 1)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener { onClick() }
        }
        top.addView(topChip("THEME", t.vocal) {
            val names = themes.map { it.name }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("Pilih Theme Stage Mode")
                .setSingleChoiceItems(names, stageThemeIdx) { d, which ->
                    stageThemeIdx = which
                    getSharedPreferences("gladmix_prefs", Context.MODE_PRIVATE)
                        .edit().putInt("cfg_stageThemeIdx", which).apply()
                    d.dismiss()
                    dialog.dismiss()
                    showStageModeDialog()
                }
                .setNegativeButton("Batal", null)
                .show()
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(5) })
        top.addView(topChip("BG", t.accent) { showStageBgDialog() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(5) })
        top.addView(topChip("EXIT", redColor) { dialog.dismiss() })
        root.addView(top, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        // Status Banner (Cue + AUTO-FX + LOCK)
        val banner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(t.panel, t.music, 12, 1)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val statusTv = TextView(this).apply {
            text = if (autoCueEnabled) "AUTO-CUE: ON • ${formatCueTime(ytCurrentTimeSec)}" else "MODE PANGGUNG • Ketuk nama di atas untuk ubah"
            textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        }
        stageStatusTvRef = statusTv
        banner.addView(statusTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        val bRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val bAutoFx = makePillBtn(if (autoFxEnabled) "AUTO-FX: ON" else "AUTO-FX: OFF", autoFxEnabled, t.music) {
            toggleAutoFx(); dialog.dismiss(); showStageModeDialog()
        }.apply { textSize = 9.5f }
        val bLock = makePillBtn(if (faderLocked) "LOCKED" else "LOCK", faderLocked, t.accent) {
            faderLocked = !faderLocked
            getSharedPreferences("gladmix_prefs", Context.MODE_PRIVATE).edit().putBoolean("cfg_faderLocked", faderLocked).apply()
            updateFaderLockUi(); buildMixerStrips()
            dialog.dismiss(); showStageModeDialog()
        }.apply { textSize = 9.5f }
        bRow.addView(bAutoFx, LinearLayout.LayoutParams(0, dp(34), 1f).apply { rightMargin = dp(8) })
        bRow.addView(bLock, LinearLayout.LayoutParams(0, dp(34), 1f))
        banner.addView(bRow)
        root.addView(banner, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        // Two oversized faders side-by-side (VOCAL | MUSIC ST)
        val fRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun buildBigFaderCard(chIdx: Int, title: String, col: Int, isMusic: Boolean): LinearLayout {
            val ch = engine.channels[chIdx]
            val c = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = cardBg(t.panel, t.border, 14, 1)
                setPadding(dp(12), dp(12), dp(12), dp(12))
            }
            val dbTv = TextView(this).apply {
                text = formatDb(ch.gain); textSize = 20f; typeface = Typeface.DEFAULT_BOLD; setTextColor(col)
            }
            c.addView(TextView(this).apply { text = title; textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(col) })
            c.addView(dbTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

            val inner = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            val fader = VerticalFaderView(this, 0f, 160f, ch.gain * 100f, col, { v -> formatDb(v / 100f) }) { v, _ ->
                ch.gain = v / 100f
                dbTv.text = formatDb(ch.gain)
                if (isMusic) pushYoutubeVolume(engine.getEffectiveYoutubeVolumePercent())
            }.apply {
                isLocked = faderLocked
                onLockedTap = { notifyFaderLocked() }
            }
            val meter = VerticalMeterView(this)
            if (isMusic) stageMusicMeterRef = meter else stageVocalMeterRef = meter
            inner.addView(fader, LinearLayout.LayoutParams(dp(72), 0).apply { height = LinearLayout.LayoutParams.MATCH_PARENT })
            inner.addView(meter, LinearLayout.LayoutParams(dp(16), LinearLayout.LayoutParams.MATCH_PARENT).apply { leftMargin = dp(12) })
            c.addView(inner, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            return c
        }
        fRow.addView(buildBigFaderCard(0, "VOCAL", t.vocal, false), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { rightMargin = dp(6) })
        fRow.addView(buildBigFaderCard(1, "MUSIC ST", t.music, true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { leftMargin = dp(6) })
        root.addView(fRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { bottomMargin = dp(10) })

        // 2x2 Oversized One-Hand Performance Pads
        val ch0 = engine.channels[0]
        val fx = engine.channels[2]
        fun padBtn(lbl: String, active: Boolean, col: Int, onClick: () -> Unit): TextView = TextView(this).apply {
            text = lbl; textSize = 12f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setTextColor(if (active) Color.WHITE else col)
            background = cardBg(if (active) Color.argb(190, Color.red(col) / 3, Color.green(col) / 3, Color.blue(col) / 3) else t.panel, col, 12, if (active) 2 else 1)
            setOnClickListener { onClick() }
        }
        val p1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val isDryNow = !ch0.reverbEnabled && !fx.reverbEnabled && !ch0.delayEnabled && !fx.delayEnabled && !ch0.harmonyEnabled && !fx.harmonyEnabled
        p1.addView(padBtn("DRY / TALK", isDryNow, mutedText) {
            ch0.reverbEnabled = false; fx.reverbEnabled = false
            ch0.delayEnabled = false; fx.delayEnabled = false
            ch0.harmonyEnabled = false; fx.harmonyEnabled = false
            saveMixerState(false); buildFxTab(); dialog.dismiss(); showStageModeDialog()
        }, LinearLayout.LayoutParams(0, dp(58), 1f).apply { rightMargin = dp(6) })
        val airOn = ch0.reverbEnabled && fx.reverbEnabled && engine.reverbMode == 3
        p1.addView(padBtn("CRYSTAL AIR", airOn, t.vocal) {
            val next = !airOn
            engine.reverbMode = 3
            ch0.reverbEnabled = next; fx.reverbEnabled = next
            if (next && fx.reverbSend < 0.25f) fx.reverbSend = 0.55f
            saveMixerState(false); buildFxTab(); dialog.dismiss(); showStageModeDialog()
        }, LinearLayout.LayoutParams(0, dp(58), 1f).apply { leftMargin = dp(6) })
        root.addView(p1, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        val p2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val hrmOn = ch0.harmonyEnabled && fx.harmonyEnabled
        p2.addView(padBtn("HARMONY", hrmOn, indigoColor) {
            val next = !hrmOn
            ch0.harmonyEnabled = next; fx.harmonyEnabled = next
            if (next) ensureHarmonyAudible()
            saveMixerState(false); buildFxTab(); dialog.dismiss(); showStageModeDialog()
        }, LinearLayout.LayoutParams(0, dp(58), 1f).apply { rightMargin = dp(6) })
        p2.addView(padBtn(if (autoCueEnabled) "CUE ●" else "CUE", autoCueEnabled, t.accent) {
            showAutoCueDialog()
        }, LinearLayout.LayoutParams(0, dp(58), 1f).apply { leftMargin = dp(6) })
        root.addView(p2)

        dialog.setContentView(frame)
        dialog.setOnDismissListener {
            stageVocalMeterRef = null
            stageMusicMeterRef = null
            stageStatusTvRef = null
            stageLiveDotTvRef = null
            stageBgImgRef = null
            stageDimOverlayRef = null
            stageDialogRef = null
        }
        dialog.show()
    }

    private fun showExitDialog() {
        AlertDialog.Builder(this)
            .setTitle("Tutup GLADMIX?")
            .setMessage("Pilih CLOSE untuk keluar, STAY untuk tetap di mixer, atau SAVE untuk menyimpan pengaturan terlebih dahulu.")
            .setPositiveButton("CLOSE") { _, _ ->
                if (engine.isRunning) {
                    engine.stop()
                    stopService(android.content.Intent(this, MixerService::class.java))
                }
                finish()
            }
            .setNegativeButton("STAY") { dialog, _ -> dialog.dismiss() }
            .setNeutralButton("SAVE") { _, _ ->
                saveMixerState(showToast = true)
            }
            .setCancelable(true)
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        showExitDialog()
    }
}
