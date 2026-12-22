package com.lotus.mixmobile

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.Looper
import java.util.concurrent.ConcurrentHashMap

/**
 * Hardware MIDI controller integration for GLADMIX (M-VAVE SMC-Mixer, USB MIDI, BLE MIDI).
 * Uses Android's built-in android.media.midi API with hot-plug support and live MIDI Learn.
 */
class MidiControllerManager(
    private val context: Context,
    private val onControlAction: (actionKey: String, normalizedValue: Float, isTrigger: Boolean) -> Unit,
    private val onStatusChanged: (connectedNames: List<String>) -> Unit,
    private val onMidiActivity: (summary: String) -> Unit
) {
    data class MidiBinding(
        val type: String, // "CC" or "NOTE"
        val number: Int   // 0..127
    ) {
        fun label(): String = "$type $number"
    }

    data class MidiTarget(
        val key: String,
        val label: String,
        val isToggleOrTrigger: Boolean = false
    )

    companion object {
        private const val PREFS_NAME = "gladmix_midi_map"

        val TARGETS: List<MidiTarget> = listOf(
            MidiTarget("vocal_fader", "VOCAL • Fader"),
            MidiTarget("music_fader", "MUSIC ST • Fader"),
            MidiTarget("fx_fader", "FX SEND • Fader"),
            MidiTarget("master_l", "MASTER L • Fader"),
            MidiTarget("master_r", "MASTER R • Fader"),
            MidiTarget("vocal_gain", "VOCAL • Gain"),
            MidiTarget("reverb_mix", "REVERB • Mix"),
            MidiTarget("delay_mix", "DELAY • Mix"),
            MidiTarget("harmony_mix", "HARMONY • Mix"),
            MidiTarget("mute_vocal", "VOCAL • Mute", isToggleOrTrigger = true),
            MidiTarget("mute_music", "MUSIC ST • Mute", isToggleOrTrigger = true),
            MidiTarget("toggle_reverb", "REVERB • ON/OFF", isToggleOrTrigger = true),
            MidiTarget("toggle_delay", "DELAY • ON/OFF", isToggleOrTrigger = true),
            MidiTarget("toggle_harmony", "HARMONY • ON/OFF", isToggleOrTrigger = true),
            MidiTarget("pad_1", "SOUND PAD 1", isToggleOrTrigger = true),
            MidiTarget("pad_2", "SOUND PAD 2", isToggleOrTrigger = true),
            MidiTarget("pad_3", "SOUND PAD 3", isToggleOrTrigger = true),
            MidiTarget("pad_4", "SOUND PAD 4", isToggleOrTrigger = true),
            MidiTarget("pad_5", "SOUND PAD 5", isToggleOrTrigger = true),
            MidiTarget("pad_6", "SOUND PAD 6", isToggleOrTrigger = true),
            MidiTarget("pad_7", "SOUND PAD 7", isToggleOrTrigger = true),
            MidiTarget("pad_8", "SOUND PAD 8", isToggleOrTrigger = true)
        )
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val midiManager: MidiManager? = try {
        context.getSystemService(Context.MIDI_SERVICE) as? MidiManager
    } catch (_: Throwable) {
        null
    }

    private val openDevices = ConcurrentHashMap<Int, MidiDevice>()
    private val openPorts = ConcurrentHashMap<Int, MidiOutputPort>()
    private val deviceNames = ConcurrentHashMap<Int, String>()

    // targetKey -> MidiBinding
    private val bindings = ConcurrentHashMap<String, MidiBinding>()

    @Volatile private var learningTargetKey: String? = null
    private var learnCallback: ((targetKey: String, binding: MidiBinding) -> Unit)? = null
    private var started = false

    private val deviceCallback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(device: MidiDeviceInfo) {
            openDeviceIfOutput(device)
        }

        override fun onDeviceRemoved(device: MidiDeviceInfo) {
            val id = device.id
            try { openPorts.remove(id)?.close() } catch (_: Throwable) {}
            try { openDevices.remove(id)?.close() } catch (_: Throwable) {}
            deviceNames.remove(id)
            notifyStatus()
        }
    }

    private val midiReceiver = object : MidiReceiver() {
        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            parseMidiBytes(msg, offset, count)
        }
    }

    init {
        loadBindings()
    }

    fun isSupported(): Boolean = midiManager != null

    fun getConnectedDeviceNames(): List<String> = deviceNames.values.sorted()

    fun getBinding(targetKey: String): MidiBinding? = bindings[targetKey]

    fun start() {
        val mm = midiManager ?: return
        if (!started) {
            started = true
            try {
                mm.registerDeviceCallback(deviceCallback, mainHandler)
            } catch (_: Throwable) {}
        }
        scanAndConnect()
    }

    fun scanAndConnect() {
        val mm = midiManager ?: run {
            notifyStatus()
            return
        }
        try {
            val infos = mm.devices
            for (info in infos) {
                openDeviceIfOutput(info)
            }
        } catch (_: Throwable) {}
        notifyStatus()
    }

    fun startLearn(targetKey: String, onLearned: (targetKey: String, binding: MidiBinding) -> Unit) {
        learningTargetKey = targetKey
        learnCallback = onLearned
    }

    fun cancelLearn() {
        learningTargetKey = null
        learnCallback = null
    }

    fun clearAllBindings() {
        bindings.clear()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
    }

    fun stop() {
        cancelLearn()
        val mm = midiManager
        if (started && mm != null) {
            try { mm.unregisterDeviceCallback(deviceCallback) } catch (_: Throwable) {}
        }
        started = false
        for (port in openPorts.values) {
            try { port.close() } catch (_: Throwable) {}
        }
        for (dev in openDevices.values) {
            try { dev.close() } catch (_: Throwable) {}
        }
        openPorts.clear()
        openDevices.clear()
        deviceNames.clear()
    }

    private fun openDeviceIfOutput(info: MidiDeviceInfo) {
        val mm = midiManager ?: return
        if (info.outputPortCount <= 0) return
        if (openDevices.containsKey(info.id)) return
        val name = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME)
            ?: info.properties.getString(MidiDeviceInfo.PROPERTY_PRODUCT)
            ?: "MIDI Device ${info.id}"
        try {
            mm.openDevice(info, { dev ->
                if (dev == null) return@openDevice
                try {
                    val port = dev.openOutputPort(0)
                    if (port != null) {
                        port.connect(midiReceiver)
                        openDevices[info.id] = dev
                        openPorts[info.id] = port
                        deviceNames[info.id] = name
                        notifyStatus()
                    } else {
                        dev.close()
                    }
                } catch (_: Throwable) {
                    try { dev.close() } catch (_: Throwable) {}
                }
            }, mainHandler)
        } catch (_: Throwable) {}
    }

    private fun notifyStatus() {
        val list = getConnectedDeviceNames()
        mainHandler.post { onStatusChanged(list) }
    }

    private fun parseMidiBytes(data: ByteArray, offset: Int, count: Int) {
        var i = offset
        val end = (offset + count).coerceAtMost(data.size)
        while (i < end) {
            val status = data[i].toInt() and 0xFF
            // Skip real-time / SysEx status bytes gracefully
            if (status >= 0xF8) {
                i++
                continue
            }
            val cmd = status and 0xF0
            if (cmd == 0xB0 && i + 2 < end) { // Control Change (fader/knob)
                val cc = data[i + 1].toInt() and 0x7F
                val value = data[i + 2].toInt() and 0x7F
                handleMidiEvent("CC", cc, value)
                i += 3
            } else if (cmd == 0x90 && i + 2 < end) { // Note On (button/pad)
                val note = data[i + 1].toInt() and 0x7F
                val vel = data[i + 2].toInt() and 0x7F
                if (vel > 0) {
                    handleMidiEvent("NOTE", note, vel)
                }
                i += 3
            } else if (cmd == 0x80 && i + 2 < end) { // Note Off
                i += 3
            } else if (cmd == 0xE0 && i + 2 < end) { // Pitch Bend
                i += 3
            } else if (cmd == 0xC0 || cmd == 0xD0) { // Program Change / Channel Pressure
                i += 2
            } else {
                i++
            }
        }
    }

    private fun handleMidiEvent(type: String, number: Int, rawValue: Int) {
        val summary = "$type $number = $rawValue"
        mainHandler.post { onMidiActivity(summary) }

        val learnKey = learningTargetKey
        if (learnKey != null) {
            // Only learn on Note On or meaningful CC movement
            val b = MidiBinding(type, number)
            bindings[learnKey] = b
            saveBinding(learnKey, b)
            val cb = learnCallback
            learningTargetKey = null
            learnCallback = null
            mainHandler.post { cb?.invoke(learnKey, b) }
            return
        }

        val norm = (rawValue / 127f).coerceIn(0f, 1f)
        for ((key, bind) in bindings) {
            if (bind.type == type && bind.number == number) {
                val target = TARGETS.firstOrNull { it.key == key }
                val isTrig = target?.isToggleOrTrigger == true
                if (isTrig && type == "CC" && rawValue < 64) {
                    // Ignore CC release (< 64) for toggle buttons
                    continue
                }
                mainHandler.post { onControlAction(key, norm, isTrig) }
            }
        }
    }

    private fun loadBindings() {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        for (t in TARGETS) {
            val saved = prefs.getString(t.key, null)
            if (!saved.isNullOrBlank()) {
                val parts = saved.split(":")
                if (parts.size == 2) {
                    val num = parts[1].toIntOrNull()
                    if (num != null && (parts[0] == "CC" || parts[0] == "NOTE")) {
                        bindings[t.key] = MidiBinding(parts[0], num.coerceIn(0, 127))
                    }
                }
            }
        }
    }

    private fun saveBinding(key: String, binding: MidiBinding) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(key, "${binding.type}:${binding.number}").apply()
    }
}
