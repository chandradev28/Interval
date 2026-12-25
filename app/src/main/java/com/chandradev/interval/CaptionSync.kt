package com.chandradev.interval

import androidx.media3.common.C
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import kotlin.math.abs

internal fun confidentOffset(samples: List<Int>, thorough: Boolean, tolerance: Int): Int? {
    val required = if (thorough) 4 else 2
    if (samples.size < required) return null
    val median = samples.sorted()[samples.size / 2]
    if (samples.count { abs(it - median) <= 350 } < required) return null
    return if (abs(median) <= tolerance) 0 else median
}

// Compare activity near multiple cue starts. Reject weak or ambiguous peaks (music, silence).
internal fun matchAudio(starts: List<Long>, activity: Map<Long, Boolean>): Int? {
    if (starts.size < 6 || activity.size < 120) return null
    val scores = (-40..40).associateWith { shift ->
        starts.count { start ->
            val at = start / 100 + shift
            activity[at-2] == false && activity[at] == true
        }
    }
    val best = scores.maxBy { it.value }
    if (best.value < 5 || best.value * 2 < starts.size) return null
    if (scores.any { abs(it.key - best.key) > 3 && it.value >= best.value - 1 }) return null
    return best.key * 100
}

// PCM from playback only. Retain two minutes of on/off activity, never samples or microphone data.
internal class AudioActivity : TeeAudioProcessor.AudioBufferSink {
    @Volatile var enabled = false
    @Volatile var position = 0L
    private val bins = linkedMapOf<Long, Boolean>()
    private var samples = 0
    private var count = 0
    private var energy = 0L
    private var bucket = -1L
    @Synchronized fun snapshot() = bins.toMap()
    @Synchronized override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        samples = if (encoding == C.ENCODING_PCM_16BIT) sampleRateHz * channelCount / 10 else 0
        count = 0
        energy = 0
        bucket = -1L
        bins.clear()
    }
    override fun handleBuffer(buffer: ByteBuffer) {
        if (!enabled || samples == 0) { bucket = -1L; return }
        if (bucket < 0) bucket = position / 100
        val bytes = buffer.duplicate().order(java.nio.ByteOrder.LITTLE_ENDIAN)
        while (bytes.remaining() >= 2) {
            val v = bytes.short.toInt()
            energy += v * v
            if (++count == samples) {
                synchronized(this) {
                    bins[bucket++] = energy / samples > 320L * 320
                    if (bins.size > 1200) bins.remove(bins.keys.first())
                }
                count = 0
                energy = 0
            }
        }
    }
}
