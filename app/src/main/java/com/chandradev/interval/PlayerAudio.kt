package com.chandradev.interval

import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.C
import java.nio.ByteBuffer
import kotlin.math.*

internal data class AudioMix(val delayMs: Int = 0, val db: Int = 0, val night: Int = 0) {
    val gain = 10.0.pow(db / 20.0)
    val compression = listOf(0.0, .25, .5, .75)[night]
    fun positionUs(clock: Long) = if (clock == Long.MIN_VALUE) clock else (clock + delayMs * 1000L).coerceAtLeast(0)
    fun sample(raw: Int, peak: Double): Int {
        val factor = gain * (1 + compression * 2) / (1 + compression * 4 * peak)
        return (raw * factor).roundToInt().coerceIn(-32768, 32767)
    }
}

// Linked channels keep the stereo image stable. Fast attack, slow release for quieter dialogue.
internal class PlayerAudio : BaseAudioProcessor() {
    @Volatile var mix = AudioMix()
    private var peak = 0.0
    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioFormat.NOT_SET
    override fun onFlush() { peak = 0.0 }
    override fun queueInput(inputBuffer: ByteBuffer) {
        val settings = mix
        val out = replaceOutputBuffer(inputBuffer.remaining())
        if (settings.db == 0 && settings.night == 0) {
            out.put(inputBuffer)
        } else {
            val channels = inputAudioFormat.channelCount
            val release = exp(-1.0 / (.20 * inputAudioFormat.sampleRate))
            while (inputBuffer.remaining() >= channels * 2) {
                peak *= release
                for (i in 0 until channels) {
                    peak = max(peak, abs(inputBuffer.getShort(inputBuffer.position() + 2*i).toInt()) / 32768.0)
                }
                repeat(channels) { out.putShort(settings.sample(inputBuffer.short.toInt(), peak).toShort()) }
            }
        }
        out.flip()
    }
}
