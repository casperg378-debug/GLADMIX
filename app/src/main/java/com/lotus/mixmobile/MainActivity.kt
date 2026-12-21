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
    private var vocalInputLabel = "INSERT"
    private var vocalInputSub = "MIC / USB IN"
    private var musicInputLabel = "INSERT"
    private var musicInputSub = "YOUTUBE L/R"
    private var masterOutputLabel = "STEREO BUS"
    private var masterOutputSub = "MAIN L / MAIN R" 

    private val uiHandler = Handler(Looper.getMainLooper())
    private val meterRunnable = object : Runnable {
        override fun run() {
            if (engine.isRunning) {
                val pL = engine.outputPeakL
                val pR = engine.outputPeakR
                channelMeters.getOrNull(0)?.updateLevel(engine.channels[0].peakLevel)
                channelMeters.getOrNull(1)?.updateLevel(if (engine.getEffectiveYoutubeVolumePercent() > 0) 0.42f * engine.channels[1].gain else 0f)
                channelMeters.getOrNull(2)?.updateLevel(if (!engine.channels[2].muted) engine.channels[0].peakLevel * 0.6f * engine.channels[2].gain else 0f)
                masterMeterL?.updateLevel(pL)
                masterMeterR?.updateLevel(pR)

                val gateClosed = engine.vocalGateClosed
                gateBadge.text = if (gateClosed) "GATE: MUTE" else "GATE: OPEN"
                gateBadge.setTextColor(if (gateClosed) amberColor else emeraldColor)
                gateBadge.background = cardBg(slotBg, if (gateClosed) amberColor else emeraldColor, 6, 1)
            } else {
                channelMeters.forEach { it.updateLevel(0f) }
                masterMeterL?.updateLevel(0f)
                masterMeterR?.updateLevel(0f)
                gateBadge.text = "GATE: —"
                gateBadge.setTextColor(mutedText)
                gateBadge.background = cardBg(slotBg, borderColor, 6, 1)
            }
            val ytVol = engine.getEffectiveYoutubeVolumePercent()
            if (ytVol != lastSentYtVolume) {
                pushYoutubeVolume(ytVol)
            }
            uiHandler.postDelayed(this, 60L)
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
            rightMargin = dp(6)
        })

        engineBtn = Button(this).apply {
            text = "MULAI"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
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

    private fun makeSendBar(label: String, initial: Int, onChange: (Int) -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg(slotBg, Color.parseColor("#2b3e52"), 4, 1)
            setPadding(dp(4), dp(2), dp(4), dp(2))
            addView(TextView(this@MainActivity).apply {
                text = label
                textSize = 7.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(mutedText)
                layoutParams = LinearLayout.LayoutParams(dp(28), LinearLayout.LayoutParams.WRAP_CONTENT)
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
            s2.addView(makeSecTag("INSERTS"))
            val addSlot = { lbl: String, on: Boolean, col: Int, act: () -> Unit ->
                s2.addView(makeSlotBtn(lbl, on, col) { act(); buildMixerStrips() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(24)).apply { bottomMargin = dp(2) })
            }
            when (idx) {
                0 -> {
                    addSlot("Noise Gate", ch.gateEnabled, emeraldColor) { ch.gateEnabled = !ch.gateEnabled }
                    addSlot("HPF 85Hz", ch.hpfEnabled, accentColor) { ch.hpfEnabled = !ch.hpfEnabled; engine.syncFilters(0) }
                    addSlot("3-Band EQ", ch.eqEnabled, cyanColor) { ch.eqEnabled = !ch.eqEnabled }
                    addSlot("De-Esser", ch.deEsserEnabled, cyanColor) { ch.deEsserEnabled = !ch.deEsserEnabled }
                    addSlot("Compressor", ch.compEnabled, amberColor) { ch.compEnabled = !ch.compEnabled }
                    addSlot("Harmony", ch.harmonyEnabled, indigoColor) { ch.harmonyEnabled = !ch.harmonyEnabled }
                }
                1 -> {
                    addSlot("EQ Musik", ch.eqEnabled, emeraldColor) { ch.eqEnabled = !ch.eqEnabled }
                    addSlot("Low Cut", ch.hpfEnabled, cyanColor) { ch.hpfEnabled = !ch.hpfEnabled }
                }
                else -> {
                    addSlot("Reverb", ch.reverbEnabled, emeraldColor) { ch.reverbEnabled = !ch.reverbEnabled }
                    addSlot("Delay/Echo", ch.delayEnabled, amberColor) { ch.delayEnabled = !ch.delayEnabled }
                    addSlot("Harmony", ch.harmonyEnabled, indigoColor) { ch.harmonyEnabled = !ch.harmonyEnabled }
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
                s3.addView(makeSendBar("REV", (ch.reverbSend * 100).roundToInt()) { ch.reverbSend = it / 100f }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(22)).apply { bottomMargin = dp(2) })
                s3.addView(makeSendBar("DLY", (ch.echoSend * 100).roundToInt()) { ch.echoSend = it / 100f }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(22)).apply { bottomMargin = dp(2) })
                s3.addView(makeSendBar("HRM", (ch.harmonySend * 100).roundToInt()) { ch.harmonySend = it / 100f }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(22)))
            } else {
                s3.addView(makeSendBar("AUX1", (ch.aux1Send * 100).roundToInt()) { ch.aux1Send = it / 100f }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(22)).apply { bottomMargin = dp(2) })
                s3.addView(makeSendBar("AUX2", (ch.aux2FxSend * 100).roundToInt()) { ch.aux2FxSend = it / 100f }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(22)))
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
                setTextColor(if (ch.muted) Color.WHITE else mutedText)
                background = cardBg(if (ch.muted) redColor else Color.parseColor("#273748"), if (ch.muted) redColor else borderColor, 5, 1)
                setOnClickListener { ch.muted = !ch.muted; buildMixerStrips(); pushYoutubeVolume(engine.getEffectiveYoutubeVolumePercent()) }
            }
            val sBtn = Button(this).apply {
                text = "S"; textSize = 10f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (ch.solo) Color.WHITE else mutedText)
                background = cardBg(if (ch.solo) blueColor else Color.parseColor("#273748"), if (ch.solo) blueColor else borderColor, 5, 1)
                setOnClickListener { ch.solo = !ch.solo; buildMixerStrips(); pushYoutubeVolume(engine.getEffectiveYoutubeVolumePercent()) }
            }
            ms.addView(mBtn, LinearLayout.LayoutParams(0, dp(28), 1f).apply { rightMargin = dp(4) })
            ms.addView(sBtn, LinearLayout.LayoutParams(0, dp(28), 1f))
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
}
