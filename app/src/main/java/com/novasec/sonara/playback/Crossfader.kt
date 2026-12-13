package com.novasec.sonara.playback

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import com.novasec.sonara.data.Settings
import com.novasec.sonara.data.Song
import com.novasec.sonara.util.AudioMix
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Crossfade with real overlap. When a song nears its end, the rest of it moves to a second,
 * silent-to-the-system "tail" player that fades out, while the main player (the one the lock
 * screen and notification follow) jumps to the next song and fades in.
 */
@OptIn(UnstableApi::class)
class Crossfader(
    private val context: Context,
    private val main: ExoPlayer,
    private val scope: CoroutineScope,
    private val renderers: RenderersFactory,
    private val settings: () -> Settings,
    private val songOf: (MediaItem?) -> Song?,
    private val sleepGain: () -> Float,
) {
    /** The main player's share of the volume; the sleep timer multiplies by this. */
    var mainGain = 1f
        private set

    private var tail: ExoPlayer? = null
    private var fadeJob: Job? = null
    private var ourTransition = false

    val fading: Boolean get() = fadeJob?.isActive == true

    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) cancel() // paused by the listener, a call, or unplugged headphones
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (ourTransition) ourTransition = false
            else if (fading) cancel() // the listener skipped during a fade
        }
    }

    fun start() {
        main.addListener(listener)
        scope.launch {
            while (isActive) {
                delay(if (main.isPlaying) 150 else 1000)
                runCatching { check() }
            }
        }
    }

    private fun check() {
        if (fading || !main.isPlaying) return
        val s = settings()
        val ms = s.crossfadeSec * 1000L
        if (ms <= 0) return
        val cur = main.currentMediaItem ?: return
        val nextIndex = main.nextMediaItemIndex
        val next = if (nextIndex != C.INDEX_UNSET) main.getMediaItemAt(nextIndex) else null
        // Streams and live radio change the plain way: reopening a stream for an overlap isn't reliable.
        if (cur.isOnline || next?.isOnline == true) return
        val curSong = songOf(cur)
        val nextSong = songOf(next)
        val duration = main.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: curSong?.durationMs ?: 0L
        val sameAlbumInOrder = curSong != null && nextSong != null &&
            curSong.albumId == nextSong.albumId && curSong.track > 0 && nextSong.track > curSong.track
        val input = AudioMix.CrossfadeInput(
            crossfadeMs = ms,
            durationMs = duration,
            positionMs = main.currentPosition,
            nextDurationMs = nextSong?.durationMs ?: 0L,
            hasNext = next != null,
            repeatOne = main.repeatMode == Player.REPEAT_MODE_ONE,
            stopAfterCurrent = main.pauseAtEndOfMediaItems ||
                (PlayerExtras.stopAfterQueue.value && main.currentMediaItemIndex == main.mediaItemCount - 1),
            sameAlbumInOrder = sameAlbumInOrder,
            skipAlbums = s.crossfadeSkipAlbums,
        )
        if (AudioMix.shouldStartCrossfade(input)) begin(cur, AudioMix.fadeLength(ms, duration - main.currentPosition))
    }

    private fun buildTail(): ExoPlayer = ExoPlayer.Builder(context, renderers)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            /* handleAudioFocus = */ false, // the main player owns audio focus
        )
        .build()

    private fun begin(current: MediaItem, fadeMs: Long) {
        val t = tail ?: buildTail().also { tail = it }
        val gain = sleepGain()
        t.audioSessionId = main.audioSessionId // so the equalizer shapes the tail too
        t.playbackParameters = main.playbackParameters
        t.volume = 0f
        t.setMediaItem(current, main.currentPosition + 120)
        t.prepare()
        t.play()
        fadeJob = scope.launch {
            val ready = withTimeoutOrNull(1_500) {
                while (!t.isPlaying) delay(10)
                true
            }
            if (ready == null) { // couldn't start the tail in time: let the songs change the normal way
                t.stop()
                return@launch
            }
            t.volume = gain
            mainGain = 0f
            main.volume = 0f
            ourTransition = true
            main.seekToNextMediaItem()
            Log.i(TAG, "Crossfade started: ${fadeMs} ms")
            val startAt = SystemClock.elapsedRealtime()
            while (isActive) {
                val p = (SystemClock.elapsedRealtime() - startAt).toFloat() / fadeMs
                val (outGain, inGain) = AudioMix.crossfadeGains(p)
                val g = sleepGain()
                t.volume = outGain * g
                mainGain = inGain
                main.volume = inGain * g
                if (p >= 1f) break
                delay(40)
            }
            t.stop()
            mainGain = 1f
            main.volume = sleepGain()
            Log.i(TAG, "Crossfade finished")
        }
    }

    fun cancel() {
        val job = fadeJob ?: return
        fadeJob = null
        job.cancel()
        tail?.stop()
        ourTransition = false
        mainGain = 1f
        main.volume = sleepGain()
    }

    fun release() {
        cancel()
        main.removeListener(listener)
        tail?.release()
        tail = null
    }

    companion object {
        const val TAG = "SonaraCrossfade"
    }
}
