package com.lotus.mixmobile

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.os.Build
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Real-time 1024-point FFT + RMS analyzer driven by Android 10+ AudioPlaybackCapture.
 * Reads raw PCM stereo audio directly from YouTube WebView / media playback,
 * bypassing OEM ROM blocks on Visualizer(0).
 */
class PlaybackRtaAnalyzer {

    val bandLevels = FloatArray(7)

    @Volatile var rmsLevel: Float = 0f
        private set

    @Volatile var isRunning: Boolean = false
        private set

    @Volatile var lastFrameMs: Long = 0L
        private set

    @Volatile var hasAudioSignal: Boolean = false
        private set

    private var captureThread: Thread? = null
    private var audioRecord: AudioRecord? = null
    private var projection: MediaProjection? = null

    private val fftSize = 1024
    private val hann = FloatArray(fftSize) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (fftSize - 1)))).toFloat()
    }
    private val real = DoubleArray(fftSize)
    private val imag = DoubleArray(fftSize)
    private val smoothBands = FloatArray(7)

    @SuppressLint("MissingPermission")
    fun start(mediaProjection: MediaProjection, requestedSampleRate: Int = 48000): Boolean {
        stop()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false

        val sr = if (requestedSampleRate in 16000..96000) requestedSampleRate else 48000
        return try {
            val cfg = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()

            val fmt = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sr)
                .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                .build()

            val minBuf = AudioRecord.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_IN_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(fftSize * 4)

            val rec = AudioRecord.Builder()
                .setAudioPlaybackCaptureConfig(cfg)
                .setAudioFormat(fmt)
                .setBufferSizeInBytes(minBuf * 2)
                .build()

            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                return false
            }

            projection = mediaProjection
            audioRecord = rec
            isRunning = true
            hasAudioSignal = false
            lastFrameMs = System.currentTimeMillis()
            rec.startRecording()

            captureThread = Thread({
                runCaptureLoop(rec, sr)
            }, "GLADMIX-PlaybackRTA").apply {
                priority = Thread.NORM_PRIORITY + 1
                start()
            }
            true
        } catch (_: Throwable) {
            stop()
            false
        }
    }

    fun stop() {
        isRunning = false
        try {
            audioRecord?.stop()
        } catch (_: Throwable) {}
        try {
            captureThread?.join(350L)
        } catch (_: Throwable) {}
        captureThread = null
        try {
            audioRecord?.release()
        } catch (_: Throwable) {}
        audioRecord = null
        try {
            projection?.stop()
        } catch (_: Throwable) {}
        projection = null
        rmsLevel = 0f
        hasAudioSignal = false
        for (i in smoothBands.indices) {
            smoothBands[i] = 0f
            bandLevels[i] = 0f
        }
    }

    private fun runCaptureLoop(rec: AudioRecord, sr: Int) {
        val pcm = ShortArray(fftSize * 2) // interleaved L, R
        val mono = FloatArray(fftSize)
        var monoPos = 0
        val edges = doubleArrayOf(20.0, 95.0, 220.0, 500.0, 1250.0, 3200.0, 6800.0, 18000.0)
        val bandScale = doubleArrayOf(0.85, 0.95, 1.05, 1.15, 1.35, 1.65, 2.05)
        val binHz = sr.toDouble() / fftSize.toDouble()

        while (isRunning) {
            val read = try {
                rec.read(pcm, 0, pcm.size)
            } catch (_: Throwable) {
                break
            }
            if (read <= 0) {
                try { Thread.sleep(10L) } catch (_: InterruptedException) { break }
                continue
            }

            val frames = read / 2
            var sumSq = 0.0
            var peak = 0f
            for (i in 0 until frames) {
                val l = pcm[i * 2] / 32768f
                val r = pcm[i * 2 + 1] / 32768f
                val m = (l + r) * 0.5f
                val a = abs(m)
                if (a > peak) peak = a
                sumSq += (m * m).toDouble()

                mono[monoPos++] = m
                if (monoPos >= fftSize) {
                    monoPos = 0
                    computeFftFrame(mono, binHz, edges, bandScale)
                }
            }

            val rms = sqrt(sumSq / frames.coerceAtLeast(1)).toFloat()
            val targetRms = (rms * 1.45f + peak * 0.25f).coerceIn(0f, 1.0f)
            rmsLevel = if (targetRms > rmsLevel) {
                rmsLevel * 0.30f + targetRms * 0.70f
            } else {
                rmsLevel * 0.78f + targetRms * 0.22f
            }
            lastFrameMs = System.currentTimeMillis()
            if (targetRms > 0.008f) {
                hasAudioSignal = true
            }
        }
    }

    private fun computeFftFrame(
        mono: FloatArray,
        binHz: Double,
        edges: DoubleArray,
        bandScale: DoubleArray
    ) {
        for (i in 0 until fftSize) {
            real[i] = (mono[i] * hann[i]).toDouble()
            imag[i] = 0.0
        }
        fftRadix2(real, imag)

        val peaks = DoubleArray(7)
        val half = fftSize / 2
        for (k in 1 until half) {
            val mag = hypot(real[k], imag[k]) / (fftSize * 0.25)
            val freq = k * binHz
            for (j in 0..6) {
                if (freq >= edges[j] && freq < edges[j + 1]) {
                    if (mag > peaks[j]) peaks[j] = mag
                    break
                }
            }
        }

        for (j in 0..6) {
            // Musical log scaling mapping ~-48 dB..0 dB nicely onto 0..1
            val v = (log10(1.0 + peaks[j] * bandScale[j] * 14.0) / 1.38).toFloat().coerceIn(0f, 1f)
            val prev = smoothBands[j]
            val next = if (v > prev) {
                prev * 0.22f + v * 0.78f
            } else {
                prev * 0.72f + v * 0.28f
            }
            smoothBands[j] = next
            bandLevels[j] = next
        }
    }

    private fun fftRadix2(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wlenRe = cos(ang)
            val wlenIm = sin(ang)
            var i = 0
            while (i < n) {
                var wRe = 1.0
                var wIm = 0.0
                val half = len shr 1
                for (k in 0 until half) {
                    val uRe = re[i + k]
                    val uIm = im[i + k]
                    val vRe = re[i + k + half] * wRe - im[i + k + half] * wIm
                    val vIm = re[i + k + half] * wIm + im[i + k + half] * wRe
                    re[i + k] = uRe + vRe
                    im[i + k] = uIm + vIm
                    re[i + k + half] = uRe - vRe
                    im[i + k + half] = uIm - vIm
                    val nextWRe = wRe * wlenRe - wIm * wlenIm
                    wIm = wRe * wlenIm + wIm * wlenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }
    }
}
