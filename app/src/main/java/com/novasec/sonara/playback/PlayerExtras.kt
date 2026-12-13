package com.novasec.sonara.playback

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Playback state shared between the UI and [PlaybackService]. Both run in the same process,
 * so plain state flows keep them in step without extra session commands.
 */
object PlayerExtras {
    /** Wall-clock time (ms) at which the sleep timer pauses playback, or null when off. */
    val sleepAt = MutableStateFlow<Long?>(null)

    /** Pause when the current song ends (also used by the "end of song" sleep timer). */
    val stopAfterCurrent = MutableStateFlow(false)

    /** Pause when the last song in the queue ends. */
    val stopAfterQueue = MutableStateFlow(false)

    /** Elapsed-realtime (ms) when a gentle start began; the service raises the volume over 30 s. */
    val fadeInFrom = MutableStateFlow<Long?>(null)

    /** SONARA's own shuffle: the queue is reordered physically so "Play next" stays truthful. */
    val shuffle = MutableStateFlow(false)

    /** Queue order before shuffle was turned on, so turning it off restores it. */
    @Volatile var orderBeforeShuffle: List<Long> = emptyList()

    /** Where the queue came from, for the "Playing from" line. */
    val source = MutableStateFlow("")

    /** Which sound effects the phone offers, published by [PlaybackService] once attached. */
    val effects = MutableStateFlow(EffectSupport())
}
