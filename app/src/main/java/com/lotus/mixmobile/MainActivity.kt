package com.lotus.mixmobile

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.LinearGradient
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
import android.speech.tts.TextToSpeech
import java.util.Locale
import android.media.audiofx.Visualizer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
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

    private lateinit var splashOverlay: LinearLayout
    private lateinit var splashEmblem: ImageView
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
    private lateinit var presetListContainer: LinearLayout
    private lateinit var deviceSummary: TextView

    // YouTube source
    private lateinit var ytInput: EditText
    private lateinit var ytWebView: WebView
    private lateinit var ytVolPill: TextView
    private lateinit var musicEqRow: LinearLayout
    private var ytIframeLoaded = false
    private var lastSentYtVolume = -1
    private var activeMusicEq = "FLAT"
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
    private var startupTts: TextToSpeech? = null
    @Volatile private var rawMusicPeak = 0f
    private var smoothMusicLevel = 0f
    private var musicVizActive = false
    private var fallbackPhase = 0f
    private var vocalInputLabel = "INSERT"
    private var vocalInputSub = "MIC / USB IN"
    private var musicInputLabel = "INSERT"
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
        var plugins: MutableList<Pair<String, Boolean>> = mutableListOf("Noise Gate" to true, "Parametric EQ" to true, "Compressor" to true)
    )
    private val extraChannels = mutableListOf<ExtraChannel>()
    private val sendTargets = mutableMapOf(
        "0_0" to "REV", "0_1" to "DLY",
        "1_0" to "MON", "1_1" to "REV",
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
            viz.captureSize = range[0].coerceAtLeast(128)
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
                    rawMusicPeak = (rms * 1.9f + peak * 0.45f).coerceIn(0f, 1.0f)
                    if (rawMusicPeak > 0.01f) musicVizActive = true
                }
                override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {}
            }, Visualizer.getMaxCaptureRate() / 2, true, false)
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
    }

    private val meterRunnable = object : Runnable {
        override fun run() {
            ensureMusicVisualizer()
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val musicPlaying = am.isMusicActive
            val ytActive = engine.getEffectiveYoutubeVolumePercent() > 0 && !engine.channels[1].muted

            // Real RMS energy from Android Visualizer(0) when available, smooth fallback only if ROM blocks Visualizer while music plays
            val targetMusicRaw = when {
                !ytActive -> 0f
                musicVizActive && rawMusicPeak > 0.015f -> rawMusicPeak
                musicPlaying -> {
                    fallbackPhase += 0.36f
                    val beat = (kotlin.math.sin(fallbackPhase) * 0.5f + 0.5f) * 0.42f +
                        (kotlin.math.sin(fallbackPhase * 2.3f) * 0.5f + 0.5f) * 0.25f + 0.14f
                    beat.coerceIn(0f, 0.85f)
                }
                else -> 0f
            }
            val scaledMusic = (targetMusicRaw * engine.channels[1].gain).coerceIn(0f, 1.0f)
            smoothMusicLevel = if (scaledMusic > smoothMusicLevel) {
                smoothMusicLevel * 0.35f + scaledMusic * 0.65f // fast attack
            } else {
                smoothMusicLevel * 0.72f + scaledMusic * 0.28f // smooth decay
            }

            if (engine.isRunning) {
                val vocalPeak = engine.channels[0].peakLevel
                val mL = kotlin.math.max(engine.outputPeakL, smoothMusicLevel * engine.masterGainL).coerceIn(0f, 1f)
                val mR = kotlin.math.max(engine.outputPeakR, smoothMusicLevel * engine.masterGainR).coerceIn(0f, 1f)
                channelMeters.getOrNull(0)?.updateLevel(vocalPeak)
                channelMeters.getOrNull(1)?.updateLevel(smoothMusicLevel)
                channelMeters.getOrNull(2)?.updateLevel(if (!engine.channels[2].muted) vocalPeak * 0.6f * engine.channels[2].gain else 0f)
                masterMeterL?.updateLevel(mL)
                masterMeterR?.updateLevel(mR)

                val gateClosed = engine.vocalGateClosed
                gateBadge.text = if (gateClosed) "GATE: MUTE" else "GATE: OPEN"
                gateBadge.setTextColor(if (gateClosed) amberColor else emeraldColor)
                gateBadge.background = cardBg(slotBg, if (gateClosed) amberColor else emeraldColor, 6, 1)
            } else {
                // Keep MUSIC ST & MAIN OUT LED meters alive when YouTube music plays in STANDBY
                channelMeters.getOrNull(0)?.updateLevel(0f)
                channelMeters.getOrNull(1)?.updateLevel(smoothMusicLevel)
                channelMeters.getOrNull(2)?.updateLevel(0f)
                masterMeterL?.updateLevel((smoothMusicLevel * engine.masterGainL).coerceIn(0f, 1f))
                masterMeterR?.updateLevel((smoothMusicLevel * engine.masterGainR).coerceIn(0f, 1f))
                gateBadge.text = "GATE: —"
                gateBadge.setTextColor(mutedText)
                gateBadge.background = cardBg(slotBg, borderColor, 6, 1)
            }
            val ytVol = engine.getEffectiveYoutubeVolumePercent()
            if (ytVol != lastSentYtVolume) {
                pushYoutubeVolume(ytVol)
            }
            uiHandler.postDelayed(this, 50L)
        }
    }

    // GLADMIX v0.4.0 Dark Slate-Blue Palette
    private val bgColor = Color.parseColor("#151e28")
    private val surfaceColor = Color.parseColor("#1c2835")
    private val stripColor = Color.parseColor("#202e3d")
    private val stripSelectedColor = Color.parseColor("#26394d")
    private val slotBg = Color.parseColor("#16212c")
    private val borderColor = Color.parseColor("#33485c")
    private val accentColor = Color.parseColor("#5db4e8")
    private val cyanColor = Color.parseColor("#38c9e0")
    private val emeraldColor = Color.parseColor("#36c98e")
    private val amberColor = Color.parseColor("#e8a54a")
    private val indigoColor = Color.parseColor("#8a95f5")
    private val redColor = Color.parseColor("#df5858")
    private val blueColor = Color.parseColor("#4690db")
    private val textColor = Color.parseColor("#e8f1f8")
    private val mutedText = Color.parseColor("#8ea6bd")

    private val npVocal = Color.parseColor("#2a8bd4")
    private val npMusic = Color.parseColor("#1f9e8c")
    private val npFx = Color.parseColor("#6d5ce7")
    private val npMaster = Color.parseColor("#c9862a")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = AudioEngine(this)
        presetManager = PresetManager(this)
        setContentView(buildRoot())
        loadMixerState()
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
    }

    override fun onPause() {
        uiHandler.removeCallbacks(meterRunnable)
        super.onPause()
    }

    override fun onDestroy() {
        uiHandler.removeCallbacksAndMessages(null)
        engine.stop()
        try { MixerService.stop(this) } catch (_: Exception) {}
        try { ytWebView.destroy() } catch (_: Exception) {}
        releaseMusicVisualizer()
        try { startupTts?.stop(); startupTts?.shutdown() } catch (_: Throwable) {}; startupTts = null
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
        }

        // ==================== COMPACT TOPBAR ====================
        val topbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(surfaceColor)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.splash_emblem)
            scaleType = ImageView.ScaleType.CENTER_CROP
            setOnClickListener { playSplash(true) }
        }
        topbar.addView(logo, LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(8) })

        val brandCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        brandCol.addView(createBrandWordmark(16f, 0.22f, Gravity.START))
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
            textSize = 9.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(mutedText)
        }
        stRow.addView(statusText)
        brandCol.addView(stRow)
        topbar.addView(brandCol)

        gateBadge = TextView(this).apply {
            text = "GATE: —"
            textSize = 9.5f
            typeface = Typeface.MONOSPACE
            setTextColor(mutedText)
            background = cardBg(slotBg, borderColor, 6, 1)
            setPadding(dp(7), dp(4), dp(7), dp(4))
        }
        topbar.addView(gateBadge, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = dp(5)
        })
        val saveTopBtn = Button(this).apply {
            text = "SAVE"
            textSize = 9.5f
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false; minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
            setPadding(dp(9), dp(7), dp(9), dp(7))
            setTextColor(emeraldColor)
            background = cardBg(slotBg, emeraldColor, 7, 1)
            setOnClickListener { saveMixerState(showToast = true) }
        }
        topbar.addView(saveTopBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = dp(5)
        })

        engineBtn = Button(this).apply {
            text = "MULAI"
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

        // TAB 1: MIXER
        val mixerScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        mixerContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        mixerScroll.addView(mixerContainer)
        tabMixer = mixerScroll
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
        vCard.addView(makePanelTitle("CH 1 VOCAL — GAIN, NOISE GATE, EQ & COMPRESSOR", accentColor))
        vocalFxGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        vCard.addView(vocalFxGrid)
        fxCol.addView(vCard)

        val mCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 11, 1)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        mCard.addView(makePanelTitle("MASTER FX — REVERB, DELAY & HARMONY", accentColor))
        masterFxGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        mCard.addView(masterFxGrid)
        mCard.addView(makePanelTitle("MODE HARMONY VOKAL", indigoColor).apply { setPadding(0, dp(10), 0, dp(6)) })
        hrmModeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        mCard.addView(hrmModeRow)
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
        pCard.addView(makePanelTitle("PRESET VOKAL & HARMONY", accentColor))
        presetListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pCard.addView(presetListContainer)
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        actionRow.addView(makePillBtn("SIMPAN PRESET", false) { showSavePresetDialog() }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { rightMargin = dp(6) })
        actionRow.addView(makePillBtn("USB AUDIO", true) { showAudioDeviceDialog() }, LinearLayout.LayoutParams(0, dp(38), 1f))
        pCard.addView(actionRow)
        deviceSummary = TextView(this).apply {
            textSize = 10.5f
            setTextColor(mutedText)
            setPadding(dp(2), dp(8), dp(2), 0)
        }
        pCard.addView(deviceSummary)
        pCol.addView(pCard)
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
        val tabs = listOf("MIXER", "DSP / FX", "YOUTUBE", "PRESET")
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

    private fun showPluginSlotDialog(chIdx: Int, slotKey: String, currentName: String, isOn: Boolean, toggleAction: () -> Unit) {
        val opts = mutableListOf(
            if (isOn) "Bypass (Matikan) $currentName" else "Aktifkan $currentName"
        )
        val hasVisualEq = currentName.contains("EQ", ignoreCase = true)
        if (hasVisualEq) opts.add("Buka Visual Parametric EQ (Curve)")
        opts.add("Ganti Plugin di Slot Ini...")
        opts.add("Buka Pengaturan DSP / FX")
        AlertDialog.Builder(this)
            .setTitle("PLUGIN • $currentName")
            .setItems(opts.toTypedArray()) { _, which ->
                var cursor = 0
                if (which == cursor++) {
                    toggleAction()
                    buildMixerStrips()
                } else if (hasVisualEq && which == cursor++) {
                    showVisualEqDialog(chIdx)
                } else if (which == cursor++) {
                    val catalog = arrayOf("Noise Gate", "HPF 85Hz", "Parametric EQ", "De-Esser", "Compressor", "Harmony", "Reverb", "Delay/Echo", "Low Cut", "Kosong")
                    AlertDialog.Builder(this)
                        .setTitle("Pilih Plugin Baru")
                        .setItems(catalog) { _, cIdx ->
                            customPluginNames[slotKey] = catalog[cIdx]
                            buildMixerStrips()
                            if (catalog[cIdx].contains("EQ")) showVisualEqDialog(chIdx)
                        }.setNegativeButton("Batal", null).show()
                } else {
                    switchTab(1)
                }
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun showExtraPluginDialog(eIdx: Int, pIdx: Int) {
        val ec = extraChannels.getOrNull(eIdx) ?: return
        val (pName, pOn) = ec.plugins[pIdx]
        val opts = mutableListOf(if (pOn) "Bypass $pName" else "Aktifkan $pName", "Ganti Plugin di Slot Ini...")
        if (pName.contains("EQ", ignoreCase = true)) opts.add("Buka Visual Parametric EQ (Curve)")
        AlertDialog.Builder(this).setTitle("PLUGIN • $pName")
            .setItems(opts.toTypedArray()) { _, w ->
                when (w) {
                    0 -> { ec.plugins[pIdx] = pName to !pOn; buildMixerStrips() }
                    1 -> {
                        val catalog = arrayOf("Noise Gate", "HPF 85Hz", "Parametric EQ", "De-Esser", "Compressor", "Harmony", "Reverb", "Delay/Echo")
                        AlertDialog.Builder(this).setTitle("Pilih Plugin").setItems(catalog) { _, c ->
                            ec.plugins[pIdx] = catalog[c] to true; buildMixerStrips()
                        }.show()
                    }
                    else -> showVisualEqDialog(0)
                }
            }.setNegativeButton("Tutup", null).show()
    }

    private fun showSendTargetPicker(key: String) {
        val labels = arrayOf("REV — Reverb", "DLY — Delay / Echo", "HRM — Harmony", "MON — Monitor / Aux", "OFF — Nonaktif")
        val codes = arrayOf("REV", "DLY", "HRM", "MON", "OFF")
        AlertDialog.Builder(this)
            .setTitle("Pilih Tujuan FX / Send")
            .setItems(labels) { _, which ->
                sendTargets[key] = codes[which]
                buildMixerStrips()
            }
            .setNegativeButton("Batal", null)
            .show()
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

    private fun showVisualEqDialog(chIdx: Int) {
        val safeIdx = chIdx.coerceIn(0, engine.channels.size - 1)
        val ch = engine.channels[safeIdx]
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundColor(Color.parseColor("#131d28"))
        }
        val eqView = ParametricEqView(
            this,
            hpfEnabled = ch.hpfEnabled,
            lowDb = ch.eqLowDb,
            midDb = ch.eqMidDb,
            highDb = ch.eqHighDb
        ) { l, m, h ->
            ch.eqLowDb = l; ch.eqMidDb = m; ch.eqHighDb = h
            engine.syncFilters(safeIdx)
        }
        box.addView(eqView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(220)))
        val hint = TextView(this).apply {
            text = "Geser titik 1 (LOW), 2 (MID), dan 3 (HIGH) untuk membentuk kurva EQ secara langsung."
            textSize = 10.5f; setTextColor(mutedText); setPadding(0, dp(8), 0, 0)
        }
        box.addView(hint)
        AlertDialog.Builder(this)
            .setTitle("Visual Parametric EQ — ${ch.name}")
            .setView(box)
            .setNeutralButton("Reset Flat") { _, _ ->
                ch.eqLowDb = 0f; ch.eqMidDb = 0f; ch.eqHighDb = 0f
                engine.syncFilters(safeIdx)
                Toast.makeText(this, "EQ di-reset ke FLAT", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("Selesai") { _, _ -> buildMixerStrips() }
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
        AlertDialog.Builder(this)
            .setTitle("Pilih Output (MAIN L / R)")
            .setItems(labels.toTypedArray()) { _, which ->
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
            .setNegativeButton("Tutup", null)
            .show()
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
            AlertDialog.Builder(this)
                .setTitle("Pilih Input VOCAL (CH 1)")
                .setItems(labels.toTypedArray()) { _, which ->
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
                .setNegativeButton("Tutup", null)
                .show()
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
            AlertDialog.Builder(this)
                .setTitle("Pilih Input MUSIC ST (CH 2)")
                .setItems(options.map { it.first }.toTypedArray()) { _, which ->
                    val sel = options[which]
                    musicInputLabel = sel.second
                    musicInputSub = sel.third
                    buildMixerStrips()
                    if (which == 0) {
                        switchTab(2)
                    }
                }
                .setNegativeButton("Tutup", null)
                .show()
        }
    }

    private fun buildMixerStrips() {
        mixerContainer.removeAllViews()
        channelMeters.clear()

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
            val gainK = RotaryKnobView(this, "GAIN", -12f, 18f, ch.inputGainDb, true, amberColor, { v ->
                val r = v.roundToInt(); if (r > 0) "+$r" else "$r"
            }) { v, _ -> ch.inputGainDb = v }
            val panK = RotaryKnobView(this, if (idx == 1) "BAL" else "PAN", -100f, 100f, ch.pan * 100f, true, accent, { v ->
                val r = v.roundToInt(); when { r == 0 -> "C"; r < 0 -> "L${-r}"; else -> "R$r" }
            }) { v, _ -> ch.pan = v / 100f }
            kRow.addView(gainK, LinearLayout.LayoutParams(dp(52), dp(52)))
            kRow.addView(panK, LinearLayout.LayoutParams(dp(52), dp(52)))
            s1.addView(kRow)
            strip.addView(s1)

            // 2. INSERTS (Click to bypass!)
            val s2 = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(5), dp(3), dp(5), dp(4))
            }
            s2.addView(makeSecTag("PLUGIN"))
            val addSlot = { slotKey: String, defaultLbl: String, on: Boolean, col: Int, act: () -> Unit ->
                val shownLbl = customPluginNames[slotKey] ?: defaultLbl
                s2.addView(makeSlotBtn(shownLbl, on, col) {
                    showPluginSlotDialog(idx, slotKey, shownLbl, on, act)
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(24)).apply { bottomMargin = dp(2) })
            }
            when (idx) {
                0 -> {
                    addSlot("0_gate", "Noise Gate", ch.gateEnabled, emeraldColor) { ch.gateEnabled = !ch.gateEnabled }
                    addSlot("0_hpf", "HPF 85Hz", ch.hpfEnabled, accentColor) { ch.hpfEnabled = !ch.hpfEnabled; engine.syncFilters(0) }
                    addSlot("0_eq", "Parametric EQ", ch.eqEnabled, cyanColor) { ch.eqEnabled = !ch.eqEnabled }
                    addSlot("0_deess", "De-Esser", ch.deEsserEnabled, cyanColor) { ch.deEsserEnabled = !ch.deEsserEnabled }
                    addSlot("0_comp", "Compressor", ch.compEnabled, amberColor) { ch.compEnabled = !ch.compEnabled }
                    addSlot("0_hrm", "Harmony", ch.harmonyEnabled, indigoColor) { ch.harmonyEnabled = !ch.harmonyEnabled }
                }
                1 -> {
                    addSlot("1_eq", "Parametric EQ", ch.eqEnabled, emeraldColor) { ch.eqEnabled = !ch.eqEnabled }
                    addSlot("1_hpf", "Low Cut", ch.hpfEnabled, cyanColor) { ch.hpfEnabled = !ch.hpfEnabled }
                }
                else -> {
                    addSlot("2_rev", "Reverb", ch.reverbEnabled, emeraldColor) { ch.reverbEnabled = !ch.reverbEnabled }
                    addSlot("2_dly", "Delay/Echo", ch.delayEnabled, amberColor) { ch.delayEnabled = !ch.delayEnabled }
                    addSlot("2_hrm", "Harmony", ch.harmonyEnabled, indigoColor) { ch.harmonyEnabled = !ch.harmonyEnabled }
                }
            }
            strip.addView(s2)

            // 3. SENDS horizontal compact bars
            val s3 = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(5), dp(2), dp(5), dp(4))
            }
            s3.addView(makeSecTag(if (idx == 2) "FX LEVEL" else "SENDS"))
            if (idx == 2) {
                s3.addView(makeSendBar(sendTargets["2_0"] ?: "REV", (ch.reverbSend * 100).roundToInt(), { showSendTargetPicker("2_0") }) { ch.reverbSend = it / 100f }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(22)).apply { bottomMargin = dp(2) })
                s3.addView(makeSendBar(sendTargets["2_1"] ?: "DLY", (ch.echoSend * 100).roundToInt(), { showSendTargetPicker("2_1") }) { ch.echoSend = it / 100f }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(22)).apply { bottomMargin = dp(2) })
                s3.addView(makeSendBar(sendTargets["2_2"] ?: "HRM", (ch.harmonySend * 100).roundToInt(), { showSendTargetPicker("2_2") }) { ch.harmonySend = it / 100f }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(22)))
            } else {
                s3.addView(makeSendBar(sendTargets["${idx}_0"] ?: "AUX1", (ch.aux1Send * 100).roundToInt(), { showSendTargetPicker("${idx}_0") }) { ch.aux1Send = it / 100f }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(22)).apply { bottomMargin = dp(2) })
                s3.addView(makeSendBar(sendTargets["${idx}_1"] ?: "AUX2", (ch.aux2FxSend * 100).roundToInt(), { showSendTargetPicker("${idx}_1") }) { ch.aux2FxSend = it / 100f }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(22)))
            }
            strip.addView(s3)

            // Flexible spacer pushes fader, M/S, and nameplate flush to the bottom
            strip.addView(View(this), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

            // 4. FADER + VERTICAL LED METER
            val fz = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(4), dp(6), dp(4))
            }
            val fader = VerticalFaderView(this, 0f, 160f, ch.gain * 100f, accent, { v -> formatDb(v / 100f) }) { v, _ ->
                ch.gain = v / 100f
                if (idx == 1) pushYoutubeVolume(engine.getEffectiveYoutubeVolumePercent())
            }
            val meter = VerticalMeterView(this)
            channelMeters.add(meter)
            fz.addView(fader, LinearLayout.LayoutParams(dp(54), dp(176)))
            fz.addView(meter, LinearLayout.LayoutParams(dp(12), dp(164)).apply { leftMargin = dp(6) })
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

            mixerContainer.addView(strip, LinearLayout.LayoutParams(dp(122), LinearLayout.LayoutParams.MATCH_PARENT).apply { rightMargin = dp(8) })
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
            ekRow.addView(RotaryKnobView(this, "GAIN", -12f, 18f, ec.inputGainDb, true, amberColor, { v -> val r = v.roundToInt(); if (r > 0) "+$r" else "$r" }) { v, _ -> ec.inputGainDb = v }, LinearLayout.LayoutParams(dp(52), dp(52)))
            ekRow.addView(RotaryKnobView(this, "PAN", -100f, 100f, ec.pan * 100f, true, accent, { v -> val r = v.roundToInt(); when { r == 0 -> "C"; r < 0 -> "L${-r}"; else -> "R$r" } }) { v, _ -> ec.pan = v / 100f }, LinearLayout.LayoutParams(dp(52), dp(52)))
            es1.addView(ekRow)
            estrip.addView(es1)

            val es2 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(5), dp(3), dp(5), dp(4)) }
            es2.addView(makeSecTag("PLUGIN"))
            ec.plugins.forEachIndexed { pIdx, (pName, pOn) ->
                es2.addView(makeSlotBtn(pName, pOn, accent) {
                    showExtraPluginDialog(eIdx, pIdx)
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(24)).apply { bottomMargin = dp(2) })
            }
            estrip.addView(es2)

            val es3 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(5), dp(2), dp(5), dp(4)) }
            es3.addView(makeSecTag("SENDS"))
            es3.addView(makeSendBar(ec.send1Target, ec.send1Val, {
                val opts = arrayOf("REV", "DLY", "HRM", "MON", "OFF")
                AlertDialog.Builder(this@MainActivity).setTitle("Target Send 1").setItems(opts) { _, w -> ec.send1Target = opts[w]; buildMixerStrips() }.show()
            }) { ec.send1Val = it }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(22)).apply { bottomMargin = dp(2) })
            es3.addView(makeSendBar(ec.send2Target, ec.send2Val, {
                val opts = arrayOf("REV", "DLY", "HRM", "MON", "OFF")
                AlertDialog.Builder(this@MainActivity).setTitle("Target Send 2").setItems(opts) { _, w -> ec.send2Target = opts[w]; buildMixerStrips() }.show()
            }) { ec.send2Val = it }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(22)))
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
            enp.addView(TextView(this).apply { text = "TAHAN: HAPUS"; textSize = 6.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.parseColor("#e0f2fe")); gravity = Gravity.CENTER })
            estrip.addView(enp)
            mixerContainer.addView(estrip, LinearLayout.LayoutParams(dp(122), LinearLayout.LayoutParams.MATCH_PARENT).apply { rightMargin = dp(8) })
        }

        // Compact ADD CHANNEL strip
        val addStrip = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = cardBg(Color.parseColor("#162330"), Color.parseColor("#355270"), 10, 1)
            setPadding(dp(4), dp(12), dp(4), dp(12))
            setOnClickListener { showAddChannelDialog() }
        }
        addStrip.addView(TextView(this).apply { text = "+"; textSize = 26f; typeface = Typeface.DEFAULT_BOLD; setTextColor(cyanColor); gravity = Gravity.CENTER })
        addStrip.addView(TextView(this).apply { text = "ADD\nCHANNEL"; textSize = 8f; typeface = Typeface.DEFAULT_BOLD; setTextColor(mutedText); gravity = Gravity.CENTER })
        mixerContainer.addView(addStrip, LinearLayout.LayoutParams(dp(54), LinearLayout.LayoutParams.MATCH_PARENT).apply { rightMargin = dp(8) })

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
        mkRow.addView(RotaryKnobView(this, "HRM", 0f, 100f, engine.harmonyMix * 100f, false, indigoColor, { "${it.roundToInt()}%" }) { v, _ -> engine.harmonyMix = v / 100f }, LinearLayout.LayoutParams(dp(44), dp(48)))
        ms1.addView(mkRow)
        mst.addView(ms1)

        val ms2 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(5), dp(3), dp(5), dp(4)) }
        ms2.addView(makeSecTag("PROTECTION"))
        ms2.addView(makeSlotBtn("Soft Limiter", true, emeraldColor) {}, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(24)).apply { bottomMargin = dp(2) })
        ms2.addView(makeSlotBtn("HRM: ${VocalHarmony.MODE_LABELS[engine.harmonyMode.coerceIn(0, 4)]}", true, indigoColor) { switchTab(1) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(24)))
        mst.addView(ms2)

        mst.addView(View(this), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        val mfz = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(dp(4), dp(8), dp(4), dp(8))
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
        mfz.addView(mL, LinearLayout.LayoutParams(dp(11), dp(164)))
        mfz.addView(fL, LinearLayout.LayoutParams(dp(48), dp(176)).apply { leftMargin = dp(3) })
        mfz.addView(fR, LinearLayout.LayoutParams(dp(48), dp(176)).apply { rightMargin = dp(3) })
        mfz.addView(mR, LinearLayout.LayoutParams(dp(11), dp(164)))
        mst.addView(mfz)

        val mnp = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = cardBg(npMaster, npMaster, 8, 0)
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        mnp.addView(TextView(this).apply { text = "MAIN OUT"; textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); gravity = Gravity.CENTER })
        mnp.addView(TextView(this).apply { text = masterOutputSub; textSize = 7.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.parseColor("#fef3c7")); gravity = Gravity.CENTER })
        mst.addView(mnp)

        mixerContainer.addView(mst, LinearLayout.LayoutParams(dp(146), LinearLayout.LayoutParams.MATCH_PARENT))
    }

    private fun buildFxTab() {
        vocalFxGrid.removeAllViews()
        val ch0 = engine.channels[0]
        val vRow1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        vRow1.addView(RotaryKnobView(this, "GAIN dB", -12f, 18f, ch0.inputGainDb, true, amberColor, { "${it.roundToInt()}" }) { v, _ -> ch0.inputGainDb = v }, LinearLayout.LayoutParams(0, dp(68), 1f))
        vRow1.addView(RotaryKnobView(this, "GATE", 0f, 50f, ch0.gateThreshold * 1000f, false, emeraldColor, { "${it.roundToInt()}" }) { v, _ -> ch0.gateThreshold = v / 1000f }, LinearLayout.LayoutParams(0, dp(68), 1f))
        vRow1.addView(RotaryKnobView(this, "LOW dB", -12f, 12f, ch0.eqLowDb, true, cyanColor, { "${it.roundToInt()}" }) { v, _ -> ch0.eqLowDb = v; engine.syncFilters(0) }, LinearLayout.LayoutParams(0, dp(68), 1f))
        vRow1.addView(RotaryKnobView(this, "MID dB", -12f, 12f, ch0.eqMidDb, true, cyanColor, { "${it.roundToInt()}" }) { v, _ -> ch0.eqMidDb = v; engine.syncFilters(0) }, LinearLayout.LayoutParams(0, dp(68), 1f))
        vocalFxGrid.addView(vRow1)

        val vRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
        vRow2.addView(RotaryKnobView(this, "HIGH dB", -12f, 12f, ch0.eqHighDb, true, cyanColor, { "${it.roundToInt()}" }) { v, _ -> ch0.eqHighDb = v; engine.syncFilters(0) }, LinearLayout.LayoutParams(0, dp(68), 1f))
        vRow2.addView(RotaryKnobView(this, "CMP THR", -36f, 0f, ch0.compThresholdDb, false, amberColor, { "${it.roundToInt()}" }) { v, _ -> ch0.compThresholdDb = v }, LinearLayout.LayoutParams(0, dp(68), 1f))
        vRow2.addView(RotaryKnobView(this, "RATIO", 1f, 8f, ch0.compRatio, false, amberColor, { String.format("%.1f:1", it) }) { v, _ -> ch0.compRatio = v }, LinearLayout.LayoutParams(0, dp(68), 1f))
        vRow2.addView(RotaryKnobView(this, "MAKEUP", 0f, 12f, ch0.compMakeupDb, false, amberColor, { "${it.roundToInt()}dB" }) { v, _ -> ch0.compMakeupDb = v }, LinearLayout.LayoutParams(0, dp(68), 1f))
        vocalFxGrid.addView(vRow2)

        masterFxGrid.removeAllViews()
        val mRow1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        mRow1.addView(RotaryKnobView(this, "REV MIX", 0f, 100f, engine.reverbMix * 100f, false, emeraldColor, { "${it.roundToInt()}%" }) { v, _ -> engine.reverbMix = v / 100f }, LinearLayout.LayoutParams(0, dp(68), 1f))
        mRow1.addView(RotaryKnobView(this, "ROOM", 0f, 100f, engine.reverbRoomSize * 100f, false, emeraldColor, { "${it.roundToInt()}%" }) { v, _ -> engine.reverbRoomSize = v / 100f }, LinearLayout.LayoutParams(0, dp(68), 1f))
        mRow1.addView(RotaryKnobView(this, "DLY MIX", 0f, 100f, engine.echoMix * 100f, false, amberColor, { "${it.roundToInt()}%" }) { v, _ -> engine.echoMix = v / 100f }, LinearLayout.LayoutParams(0, dp(68), 1f))
        masterFxGrid.addView(mRow1)

        val mRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
        mRow2.addView(RotaryKnobView(this, "FDBK", 0f, 75f, engine.echoFeedback * 100f, false, amberColor, { "${it.roundToInt()}%" }) { v, _ -> engine.echoFeedback = v / 100f }, LinearLayout.LayoutParams(0, dp(68), 1f))
        mRow2.addView(RotaryKnobView(this, "DLY ms", 60f, 600f, engine.echoDelayMs.toFloat(), false, accentColor, { "${it.roundToInt()}" }) { v, _ -> engine.echoDelayMs = v.roundToInt() }, LinearLayout.LayoutParams(0, dp(68), 1f))
        mRow2.addView(RotaryKnobView(this, "HRM MIX", 0f, 100f, engine.harmonyMix * 100f, false, indigoColor, { "${it.roundToInt()}%" }) { v, _ -> engine.harmonyMix = v / 100f }, LinearLayout.LayoutParams(0, dp(68), 1f))
        masterFxGrid.addView(mRow2)
        val tapRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        val tapBtn = makePillBtn(tapBpmText, true, amberColor) {
            val now = System.currentTimeMillis()
            val delta = now - lastTapMs
            lastTapMs = now
            if (delta in 180L..1200L) {
                val ms = delta.coerceIn(60L, 600L).toInt()
                val bpm = (60000f / delta).roundToInt()
                engine.echoDelayMs = ms
                tapBpmText = "TAP $bpm BPM (${ms}ms)"
                buildFxTab()
            }
        }
        tapRow.addView(tapBtn, LinearLayout.LayoutParams(0, dp(36), 1f).apply { rightMargin = dp(6) })
        tapRow.addView(makePillBtn("DE-ESSER: ${(engine.channels[0].deEsserAmount * 100).roundToInt()}%", engine.channels[0].deEsserEnabled, cyanColor) {
            val c0 = engine.channels[0]
            c0.deEsserAmount = when { c0.deEsserAmount < 0.3f -> 0.45f; c0.deEsserAmount < 0.7f -> 0.80f; else -> 0.20f }
            buildFxTab()
        }, LinearLayout.LayoutParams(0, dp(36), 1f))
        masterFxGrid.addView(tapRow)

        hrmModeRow.removeAllViews()
        VocalHarmony.MODE_LABELS.forEachIndexed { idx, label ->
            val btn = makePillBtn(label, idx == engine.harmonyMode, indigoColor) {
                engine.harmonyMode = idx
                buildFxTab()
                buildMixerStrips()
                Toast.makeText(this, "Harmony: $label", Toast.LENGTH_SHORT).show()
            }
            hrmModeRow.addView(btn, LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                if (idx < VocalHarmony.MODE_LABELS.lastIndex) rightMargin = dp(4)
            })
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun buildYoutubeTab(): View {
        val sc = ScrollView(this).apply { setPadding(dp(10), dp(10), dp(10), dp(12)) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 11, 1)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) }
        }
        card.addView(makePanelTitle("YOUTUBE MUSIC / KARAOKE — CHANNEL 2 (STEREO)", accentColor))

        val inputRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(8)) }
        ytInput = EditText(this).apply {
            hint = "Tempel link YouTube atau cari lagu karaoke..."
            setHintTextColor(mutedText); setTextColor(textColor); textSize = 12f; isSingleLine = true
            background = cardBg(slotBg, borderColor, 8, 1); setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) }
        }
        inputRow.addView(ytInput)
        inputRow.addView(makePillBtn("MUAT", true) { loadYoutubeFromInput() }, LinearLayout.LayoutParams(dp(66), dp(38)))
        card.addView(inputRow)

        val ctrlRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(8)) }
        ctrlRow.addView(makePillBtn("CARI KARAOKE", false) {
            ytIframeLoaded = false
            ytWebView.loadUrl("https://m.youtube.com/results?search_query=karaoke+indonesia")
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(34)).apply { rightMargin = dp(6) })
        ctrlRow.addView(makePillBtn("RELOAD", false) { ytWebView.reload() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(34)).apply { rightMargin = dp(6) })
        ytVolPill = TextView(this).apply {
            text = "VOL YT: ${engine.getEffectiveYoutubeVolumePercent()}%"
            textSize = 10f; typeface = Typeface.MONOSPACE; setTextColor(cyanColor); gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        ctrlRow.addView(ytVolPill)
        card.addView(ctrlRow)

        ytWebView = WebView(this).apply {
            setBackgroundColor(slotBg)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    pushYoutubeVolume(engine.getEffectiveYoutubeVolumePercent())
                }
            }
            loadUrl("https://m.youtube.com/results?search_query=karaoke+minus+one")
        }
        card.addView(ytWebView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(260)))
        col.addView(card)

        val eqCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(surfaceColor, borderColor, 11, 1)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        eqCard.addView(makePanelTitle("PRESET EQ MUSIK (CH 2 ST)", emeraldColor))
        musicEqRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        eqCard.addView(musicEqRow)
        col.addView(eqCard)

        sc.addView(col)
        return sc
    }

    private fun buildMusicEqRow() {
        musicEqRow.removeAllViews()
        val presets = listOf(
            "FLAT" to Triple(0f, 0f, 0f),
            "POP" to Triple(2f, -1f, 3f),
            "ROCK" to Triple(4f, -2f, 4f),
            "DANGDUT" to Triple(5f, 2f, 3f),
            "BASS+" to Triple(7f, -1f, 1f),
            "KARAOKE" to Triple(3f, -3f, 2f)
        )
        presets.forEachIndexed { i, (label, vals) ->
            val b = makePillBtn(label, activeMusicEq == label, emeraldColor) {
                activeMusicEq = label
                engine.channels[1].apply { eqLowDb = vals.first; eqMidDb = vals.second; eqHighDb = vals.third }
                buildMusicEqRow()
                Toast.makeText(this, "EQ Musik: $label", Toast.LENGTH_SHORT).show()
            }
            b.textSize = 8.5f
            b.setPadding(dp(3), dp(4), dp(3), dp(4))
            musicEqRow.addView(b, LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                if (i < presets.lastIndex) rightMargin = dp(3)
            })
        }
    }

    private fun buildPresetTab() {
        presetListContainer.removeAllViews()
        presetManager.listAllPresetNames().forEach { name ->
            val b = makePillBtn(name, name == activePresetName, accentColor) {
                if (presetManager.applyPreset(name, engine)) {
                    activePresetName = name
                    buildMixerStrips()
                    buildFxTab()
                    buildPresetTab()
                    Toast.makeText(this, "Preset \"$name\" aktif", Toast.LENGTH_SHORT).show()
                }
            }
            b.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            b.setPadding(dp(14), dp(10), dp(14), dp(10))
            presetListContainer.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply { bottomMargin = dp(6) })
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

    private fun buildSplashOverlay(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
        setBackgroundColor(bgColor); setPadding(dp(24), dp(24), dp(24), dp(24))
        setOnClickListener { hideSplash() }
        splashEmblem = ImageView(this@MainActivity).apply {
            setImageResource(R.drawable.splash_emblem); scaleType = ImageView.ScaleType.FIT_CENTER
        }
        addView(splashEmblem, LinearLayout.LayoutParams(dp(156), dp(156)).apply { bottomMargin = dp(18) })
        addView(createBrandWordmark(31f, 0.26f, Gravity.CENTER))
        addView(View(this@MainActivity).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.TRANSPARENT, accentColor, cyanColor, Color.TRANSPARENT)
            )
            layoutParams = LinearLayout.LayoutParams(dp(120), dp(2)).apply {
                topMargin = dp(8)
                bottomMargin = dp(10)
            }
        })
        addView(TextView(this@MainActivity).apply {
            text = "LIVE STAGE ENGINE"
            textSize = 10f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.22f
            setTextColor(Color.parseColor("#9ed4f6"))
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(8), dp(16))
        })
        addView(ProgressBar(this@MainActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true; layoutParams = LinearLayout.LayoutParams(dp(180), dp(5)).apply { bottomMargin = dp(12) }
        })
        addView(TextView(this@MainActivity).apply {
            text = "Ketuk layar untuk langsung masuk"; textSize = 11f; setTextColor(mutedText); gravity = Gravity.CENTER
        })
    }

    private fun playSplash(autoHide: Boolean) {
        splashOverlay.visibility = View.VISIBLE
        splashOverlay.alpha = 1f
        playFuturisticStartupSound()
        splashEmblem.startAnimation(AnimationSet(true).apply {
            addAnimation(ScaleAnimation(0.8f, 1f, 0.8f, 1f, ScaleAnimation.RELATIVE_TO_SELF, 0.5f, ScaleAnimation.RELATIVE_TO_SELF, 0.5f).apply { duration = 550 })
            addAnimation(AlphaAnimation(0f, 1f).apply { duration = 450 })
        })
        if (autoHide) uiHandler.postDelayed({ hideSplash() }, 2000L)
    }

    private fun hideSplash() {
        if (splashOverlay.visibility != View.VISIBLE) return
        splashOverlay.animate().alpha(0f).setDuration(380L).withEndAction { splashOverlay.visibility = View.GONE }.start()
    }

    private fun toggleEngine() {
        if (engine.isRunning) {
            engine.stop()
        try { MixerService.stop(this) } catch (_: Exception) {}; try { MixerService.stop(this) } catch (_: Exception) {}; updateStatus(false); return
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
        val inputs = engine.getAvailableInputDevices()
        val outputs = engine.getAvailableOutputDevices()
        val labels = mutableListOf("Input: Default")
        inputs.forEach { labels.add("Input: ${it.productName}") }
        val inCount = labels.size
        labels.add("Output: Default")
        outputs.forEach { labels.add("Output: ${it.productName}") }
        AlertDialog.Builder(this)
            .setTitle("Pilih Perangkat Audio / USB")
            .setItems(labels.toTypedArray()) { _, which ->
                when {
                    which == 0 -> engine.preferredInputDevice = null
                    which < inCount -> engine.preferredInputDevice = inputs[which - 1]
                    which == inCount -> engine.preferredOutputDevice = null
                    else -> engine.preferredOutputDevice = outputs[which - inCount - 1]
                }
                engine.applyLiveDeviceRouting()
                refreshDeviceSummary()
            }.show()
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
        // 1. Synthesize futuristic rising harmonic sweep + shimmer chord in background thread
        Thread {
            try {
                val sr = 44100
                val durSec = 0.85
                val samples = (sr * durSec).toInt()
                val pcm = ShortArray(samples)
                var phase1 = 0.0
                var phase2 = 0.0
                for (i in 0 until samples) {
                    val t = i.toDouble() / sr
                    val env = kotlin.math.sin(Math.PI * (i.toDouble() / samples)).coerceIn(0.0, 1.0)
                    val f1 = 220.0 + 780.0 * (t / durSec) * (t / durSec) // sweeping rising synth
                    val f2 = 440.0 + 440.0 * (t / durSec)                 // harmonic shimmer
                    phase1 += 2.0 * Math.PI * f1 / sr
                    phase2 += 2.0 * Math.PI * f2 / sr
                    val s = (kotlin.math.sin(phase1) * 0.42 + kotlin.math.sin(phase2) * 0.28 +
                        kotlin.math.sin(phase2 * 1.5) * 0.14) * env * 0.55
                    pcm[i] = (s * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sr)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(920L)
                track.stop()
                track.release()
            } catch (_: Throwable) {}
        }.start()

        // 2. Voice announcement: "GLADMIX MOBILE"
        uiHandler.postDelayed({
            try {
                if (startupTts == null) {
                    startupTts = TextToSpeech(this) { status ->
                        if (status == TextToSpeech.SUCCESS) {
                            try {
                                startupTts?.language = Locale.US
                                startupTts?.setPitch(0.92f)
                                startupTts?.setSpeechRate(0.94f)
                                startupTts?.speak("Gladmix Mobile", TextToSpeech.QUEUE_FLUSH, null, "gladmix_intro")
                            } catch (_: Throwable) {}
                        }
                    }
                } else {
                    startupTts?.speak("Gladmix Mobile", TextToSpeech.QUEUE_FLUSH, null, "gladmix_intro")
                }
            } catch (_: Throwable) {}
        }, 320L)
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
            prefs.putFloat("ch_${idx}_eqL", ch.eqLowDb)
            prefs.putFloat("ch_${idx}_eqM", ch.eqMidDb)
            prefs.putFloat("ch_${idx}_eqH", ch.eqHighDb)
            prefs.putBoolean("ch_${idx}_gateEn", ch.gateEnabled)
            prefs.putBoolean("ch_${idx}_hpfEn", ch.hpfEnabled)
            prefs.putBoolean("ch_${idx}_eqEn", ch.eqEnabled)
            prefs.putBoolean("ch_${idx}_deEssEn", ch.deEsserEnabled)
            prefs.putBoolean("ch_${idx}_compEn", ch.compEnabled)
            prefs.putBoolean("ch_${idx}_hrmEn", ch.harmonyEnabled)
            prefs.putBoolean("ch_${idx}_revEn", ch.reverbEnabled)
            prefs.putBoolean("ch_${idx}_dlyEn", ch.delayEnabled)
        }
        prefs.putFloat("m_gainL", engine.masterGainL)
        prefs.putFloat("m_gainR", engine.masterGainR)
        prefs.putFloat("m_revMix", engine.reverbMix)
        prefs.putFloat("m_dlyMix", engine.echoMix)
        prefs.putInt("m_hrmMode", engine.harmonyMode)
        prefs.putString("lbl_vocal", vocalInputLabel)
        prefs.putString("lbl_music", musicInputLabel)
        prefs.putString("lbl_out", masterOutputLabel)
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
            ch.eqLowDb = p.getFloat("ch_${idx}_eqL", ch.eqLowDb)
            ch.eqMidDb = p.getFloat("ch_${idx}_eqM", ch.eqMidDb)
            ch.eqHighDb = p.getFloat("ch_${idx}_eqH", ch.eqHighDb)
            ch.gateEnabled = p.getBoolean("ch_${idx}_gateEn", ch.gateEnabled)
            ch.hpfEnabled = p.getBoolean("ch_${idx}_hpfEn", ch.hpfEnabled)
            ch.eqEnabled = p.getBoolean("ch_${idx}_eqEn", ch.eqEnabled)
            ch.deEsserEnabled = p.getBoolean("ch_${idx}_deEssEn", ch.deEsserEnabled)
            ch.compEnabled = p.getBoolean("ch_${idx}_compEn", ch.compEnabled)
            ch.harmonyEnabled = p.getBoolean("ch_${idx}_hrmEn", ch.harmonyEnabled)
            ch.reverbEnabled = p.getBoolean("ch_${idx}_revEn", ch.reverbEnabled)
            ch.delayEnabled = p.getBoolean("ch_${idx}_dlyEn", ch.delayEnabled)
            engine.syncFilters(idx)
        }
        engine.masterGainL = p.getFloat("m_gainL", engine.masterGainL)
        engine.masterGainR = p.getFloat("m_gainR", engine.masterGainR)
        engine.reverbMix = p.getFloat("m_revMix", engine.reverbMix)
        engine.echoMix = p.getFloat("m_dlyMix", engine.echoMix)
        engine.harmonyMode = p.getInt("m_hrmMode", engine.harmonyMode)
        vocalInputLabel = p.getString("lbl_vocal", vocalInputLabel) ?: "INSERT"
        musicInputLabel = p.getString("lbl_music", musicInputLabel) ?: "INSERT"
        masterOutputLabel = p.getString("lbl_out", masterOutputLabel) ?: "STEREO BUS"
        activePresetName = p.getString("active_preset", activePresetName) ?: activePresetName
        sendTargets.keys.toList().forEach { k ->
            p.getString("st_$k", null)?.let { sendTargets[k] = it }
        }
        p.all.forEach { (k, v) ->
            if (k.startsWith("cp_") && v is String) {
                customPluginNames[k.removePrefix("cp_")] = v
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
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
}
