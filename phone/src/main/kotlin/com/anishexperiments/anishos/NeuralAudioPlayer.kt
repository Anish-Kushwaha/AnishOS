package com.anishexperiments.anishos

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lightweight offline ambient synthesizer powering Cockpit's NEURAL AUDIO deck
 * (CYBER_RAIN, DATA_STREAM, DEEP_SPACE, LOFI_VOID) without large bundled MP3 files.
 */
object NeuralAudioPlayer {
    @Volatile var activeTrack: String? = null
        private set
    @Volatile private var running = false
    private var thread: Thread? = null

    fun toggle(track: String): String? {
        if (activeTrack == track && running) {
            stop()
            return null
        }
        stop()
        activeTrack = track
        running = true
        thread = Thread {
            val sr = 22050
            val bufSize = AudioTrack.getMinBufferSize(
                sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)
            val at = runCatching {
                AudioTrack.Builder()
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
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufSize)
                    .build()
            }.getOrNull() ?: run { running = false; activeTrack = null; return@Thread }

            val samples = ShortArray(1024)
            var phase = 0.0
            var brown = 0.0
            var t = 0
            runCatching {
                at.play()
                while (running) {
                    for (i in samples.indices) {
                        val v = when (track) {
                            "CYBER_RAIN" -> {
                                brown = (brown + (Random.nextDouble(-1.0, 1.0) * 0.045)) / 1.02
                                brown * 2200.0
                            }
                            "DATA_STREAM" -> {
                                phase += 2.0 * PI * (110.0 + (t % 22050 > 18000).let { if (it) 55.0 else 0.0 }) / sr
                                sin(phase) * 700.0 + Random.nextDouble(-1.0, 1.0) * 180.0
                            }
                            "DEEP_SPACE" -> {
                                phase += 2.0 * PI * 65.4 / sr
                                (sin(phase) + 0.45 * sin(phase * 1.5)) * 1200.0
                            }
                            else -> { // LOFI_VOID
                                brown = (brown + (Random.nextDouble(-1.0, 1.0) * 0.02)) / 1.015
                                phase += 2.0 * PI * 98.0 / sr
                                brown * 1400.0 + sin(phase) * 450.0
                            }
                        }
                        t++
                        samples[i] = v.toInt().coerceIn(-30000, 30000).toShort()
                    }
                    at.write(samples, 0, samples.size)
                }
            }
            runCatching { at.stop(); at.release() }
        }.also { it.isDaemon = true; it.start() }
        return activeTrack
    }

    fun stop() {
        running = false
        activeTrack = null
        thread?.interrupt()
        thread = null
    }
}
