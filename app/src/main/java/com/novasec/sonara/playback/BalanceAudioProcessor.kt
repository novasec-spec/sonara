package com.novasec.sonara.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.novasec.sonara.util.AudioMix
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Balance and mono settings, shared by every player SONARA runs (the main one and the crossfade tail). */
object AudioMixState {
    @Volatile var leftGain = 1f
        private set
    @Volatile var rightGain = 1f
        private set
    @Volatile var mono = false
        private set

    fun set(balance: Float, monoAudio: Boolean) {
        val (l, r) = AudioMix.balanceGains(balance)
        leftGain = l
        rightGain = r
        mono = monoAudio
    }
}

/**
 * Applies left-right balance and mono to stereo 16-bit audio before it reaches the speaker.
 * Mono and other formats pass through untouched.
 */
@OptIn(UnstableApi::class)
class BalanceAudioProcessor : BaseAudioProcessor() {

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val out = replaceOutputBuffer(remaining)
        val lg = AudioMixState.leftGain
        val rg = AudioMixState.rightGain
        val mono = AudioMixState.mono
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        if (lg == 1f && rg == 1f && !mono) {
            out.put(input)
        } else {
            // Same maths as AudioMix.mixFrame, written out so no objects are made per sample.
            while (input.remaining() >= 4) {
                var lf = input.short.toFloat()
                var rf = input.short.toFloat()
                if (mono) {
                    val m = (lf + rf) / 2f
                    lf = m; rf = m
                }
                out.putShort(AudioMix.clip16(lf * lg))
                out.putShort(AudioMix.clip16(rf * rg))
            }
            if (input.hasRemaining()) out.put(input)
        }
        out.flip()
    }
}
