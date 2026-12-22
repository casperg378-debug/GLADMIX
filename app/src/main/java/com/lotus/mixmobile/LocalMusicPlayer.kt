package com.lotus.mixmobile

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Plays local MP3/WAV/M4A/OGG karaoke & music files directly through GLADMIX's
 * native C++17 stereo 7-Band RBJ Biquad EQ (`NativeDsp`), bypassing Android's
 * restricted global Equalizer(0, 0).
 */
class LocalMusicPlayer(
    private val context: Context,
    private val channelProvider: () -> ChannelState,
    private val gainProvider: () -> Float,
    private val onStatusChange: (String, Boolean) -> Unit
) {
    @Volatile private var playThread: Thread? = null
    @Volatile private var stopRequested: Boolean = false
    @Volatile var isPaused: Boolean = false
    @Volatile var isPlaying: Boolean = false
    @Volatile var currentTitle: String = "Belum ada lagu"
    private var currentUri: Uri? = null

    fun playUri(uri: Uri) {
        stop()
        currentUri = uri
        currentTitle = queryDisplayName(uri)
        stopRequested = false
        isPaused = false
        isPlaying = true
        onStatusChange(currentTitle, true)

        val t = Thread({
            decodeAndPlay(uri)
        }, "GLADMIX-LocalMusic")
        playThread = t
        t.start()
    }

    fun togglePause(): Boolean {
        if (!isPlaying) {
            currentUri?.let { playUri(it) }
            return isPlaying
        }
        isPaused = !isPaused
        onStatusChange(if (isPaused) "Dijeda: $currentTitle" else currentTitle, !isPaused)
        return !isPaused
    }

    fun stop() {
        stopRequested = true
        isPaused = false
        val t = playThread
        playThread = null
        if (t != null && t.isAlive) {
            try { t.join(250L) } catch (_: Throwable) {}
        }
        isPlaying = false
        NativeDsp.resetMusic()
    }

    private fun queryDisplayName(uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) ?: "Lagu lokal" else "Lagu lokal"
            } ?: "Lagu lokal"
        } catch (_: Throwable) {
            uri.lastPathSegment ?: "Lagu lokal"
        }
    }

    private fun decodeAndPlay(uri: Uri) {
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        var track: AudioTrack? = null
        try {
            extractor = MediaExtractor()
            extractor.setDataSource(context, uri, null)
            var audioTrackIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    format = f
                    break
                }
            }
            if (audioTrackIdx < 0 || format == null) {
                onStatusChange("Format audio tidak didukung", false)
                return
            }
            extractor.selectTrack(audioTrackIdx)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return
            val sr = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2

            NativeDsp.initMusic(sr)
            NativeDsp.syncMusicEq(channelProvider())

            val minBuf = AudioTrack.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(8192)
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track.play()

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var sawInputEos = false
            var sawOutputEos = false
            var floatBuf = FloatArray(4096)
            var outShort = ShortArray(4096)

            while (!stopRequested && !sawOutputEos) {
                if (isPaused) {
                    try { Thread.sleep(40L) } catch (_: Throwable) {}
                    continue
                }

                if (!sawInputEos) {
                    val inIdx = codec.dequeueInputBuffer(10000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEos = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10000L)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.order(ByteOrder.LITTLE_ENDIAN)
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val shortCount = info.size / 2
                        val srcCh = channels.coerceAtLeast(1)
                        val frames = shortCount / srcCh
                        val needed = frames * 2
                        if (floatBuf.size < needed) {
                            floatBuf = FloatArray(needed)
                            outShort = ShortArray(needed)
                        }
                        if (srcCh == 1) {
                            for (i in 0 until frames) {
                                val s = outBuf.short / 32768f
                                floatBuf[i * 2] = s
                                floatBuf[i * 2 + 1] = s
                            }
                        } else {
                            for (i in 0 until frames) {
                                floatBuf[i * 2] = outBuf.short / 32768f
                                floatBuf[i * 2 + 1] = outBuf.short / 32768f
                                // Skip any extra channels beyond stereo
                                for (k in 2 until srcCh) outBuf.short
                            }
                        }
                        val ch = channelProvider()
                        val preampLin = Math.pow(10.0, (ch.inputGainDb / 20.0)).toFloat()
                        val g = (gainProvider() * preampLin).coerceIn(0f, 1.8f)
                        NativeDsp.processMusicStereo(
                            floatBuf,
                            frames,
                            g,
                            ch.eqEnabled,
                            ch.musicVocalCut,
                            ch.musicBassPunch,
                            ch.musicStereoWidth
                        )
                        for (i in 0 until needed) {
                            val clamped = (floatBuf[i] * 32767f).roundToInt().coerceIn(-32768, 32767)
                            outShort[i] = clamped.toShort()
                        }
                        track.write(outShort, 0, needed)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        sawOutputEos = true
                    }
                }
            }
        } catch (_: Throwable) {
            if (!stopRequested) onStatusChange("Gagal memutar file audio", false)
        } finally {
            try { codec?.stop() } catch (_: Throwable) {}
            try { codec?.release() } catch (_: Throwable) {}
            try { extractor?.release() } catch (_: Throwable) {}
            try { track?.stop() } catch (_: Throwable) {}
            try { track?.release() } catch (_: Throwable) {}
            if (!stopRequested) {
                isPlaying = false
                onStatusChange("Selesai: $currentTitle", false)
            }
        }
    }
}
