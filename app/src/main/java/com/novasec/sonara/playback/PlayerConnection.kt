package com.novasec.sonara.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.novasec.sonara.data.LibraryRepository
import com.novasec.sonara.data.OnlineRepository
import com.novasec.sonara.online.OnlineTrack
import com.novasec.sonara.data.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

/** One row of the queue: a song on the phone ([songId]) or an online track or station. */
data class QueueEntry(
    val key: String,
    val songId: Long?,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val durationMs: Long,
)

data class PlayerState(
    val connected: Boolean = false,
    /** The current song's library id; null for online tracks and stations. */
    val currentId: Long? = null,
    /** The current item's media id: a library id as text, or "net:source:id" for online items. */
    val currentKey: String? = null,
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val playWhenReady: Boolean = false,
    val durationMs: Long = 0,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val speed: Float = 1f,
    val queue: List<QueueEntry> = emptyList(),
    val title: String = "",
    val artist: String = "",
    val artworkUrl: String? = null,
    val isOnline: Boolean = false,
    /** A live radio station: no length, no seeking. */
    val isLive: Boolean = false,
    val error: String? = null,
) {
    val hasMedia: Boolean get() = currentKey != null
}

/** The UI's handle on playback: a MediaController connected to [PlaybackService]. */
class PlayerConnection(
    private val context: Context,
    private val libraryRepo: LibraryRepository,
    private val online: OnlineRepository,
    private val scope: CoroutineScope,
) {
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()
    val shuffle: StateFlow<Boolean> = PlayerExtras.shuffle.asStateFlow()
    private var users = 0

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            val onlineItem = controller?.currentMediaItem?.isOnline == true
            val msg = when {
                onlineItem && error.errorCode in 2000..2999 -> "Couldn't stream this. Check your connection, or it may be offline right now."
                onlineItem -> "This stream couldn't be played."
                else -> error.localizedMessage ?: "This song can't be played"
            }
            _state.value = _state.value.copy(error = msg)
        }
    }

    fun connect() {
        users++
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val f = MediaController.Builder(context, token).buildAsync()
        future = f
        f.addListener({
            val c = runCatching { f.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(listener)
            refresh()
        }, ContextCompat.getMainExecutor(context))
    }

    fun disconnect() {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
        _state.value = _state.value.copy(connected = false)
    }

    private fun refresh() {
        val c = controller ?: return
        val md = c.mediaMetadata
        val lib = libraryRepo.library.value
        val queue = (0 until c.mediaItemCount).map { i ->
            val item = c.getMediaItemAt(i)
            val id = item.mediaId.toLongOrNull()
            val song = id?.let { lib.song(it) }
            val m = item.mediaMetadata
            QueueEntry(
                key = item.mediaId,
                songId = id,
                title = song?.title ?: m.title?.toString().orEmpty(),
                artist = song?.artist ?: m.artist?.toString().orEmpty(),
                artworkUrl = if (song == null) m.artworkUri?.toString() else null,
                durationMs = song?.durationMs ?: (m.durationMs ?: 0L),
            )
        }
        val item = c.currentMediaItem
        val cur = item?.mediaId?.toLongOrNull()
        val libSong = cur?.let { lib.song(it) }
        val live = item?.isLive == true
        val dur = if (live) 0L else c.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: libSong?.durationMs ?: (md.durationMs ?: 0L)
        _state.value = PlayerState(
            connected = true,
            currentId = cur,
            currentKey = item?.mediaId,
            currentIndex = c.currentMediaItemIndex,
            isPlaying = c.isPlaying,
            buffering = c.playbackState == Player.STATE_BUFFERING,
            playWhenReady = c.playWhenReady,
            durationMs = dur,
            repeatMode = c.repeatMode,
            speed = c.playbackParameters.speed,
            queue = queue,
            title = md.title?.toString() ?: libSong?.title ?: "",
            artist = md.artist?.toString() ?: libSong?.artist ?: "",
            artworkUrl = if (libSong == null) (md.artworkUri ?: item?.mediaMetadata?.artworkUri)?.toString() else null,
            isOnline = item?.isOnline == true,
            isLive = live,
            error = _state.value.error,
        )
    }

    val position: Long get() = controller?.currentPosition ?: 0L
    val bufferedPosition: Long get() = controller?.bufferedPosition ?: 0L

    fun clearError() { _state.value = _state.value.copy(error = null) }

    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else {
            connect()
            future?.addListener({ controller?.let(block) }, ContextCompat.getMainExecutor(context))
        }
    }

    private fun MediaController.ensurePlay() {
        if (playbackState == Player.STATE_IDLE) prepare()
        if (playbackState == Player.STATE_ENDED) seekToDefaultPosition()
        play()
    }

    /** Replaces the queue with [songs] and starts at [startIndex]. */
    fun play(songs: List<Song>, startIndex: Int = 0, source: String = "", shuffle: Boolean = false) {
        if (songs.isEmpty()) return
        withController { c ->
            var list = songs
            var start = startIndex.coerceIn(0, songs.lastIndex)
            PlayerExtras.orderBeforeShuffle = songs.map { it.id }
            if (shuffle) {
                val first = if (startIndex in songs.indices && startIndex != 0) songs[startIndex] else songs[Random.nextInt(songs.size)]
                list = listOf(first) + com.novasec.sonara.util.ShuffleLogic.smartShuffle(songs - first, { it.artist })
                start = 0
            }
            PlayerExtras.shuffle.value = shuffle
            PlayerExtras.source.value = source
            c.setMediaItems(list.map { it.toMediaItem() }, start, 0L)
            c.prepare()
            c.play()
        }
    }

    /** Replaces the queue with online tracks or stations and starts at [startIndex]. */
    fun playOnline(tracks: List<OnlineTrack>, startIndex: Int = 0, source: String) {
        if (tracks.isEmpty()) return
        online.remember(tracks)
        val start = startIndex.coerceIn(0, tracks.lastIndex)
        online.reportRadioPlay(tracks[start])
        withController { c ->
            PlayerExtras.orderBeforeShuffle = emptyList()
            PlayerExtras.shuffle.value = false
            PlayerExtras.source.value = source
            c.setMediaItems(tracks.map { it.toMediaItem() }, start, 0L)
            c.prepare()
            c.play()
        }
    }

    fun playOnlineNext(tracks: List<OnlineTrack>) = withController { c ->
        online.remember(tracks)
        if (c.mediaItemCount == 0) { playOnline(tracks, 0, tracks.first().source.label); return@withController }
        val at = (c.currentMediaItemIndex + 1).coerceAtMost(c.mediaItemCount)
        c.addMediaItems(at, tracks.map { it.toMediaItem() })
    }

    fun addOnlineToQueue(tracks: List<OnlineTrack>) = withController { c ->
        online.remember(tracks)
        if (c.mediaItemCount == 0) { playOnline(tracks, 0, tracks.first().source.label); return@withController }
        c.addMediaItems(tracks.map { it.toMediaItem() })
    }

    fun shuffleAll(songs: List<Song>, source: String) = play(songs, Random.nextInt(songs.size.coerceAtLeast(1)), source, shuffle = true)

    fun playNext(songs: List<Song>) = withController { c ->
        if (c.mediaItemCount == 0) { play(songs); return@withController }
        val at = (c.currentMediaItemIndex + 1).coerceAtMost(c.mediaItemCount)
        c.addMediaItems(at, songs.map { it.toMediaItem() })
    }

    fun addToQueue(songs: List<Song>) = withController { c ->
        if (c.mediaItemCount == 0) { play(songs); return@withController }
        c.addMediaItems(songs.map { it.toMediaItem() })
    }

    fun toggle() = withController { c -> if (c.isPlaying) c.pause() else c.ensurePlay() }
    fun playPause(play: Boolean) = withController { c -> if (play) c.ensurePlay() else c.pause() }
    fun next() = withController { it.seekToNext() }
    fun previous() = withController { it.seekToPrevious() }
    fun seekTo(ms: Long) = withController { it.seekTo(ms) }
    fun skipTo(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount) { c.seekToDefaultPosition(index); c.ensurePlay() }
    }
    fun removeAt(index: Int) = withController { c -> if (index in 0 until c.mediaItemCount) c.removeMediaItem(index) }
    fun move(from: Int, to: Int) = withController { c ->
        if (from in 0 until c.mediaItemCount && to in 0 until c.mediaItemCount && from != to) c.moveMediaItem(from, to)
    }
    fun clearUpcoming() = withController { c ->
        val i = c.currentMediaItemIndex
        if (i + 1 < c.mediaItemCount) c.removeMediaItems(i + 1, c.mediaItemCount)
    }
    fun setShuffle(on: Boolean) = withController { c -> QueueOps.setShuffle(c, on, libraryRepo.library.value) }
    fun toggleShuffle() = setShuffle(!PlayerExtras.shuffle.value)
    fun cycleRepeat() = withController { c ->
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
    fun setSpeed(speed: Float) = withController { it.setPlaybackSpeed(speed) }

    fun setSleepTimer(minutes: Int?) {
        PlayerExtras.sleepAt.value = minutes?.let { System.currentTimeMillis() + it * 60_000L }
        if (minutes != null) {
            PlayerExtras.stopAfterCurrent.value = false
            PlayerExtras.stopAfterQueue.value = false
        }
    }

    fun setStopAfterCurrent(on: Boolean) {
        PlayerExtras.stopAfterCurrent.value = on
        if (on) {
            PlayerExtras.sleepAt.value = null
            PlayerExtras.stopAfterQueue.value = false
        }
    }

    /** Pause when the last song in the queue ends. */
    fun setStopAfterQueue(on: Boolean) {
        PlayerExtras.stopAfterQueue.value = on
        if (on) {
            PlayerExtras.sleepAt.value = null
            PlayerExtras.stopAfterCurrent.value = false
        }
    }
}
