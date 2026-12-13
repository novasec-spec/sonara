package com.novasec.sonara.util

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Pure audio-mixing maths, kept apart from Android so it can be unit tested. */
object AudioMix {

    /** Left and right gains for a balance from -1 (left only) to 1 (right only). The centred side stays at full level. */
    fun balanceGains(balance: Float): Pair<Float, Float> {
        val b = balance.coerceIn(-1f, 1f)
        val left = if (b > 0f) 1f - b else 1f
        val right = if (b < 0f) 1f + b else 1f
        return left to right
    }

    /** Mixes one interleaved stereo 16-bit frame. Returns the new left and right samples. */
    fun mixFrame(l: Short, r: Short, leftGain: Float, rightGain: Float, mono: Boolean): Pair<Short, Short> {
        var lf = l.toFloat()
        var rf = r.toFloat()
        if (mono) {
            val m = (lf + rf) / 2f
            lf = m; rf = m
        }
        return clip16(lf * leftGain) to clip16(rf * rightGain)
    }

    fun clip16(v: Float): Short = v.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

    /**
     * Equal-power fade: at [progress] 0 the old song is at full level and the new one silent,
     * at 1 the reverse. Equal power keeps the overall loudness steady through the overlap.
     */
    fun crossfadeGains(progress: Float): Pair<Float, Float> {
        val p = progress.coerceIn(0f, 1f)
        val out = cos(p * PI / 2).toFloat()
        val inn = sin(p * PI / 2).toFloat()
        return out to inn
    }

    data class CrossfadeInput(
        val crossfadeMs: Long,
        val durationMs: Long,
        val positionMs: Long,
        val nextDurationMs: Long,
        val hasNext: Boolean,
        val repeatOne: Boolean,
        val stopAfterCurrent: Boolean,
        val sameAlbumInOrder: Boolean,
        val skipAlbums: Boolean,
    )

    /** True when it's time to start overlapping the current song with the next one. */
    fun shouldStartCrossfade(i: CrossfadeInput): Boolean {
        if (i.crossfadeMs <= 0 || !i.hasNext || i.repeatOne || i.stopAfterCurrent) return false
        if (i.durationMs <= 0) return false
        if (i.skipAlbums && i.sameAlbumInOrder) return false
        // Short clips don't get crossfaded: the fade would eat most of the song.
        if (i.durationMs < i.crossfadeMs * 3 || (i.nextDurationMs in 1 until i.crossfadeMs * 3)) return false
        val remaining = i.durationMs - i.positionMs
        return remaining in 1..i.crossfadeMs
    }

    /** Fade length to use when the song is already closer to its end than the full crossfade. */
    fun fadeLength(crossfadeMs: Long, remainingMs: Long): Long = minOf(crossfadeMs, remainingMs).coerceAtLeast(300L)
}
