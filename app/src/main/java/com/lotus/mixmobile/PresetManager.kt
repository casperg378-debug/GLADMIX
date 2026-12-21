package com.lotus.mixmobile

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Factory and user-saved preset storage backed by SharedPreferences + JSON.
 * Includes full Harmony, Reverb, Delay, Vocal DSP, and YouTube balance.
 */
class PresetManager(context: Context) {
    private val prefs = context.getSharedPreferences("gladmix_presets_v3", Context.MODE_PRIVATE)

    val factoryNames = listOf(
        "Live Vocal",
        "Karaoke Hall",
        "Duet Harmony",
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
        return when (name) {
            "Live Vocal" -> {
                ch.gain = 1.12f; ch.hpfEnabled = true
                ch.eqLowDb = -2.0f; ch.eqMidDb = 2.0f; ch.eqHighDb = 3.0f
                ch.gateThreshold = 0.005f
                ch.compThresholdDb = -18f; ch.compRatio = 3.5f; ch.compMakeupDb = 3.0f
                ch.reverbSend = 0.26f; ch.echoSend = 0.14f; ch.harmonySend = 0.18f
                yt.gain = 0.85f
                engine.reverbMix = 0.28f; engine.reverbRoomSize = 0.55f
                engine.echoMix = 0.20f; engine.echoFeedback = 0.32f; engine.echoDelayMs = 260
                engine.harmonyMix = 0.22f; engine.harmonyMode = 0
                engine.masterGain = 1.0f
                engine.syncFilters(0)
                true
            }
            "Karaoke Hall" -> {
                ch.gain = 1.18f; ch.hpfEnabled = true
                ch.eqLowDb = -1.0f; ch.eqMidDb = 1.5f; ch.eqHighDb = 3.5f
                ch.gateThreshold = 0.005f
                ch.compThresholdDb = -18f; ch.compRatio = 3.2f; ch.compMakeupDb = 3.5f
                ch.reverbSend = 0.48f; ch.echoSend = 0.36f; ch.harmonySend = 0.28f
                yt.gain = 0.82f
                engine.reverbMix = 0.46f; engine.reverbRoomSize = 0.78f
                engine.echoMix = 0.34f; engine.echoFeedback = 0.40f; engine.echoDelayMs = 320
                engine.harmonyMix = 0.28f; engine.harmonyMode = 0
                engine.masterGain = 1.0f
                engine.syncFilters(0)
                true
            }
            "Duet Harmony" -> {
                ch.gain = 1.15f; ch.hpfEnabled = true
                ch.eqLowDb = -2.0f; ch.eqMidDb = 2.0f; ch.eqHighDb = 3.0f
                ch.gateThreshold = 0.006f
                ch.compThresholdDb = -20f; ch.compRatio = 3.8f; ch.compMakeupDb = 3.0f
                ch.reverbSend = 0.34f; ch.echoSend = 0.22f; ch.harmonySend = 0.58f
                yt.gain = 0.80f
                engine.reverbMix = 0.36f; engine.reverbRoomSize = 0.65f
                engine.echoMix = 0.22f; engine.echoFeedback = 0.30f; engine.echoDelayMs = 280
                engine.harmonyMix = 0.55f; engine.harmonyMode = 4 // DUO (+3rd & +5th)
                engine.masterGain = 1.0f
                engine.syncFilters(0)
                true
            }
            "Warm Acoustic" -> {
                ch.gain = 1.05f; ch.hpfEnabled = true
                ch.eqLowDb = 2.0f; ch.eqMidDb = -1.0f; ch.eqHighDb = 2.0f
                ch.gateThreshold = 0.003f
                ch.compThresholdDb = -15f; ch.compRatio = 2.2f; ch.compMakeupDb = 2.0f
                ch.reverbSend = 0.22f; ch.echoSend = 0.08f; ch.harmonySend = 0.12f
                yt.gain = 0.88f
                engine.reverbMix = 0.24f; engine.reverbRoomSize = 0.52f
                engine.echoMix = 0.12f; engine.echoFeedback = 0.20f; engine.echoDelayMs = 240
                engine.harmonyMix = 0.18f; engine.harmonyMode = 1 // -3rd
                engine.masterGain = 1.0f
                engine.syncFilters(0)
                true
            }
            "Flat Studio" -> {
                ch.gain = 1.0f; ch.hpfEnabled = false
                ch.eqLowDb = 0f; ch.eqMidDb = 0f; ch.eqHighDb = 0f
                ch.gateThreshold = 0f
                ch.compThresholdDb = -12f; ch.compRatio = 1.0f; ch.compMakeupDb = 0f
                ch.reverbSend = 0f; ch.echoSend = 0f; ch.harmonySend = 0f
                yt.gain = 0.90f
                engine.reverbMix = 0f; engine.echoMix = 0f; engine.harmonyMix = 0f
                engine.harmonyMode = 0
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
            put("harmonyMix", engine.harmonyMix.toDouble())
            put("harmonyMode", engine.harmonyMode)
            val arr = JSONArray()
            for (ch in engine.channels) {
                arr.put(JSONObject().apply {
                    put("gain", ch.gain.toDouble())
                    put("pan", ch.pan.toDouble())
                    put("muted", ch.muted)
                    put("solo", ch.solo)
                    put("hpfEnabled", ch.hpfEnabled)
                    put("eqLowDb", ch.eqLowDb.toDouble())
                    put("eqMidDb", ch.eqMidDb.toDouble())
                    put("eqHighDb", ch.eqHighDb.toDouble())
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
            engine.harmonyMix = root.optDouble("harmonyMix", 0.25).toFloat()
            engine.harmonyMode = root.optInt("harmonyMode", 0).coerceIn(0, 4)
            val arr = root.optJSONArray("channels")
            if (arr != null) {
                for (i in 0 until minOf(arr.length(), engine.channels.size)) {
                    val obj = arr.getJSONObject(i)
                    val ch = engine.channels[i]
                    ch.gain = obj.optDouble("gain", 1.0).toFloat()
                    ch.pan = obj.optDouble("pan", 0.0).toFloat()
                    ch.muted = obj.optBoolean("muted", false)
                    ch.solo = obj.optBoolean("solo", false)
                    ch.hpfEnabled = obj.optBoolean("hpfEnabled", i == 0)
                    ch.eqLowDb = obj.optDouble("eqLowDb", 0.0).toFloat()
                    ch.eqMidDb = obj.optDouble("eqMidDb", 0.0).toFloat()
                    ch.eqHighDb = obj.optDouble("eqHighDb", 0.0).toFloat()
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
