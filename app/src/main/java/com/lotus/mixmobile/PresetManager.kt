package com.lotus.mixmobile

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Factory and user-saved preset storage backed by SharedPreferences + JSON.
 * Persists full 7-band EQ (gains, freqs, Qs), dynamics, Smart Harmony, FX buses, and Music balance.
 */
class PresetManager(context: Context) {
    private val prefs = context.getSharedPreferences("gladmix_presets_v4", Context.MODE_PRIVATE)

    val factoryNames = listOf(
        "Live Vocal",
        "Karaoke Hall",
        "Duet Harmony",
        "Choir Stage",
        "Dangdut Live",
        "Broadcast Voice",
        "Warm Acoustic",
        "Flat Studio"
    )

    fun listAllPresetNames(): List<String> {
        val custom = prefs.getStringSet(KEY_CUSTOM_NAMES, emptySet())?.toList()?.sorted() ?: emptyList()
        return factoryNames + custom
    }

    fun applyPreset(name: String, engine: AudioEngine): Boolean {
        val ch = engine.channels[0]
        val yt = engine.channels[1]
        val fx = engine.channels[2]
        return when (name) {
            "Live Vocal" -> {
                ch.gain = 1.12f; ch.hpfEnabled = true; ch.hpfFreq = 90f
                ch.eqEnabled = true
                EqPresetCatalog.findVocal("CLARITY")?.let { ch.setEqArrays(it.gains, it.freqs, it.qs) }
                ch.gateEnabled = true; ch.gateThreshold = 0.005f
                ch.deEsserEnabled = true; ch.deEsserAmount = 0.35f
                ch.clarityEnabled = true; ch.clarityAmount = 0.28f
                ch.compEnabled = true; ch.compThresholdDb = -18f; ch.compRatio = 3.5f; ch.compMakeupDb = 3.0f
                ch.reverbEnabled = true; fx.reverbEnabled = true; fx.reverbSend = 0.30f
                ch.delayEnabled = true; fx.delayEnabled = true; fx.echoSend = 0.16f
                ch.harmonyEnabled = false; fx.harmonyEnabled = false; fx.harmonySend = 0.30f
                yt.gain = 0.85f
                engine.reverbMix = 0.28f; engine.reverbRoomSize = 0.56f
                engine.echoMix = 0.20f; engine.echoFeedback = 0.32f; engine.echoDelayMs = 260
                engine.harmonyMix = 0.24f; engine.harmonyMode = 0; engine.harmonyKeyRoot = -1
                engine.masterGain = 1.0f
                engine.syncFilters(0)
                true
            }
            "Karaoke Hall" -> {
                ch.gain = 1.16f; ch.hpfEnabled = true; ch.hpfFreq = 85f
                ch.eqEnabled = true
                EqPresetCatalog.findVocal("KARAOKE")?.let { ch.setEqArrays(it.gains, it.freqs, it.qs) }
                ch.gateEnabled = true; ch.gateThreshold = 0.005f
                ch.deEsserEnabled = true; ch.deEsserAmount = 0.40f
                ch.clarityEnabled = true; ch.clarityAmount = 0.38f
                ch.compEnabled = true; ch.compThresholdDb = -19f; ch.compRatio = 3.2f; ch.compMakeupDb = 3.5f
                ch.reverbEnabled = true; fx.reverbEnabled = true; fx.reverbSend = 0.52f
                ch.delayEnabled = true; fx.delayEnabled = true; fx.echoSend = 0.34f
                ch.pingPongEnabled = true; fx.pingPongEnabled = true
                ch.harmonyEnabled = false; fx.harmonyEnabled = false; fx.harmonySend = 0.35f
                yt.gain = 0.82f
                engine.reverbMix = 0.44f; engine.reverbRoomSize = 0.78f
                engine.echoMix = 0.30f; engine.echoFeedback = 0.38f; engine.echoDelayMs = 310
                engine.pingPongMix = 0.22f; engine.pingPongFeedback = 0.36f; engine.pingPongDelayMs = 340
                engine.harmonyMix = 0.28f; engine.harmonyMode = 0
                engine.masterGain = 1.0f
                engine.syncFilters(0)
                true
            }
            "Duet Harmony" -> {
                ch.gain = 1.14f; ch.hpfEnabled = true; ch.hpfFreq = 90f
                ch.eqEnabled = true
                EqPresetCatalog.findVocal("POP LEAD")?.let { ch.setEqArrays(it.gains, it.freqs, it.qs) }
                ch.gateEnabled = true; ch.gateThreshold = 0.006f
                ch.deEsserEnabled = true; ch.deEsserAmount = 0.42f
                ch.clarityEnabled = true; ch.clarityAmount = 0.32f
                ch.compEnabled = true; ch.compThresholdDb = -20f; ch.compRatio = 3.8f; ch.compMakeupDb = 3.0f
                ch.reverbEnabled = true; fx.reverbEnabled = true; fx.reverbSend = 0.38f
                ch.delayEnabled = true; fx.delayEnabled = true; fx.echoSend = 0.22f
                ch.harmonyEnabled = true; fx.harmonyEnabled = true; fx.harmonySend = 0.65f
                yt.gain = 0.80f
                engine.reverbMix = 0.34f; engine.reverbRoomSize = 0.64f
                engine.echoMix = 0.20f; engine.echoFeedback = 0.28f; engine.echoDelayMs = 280
                engine.harmonyMix = 0.48f; engine.harmonyMode = 4 // Stereo DUO (+3rd L & +5th R)
                engine.harmonySpread = 0.85f; engine.harmonyHumanize = 0.45f; engine.harmonyTone = 0.48f
                engine.masterGain = 1.0f
                engine.syncFilters(0)
                true
            }
            "Choir Stage" -> {
                ch.gain = 1.12f; ch.hpfEnabled = true; ch.hpfFreq = 95f
                ch.eqEnabled = true
                EqPresetCatalog.findVocal("AIR+")?.let { ch.setEqArrays(it.gains, it.freqs, it.qs) }
                ch.gateEnabled = true; ch.gateThreshold = 0.006f
                ch.deEsserEnabled = true; ch.deEsserAmount = 0.45f
                ch.clarityEnabled = true; ch.clarityAmount = 0.30f
                ch.compEnabled = true; ch.compThresholdDb = -21f; ch.compRatio = 4.0f; ch.compMakeupDb = 3.5f
                ch.reverbEnabled = true; fx.reverbEnabled = true; fx.reverbSend = 0.58f
                ch.chorusEnabled = true; fx.chorusEnabled = true
                ch.widenerEnabled = true; fx.widenerEnabled = true
                ch.harmonyEnabled = true; fx.harmonyEnabled = true; fx.harmonySend = 0.72f
                yt.gain = 0.78f
                engine.reverbMix = 0.46f; engine.reverbRoomSize = 0.82f
                engine.chorusMix = 0.20f; engine.chorusRateHz = 0.9f; engine.chorusDepth = 0.45f
                engine.widenerWidth = 1.32f
                engine.harmonyMix = 0.52f; engine.harmonyMode = 7 // 3-Voice Stereo CHOIR
                engine.harmonySpread = 0.95f; engine.harmonyHumanize = 0.62f; engine.harmonyTone = 0.42f
                engine.masterGain = 1.0f
                engine.syncFilters(0)
                true
            }
            "Dangdut Live" -> {
                ch.gain = 1.18f; ch.hpfEnabled = true; ch.hpfFreq = 100f
                ch.eqEnabled = true
                EqPresetCatalog.findVocal("DANGDUT")?.let { ch.setEqArrays(it.gains, it.freqs, it.qs) }
                ch.gateEnabled = true; ch.gateThreshold = 0.006f
                ch.deEsserEnabled = true; ch.deEsserAmount = 0.45f
                ch.clarityEnabled = true; ch.clarityAmount = 0.42f
                ch.compEnabled = true; ch.compThresholdDb = -19f; ch.compRatio = 3.6f; ch.compMakeupDb = 3.8f
                ch.reverbEnabled = true; fx.reverbEnabled = true; fx.reverbSend = 0.42f
                ch.delayEnabled = true; fx.delayEnabled = true; fx.echoSend = 0.36f
                ch.harmonyEnabled = false; fx.harmonyEnabled = false
                yt.gain = 0.84f
                engine.reverbMix = 0.36f; engine.reverbRoomSize = 0.68f
                engine.echoMix = 0.32f; engine.echoFeedback = 0.38f; engine.echoDelayMs = 290
                engine.masterGain = 1.0f
                engine.syncFilters(0)
                true
            }
            "Broadcast Voice" -> {
                ch.gain = 1.10f; ch.hpfEnabled = true; ch.hpfFreq = 75f
                ch.eqEnabled = true
                EqPresetCatalog.findVocal("BROADCAST")?.let { ch.setEqArrays(it.gains, it.freqs, it.qs) }
                ch.gateEnabled = true; ch.gateThreshold = 0.007f
                ch.deEsserEnabled = true; ch.deEsserAmount = 0.48f
                ch.clarityEnabled = true; ch.clarityAmount = 0.25f
                ch.compEnabled = true; ch.compThresholdDb = -22f; ch.compRatio = 4.2f; ch.compMakeupDb = 4.5f
                ch.reverbEnabled = false; fx.reverbEnabled = false
                ch.delayEnabled = false; fx.delayEnabled = false
                ch.pingPongEnabled = false; fx.pingPongEnabled = false
                ch.chorusEnabled = false; fx.chorusEnabled = false
                ch.harmonyEnabled = false; fx.harmonyEnabled = false
                yt.gain = 0.72f
                engine.reverbMix = 0f; engine.echoMix = 0f; engine.harmonyMix = 0f
                engine.masterGain = 1.0f
                engine.syncFilters(0)
                true
            }
            "Warm Acoustic" -> {
                ch.gain = 1.06f; ch.hpfEnabled = true; ch.hpfFreq = 80f
                ch.eqEnabled = true
                EqPresetCatalog.findVocal("ACOUSTIC")?.let { ch.setEqArrays(it.gains, it.freqs, it.qs) }
                ch.gateEnabled = false; ch.gateThreshold = 0.003f
                ch.deEsserEnabled = true; ch.deEsserAmount = 0.25f
                ch.clarityEnabled = false; ch.clarityAmount = 0.15f
                ch.compEnabled = true; ch.compThresholdDb = -15f; ch.compRatio = 2.4f; ch.compMakeupDb = 2.0f
                ch.reverbEnabled = true; fx.reverbEnabled = true; fx.reverbSend = 0.26f
                ch.delayEnabled = false; fx.delayEnabled = false; fx.echoSend = 0.08f
                ch.harmonyEnabled = false; fx.harmonyEnabled = false; fx.harmonySend = 0.25f
                yt.gain = 0.88f
                engine.reverbMix = 0.24f; engine.reverbRoomSize = 0.50f
                engine.echoMix = 0.10f; engine.echoFeedback = 0.20f; engine.echoDelayMs = 240
                engine.harmonyMix = 0.20f; engine.harmonyMode = 1 // -3rd
                engine.masterGain = 1.0f
                engine.syncFilters(0)
                true
            }
            "Flat Studio" -> {
                ch.gain = 1.0f; ch.hpfEnabled = false; ch.hpfFreq = 85f
                ch.eqEnabled = false
                EqPresetCatalog.findVocal("FLAT")?.let { ch.setEqArrays(it.gains, it.freqs, it.qs) }
                ch.gateEnabled = false; ch.gateThreshold = 0f
                ch.deEsserEnabled = false; ch.deEsserAmount = 0.35f
                ch.clarityEnabled = false; ch.clarityAmount = 0.30f
                ch.compEnabled = false; ch.compThresholdDb = -12f; ch.compRatio = 1.0f; ch.compMakeupDb = 0f
                ch.reverbEnabled = false; fx.reverbEnabled = false; fx.reverbSend = 0.30f
                ch.delayEnabled = false; fx.delayEnabled = false; fx.echoSend = 0.20f
                ch.pingPongEnabled = false; fx.pingPongEnabled = false
                ch.chorusEnabled = false; fx.chorusEnabled = false
                ch.widenerEnabled = false; fx.widenerEnabled = false
                ch.harmonyEnabled = false; fx.harmonyEnabled = false; fx.harmonySend = 0.35f
                yt.gain = 0.90f; yt.musicVocalCut = 0f; yt.musicBassPunch = 0f; yt.musicStereoWidth = 1.0f
                engine.reverbMix = 0f; engine.echoMix = 0f; engine.harmonyMix = 0f
                engine.harmonyMode = 0; engine.harmonyKeyRoot = -1; engine.harmonyScaleType = 0
                engine.harmonyTone = 0.50f; engine.harmonySpread = 0.78f; engine.harmonyHumanize = 0.38f
                engine.masterGain = 1.0f
                engine.syncFilters(0)
                true
            }
            else -> loadCustomPreset(name, engine)
        }
    }

    fun saveCustomPreset(name: String, engine: AudioEngine) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return

        val root = JSONObject().apply {
            put("masterGain", engine.masterGain.toDouble())
            put("reverbMix", engine.reverbMix.toDouble())
            put("reverbRoomSize", engine.reverbRoomSize.toDouble())
            put("echoMix", engine.echoMix.toDouble())
            put("echoFeedback", engine.echoFeedback.toDouble())
            put("echoDelayMs", engine.echoDelayMs)
            put("pingPongMix", engine.pingPongMix.toDouble())
            put("pingPongFeedback", engine.pingPongFeedback.toDouble())
            put("pingPongDelayMs", engine.pingPongDelayMs)
            put("pingPongSpread", engine.pingPongSpread.toDouble())
            put("chorusMix", engine.chorusMix.toDouble())
            put("chorusRateHz", engine.chorusRateHz.toDouble())
            put("chorusDepth", engine.chorusDepth.toDouble())
            put("widenerWidth", engine.widenerWidth.toDouble())
            put("harmonyMix", engine.harmonyMix.toDouble())
            put("harmonyMode", engine.harmonyMode)
            put("harmonyKeyRoot", engine.harmonyKeyRoot)
            put("harmonyScaleType", engine.harmonyScaleType)
            put("harmonyTone", engine.harmonyTone.toDouble())
            put("harmonySpread", engine.harmonySpread.toDouble())
            put("harmonyHumanize", engine.harmonyHumanize.toDouble())
            val arr = JSONArray()
            for (ch in engine.channels) {
                arr.put(JSONObject().apply {
                    put("gain", ch.gain.toDouble())
                    put("inputGainDb", ch.inputGainDb.toDouble())
                    put("pan", ch.pan.toDouble())
                    put("muted", ch.muted)
                    put("solo", ch.solo)
                    put("hpfEnabled", ch.hpfEnabled)
                    put("hpfFreq", ch.hpfFreq.toDouble())
                    put("eqEnabled", ch.eqEnabled)
                    put("gateEnabled", ch.gateEnabled)
                    put("compEnabled", ch.compEnabled)
                    put("deEsserEnabled", ch.deEsserEnabled)
                    put("deEsserAmount", ch.deEsserAmount.toDouble())
                    put("clarityEnabled", ch.clarityEnabled)
                    put("clarityAmount", ch.clarityAmount.toDouble())
                    put("harmonyEnabled", ch.harmonyEnabled)
                    put("reverbEnabled", ch.reverbEnabled)
                    put("delayEnabled", ch.delayEnabled)
                    put("pingPongEnabled", ch.pingPongEnabled)
                    put("chorusEnabled", ch.chorusEnabled)
                    put("widenerEnabled", ch.widenerEnabled)
                    put("eqSubDb", ch.eqSubDb.toDouble())
                    put("eqLowDb", ch.eqLowDb.toDouble())
                    put("eqLowMidDb", ch.eqLowMidDb.toDouble())
                    put("eqMidDb", ch.eqMidDb.toDouble())
                    put("eqUpperMidDb", ch.eqUpperMidDb.toDouble())
                    put("eqPresenceDb", ch.eqPresenceDb.toDouble())
                    put("eqHighDb", ch.eqHighDb.toDouble())
                    put("eqSubFreq", ch.eqSubFreq.toDouble())
                    put("eqLowFreq", ch.eqLowFreq.toDouble())
                    put("eqLowMidFreq", ch.eqLowMidFreq.toDouble())
                    put("eqMidFreq", ch.eqMidFreq.toDouble())
                    put("eqUpperMidFreq", ch.eqUpperMidFreq.toDouble())
                    put("eqPresFreq", ch.eqPresFreq.toDouble())
                    put("eqHighFreq", ch.eqHighFreq.toDouble())
                    put("eqSubQ", ch.eqSubQ.toDouble())
                    put("eqLowQ", ch.eqLowQ.toDouble())
                    put("eqLowMidQ", ch.eqLowMidQ.toDouble())
                    put("eqMidQ", ch.eqMidQ.toDouble())
                    put("eqUpperMidQ", ch.eqUpperMidQ.toDouble())
                    put("eqPresQ", ch.eqPresQ.toDouble())
                    put("eqHighQ", ch.eqHighQ.toDouble())
                    put("musicVocalCut", ch.musicVocalCut.toDouble())
                    put("musicBassPunch", ch.musicBassPunch.toDouble())
                    put("musicStereoWidth", ch.musicStereoWidth.toDouble())
                    put("gateThreshold", ch.gateThreshold.toDouble())
                    put("compThresholdDb", ch.compThresholdDb.toDouble())
                    put("compRatio", ch.compRatio.toDouble())
                    put("compMakeupDb", ch.compMakeupDb.toDouble())
                    put("reverbSend", ch.reverbSend.toDouble())
                    put("echoSend", ch.echoSend.toDouble())
                    put("harmonySend", ch.harmonySend.toDouble())
                })
            }
            put("channels", arr)
        }

        val names = (prefs.getStringSet(KEY_CUSTOM_NAMES, emptySet()) ?: emptySet()).toMutableSet()
        names.add(cleanName)
        prefs.edit()
            .putStringSet(KEY_CUSTOM_NAMES, names)
            .putString(KEY_PREFIX + cleanName, root.toString())
            .apply()
    }

    private fun loadCustomPreset(name: String, engine: AudioEngine): Boolean {
        val raw = prefs.getString(KEY_PREFIX + name, null) ?: return false
        return try {
            val root = JSONObject(raw)
            engine.masterGain = root.optDouble("masterGain", 1.0).toFloat()
            engine.reverbMix = root.optDouble("reverbMix", 0.25).toFloat()
            engine.reverbRoomSize = root.optDouble("reverbRoomSize", 0.55).toFloat()
            engine.echoMix = root.optDouble("echoMix", 0.20).toFloat()
            engine.echoFeedback = root.optDouble("echoFeedback", 0.32).toFloat()
            engine.echoDelayMs = root.optInt("echoDelayMs", 260)
            engine.pingPongMix = root.optDouble("pingPongMix", 0.26).toFloat()
            engine.pingPongFeedback = root.optDouble("pingPongFeedback", 0.40).toFloat()
            engine.pingPongDelayMs = root.optInt("pingPongDelayMs", 320)
            engine.pingPongSpread = root.optDouble("pingPongSpread", 0.85).toFloat()
            engine.chorusMix = root.optDouble("chorusMix", 0.25).toFloat()
            engine.chorusRateHz = root.optDouble("chorusRateHz", 1.2).toFloat()
            engine.chorusDepth = root.optDouble("chorusDepth", 0.55).toFloat()
            engine.widenerWidth = root.optDouble("widenerWidth", 1.25).toFloat()
            engine.harmonyMix = root.optDouble("harmonyMix", 0.25).toFloat()
            engine.harmonyMode = root.optInt("harmonyMode", 0).coerceIn(0, VocalHarmony.MODE_LABELS.lastIndex)
            engine.harmonyKeyRoot = root.optInt("harmonyKeyRoot", -1).coerceIn(-1, 11)
            engine.harmonyScaleType = root.optInt("harmonyScaleType", 0).coerceIn(0, 1)
            engine.harmonyTone = root.optDouble("harmonyTone", 0.50).toFloat().coerceIn(0f, 1f)
            engine.harmonySpread = root.optDouble("harmonySpread", 0.78).toFloat().coerceIn(0f, 1f)
            engine.harmonyHumanize = root.optDouble("harmonyHumanize", 0.38).toFloat().coerceIn(0f, 1f)
            val arr = root.optJSONArray("channels")
            if (arr != null) {
                for (i in 0 until minOf(arr.length(), engine.channels.size)) {
                    val obj = arr.getJSONObject(i)
                    val ch = engine.channels[i]
                    ch.gain = obj.optDouble("gain", 1.0).toFloat()
                    ch.inputGainDb = obj.optDouble("inputGainDb", 0.0).toFloat()
                    ch.pan = obj.optDouble("pan", 0.0).toFloat()
                    ch.muted = obj.optBoolean("muted", false)
                    ch.solo = obj.optBoolean("solo", false)
                    ch.hpfEnabled = obj.optBoolean("hpfEnabled", i == 0)
                    ch.hpfFreq = obj.optDouble("hpfFreq", 85.0).toFloat()
                    ch.eqEnabled = obj.optBoolean("eqEnabled", ch.eqEnabled)
                    ch.gateEnabled = obj.optBoolean("gateEnabled", ch.gateEnabled)
                    ch.compEnabled = obj.optBoolean("compEnabled", ch.compEnabled)
                    ch.deEsserEnabled = obj.optBoolean("deEsserEnabled", ch.deEsserEnabled)
                    ch.deEsserAmount = obj.optDouble("deEsserAmount", 0.35).toFloat()
                    ch.clarityEnabled = obj.optBoolean("clarityEnabled", ch.clarityEnabled)
                    ch.clarityAmount = obj.optDouble("clarityAmount", 0.30).toFloat()
                    ch.harmonyEnabled = obj.optBoolean("harmonyEnabled", ch.harmonyEnabled)
                    ch.reverbEnabled = obj.optBoolean("reverbEnabled", ch.reverbEnabled)
                    ch.delayEnabled = obj.optBoolean("delayEnabled", ch.delayEnabled)
                    ch.pingPongEnabled = obj.optBoolean("pingPongEnabled", ch.pingPongEnabled)
                    ch.chorusEnabled = obj.optBoolean("chorusEnabled", ch.chorusEnabled)
                    ch.widenerEnabled = obj.optBoolean("widenerEnabled", ch.widenerEnabled)
                    ch.eqSubDb = obj.optDouble("eqSubDb", 0.0).toFloat()
                    ch.eqLowDb = obj.optDouble("eqLowDb", 0.0).toFloat()
                    ch.eqLowMidDb = obj.optDouble("eqLowMidDb", 0.0).toFloat()
                    ch.eqMidDb = obj.optDouble("eqMidDb", 0.0).toFloat()
                    ch.eqUpperMidDb = obj.optDouble("eqUpperMidDb", 0.0).toFloat()
                    ch.eqPresenceDb = obj.optDouble("eqPresenceDb", 0.0).toFloat()
                    ch.eqHighDb = obj.optDouble("eqHighDb", 0.0).toFloat()
                    ch.eqSubFreq = obj.optDouble("eqSubFreq", 60.0).toFloat()
                    ch.eqLowFreq = obj.optDouble("eqLowFreq", 140.0).toFloat()
                    ch.eqLowMidFreq = obj.optDouble("eqLowMidFreq", 380.0).toFloat()
                    ch.eqMidFreq = obj.optDouble("eqMidFreq", 1000.0).toFloat()
                    ch.eqUpperMidFreq = obj.optDouble("eqUpperMidFreq", 2400.0).toFloat()
                    ch.eqPresFreq = obj.optDouble("eqPresFreq", 4500.0).toFloat()
                    ch.eqHighFreq = obj.optDouble("eqHighFreq", 10000.0).toFloat()
                    ch.eqSubQ = obj.optDouble("eqSubQ", 0.707).toFloat()
                    ch.eqLowQ = obj.optDouble("eqLowQ", 1.1).toFloat()
                    ch.eqLowMidQ = obj.optDouble("eqLowMidQ", 1.35).toFloat()
                    ch.eqMidQ = obj.optDouble("eqMidQ", 1.1).toFloat()
                    ch.eqUpperMidQ = obj.optDouble("eqUpperMidQ", 1.3).toFloat()
                    ch.eqPresQ = obj.optDouble("eqPresQ", 1.25).toFloat()
                    ch.eqHighQ = obj.optDouble("eqHighQ", 0.707).toFloat()
                    ch.musicVocalCut = obj.optDouble("musicVocalCut", 0.0).toFloat()
                    ch.musicBassPunch = obj.optDouble("musicBassPunch", 0.0).toFloat()
                    ch.musicStereoWidth = obj.optDouble("musicStereoWidth", 1.0).toFloat()
                    ch.gateThreshold = obj.optDouble("gateThreshold", 0.004).toFloat()
                    ch.compThresholdDb = obj.optDouble("compThresholdDb", -18.0).toFloat()
                    ch.compRatio = obj.optDouble("compRatio", 3.0).toFloat()
                    ch.compMakeupDb = obj.optDouble("compMakeupDb", 2.0).toFloat()
                    ch.reverbSend = obj.optDouble("reverbSend", 0.25).toFloat()
                    ch.echoSend = obj.optDouble("echoSend", 0.14).toFloat()
                    ch.harmonySend = obj.optDouble("harmonySend", 0.25).toFloat()
                    engine.syncFilters(i)
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val KEY_CUSTOM_NAMES = "custom_names"
        private const val KEY_PREFIX = "preset_"
    }
}
