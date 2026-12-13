package com.novasec.sonara.playback

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.novasec.sonara.container
import com.novasec.sonara.data.Song
import com.novasec.sonara.hasAudioPermission
import com.novasec.sonara.util.ScheduleSource
import com.novasec.sonara.util.ShuffleLogic
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Starts music without the app on screen: used by scheduled playback, widgets and home
 * screen shortcuts. It talks to [PlaybackService] through a MediaController, like the app does.
 */
object QuickPlay {

    /** What to play. [SONG] plays the recently played list starting from one song. */
    enum class What { RESUME, SHUFFLE_ALL, FAVORITES, PLAYLIST, SONG }

    fun from(source: ScheduleSource): What = when (source) {
        ScheduleSource.RESUME -> What.RESUME
        ScheduleSource.SHUFFLE_ALL -> What.SHUFFLE_ALL
        ScheduleSource.FAVORITES -> What.FAVORITES
        ScheduleSource.PLAYLIST -> What.PLAYLIST
    }

    /**
     * Plays [what]. Returns false when there was nothing to play (no songs, no permission,
     * or the player service couldn't be reached), so the caller can open the app instead.
     */
    suspend fun run(
        context: Context,
        what: What,
        playlistId: Long = 0L,
        songId: Long = -1L,
        gentle: Boolean = false,
    ): Boolean {
        val app = context.applicationContext
        if (!hasAudioPermission(app)) return false
        val c = app.container
        val lib = c.library.ensureLoaded()
        if (lib.songs.isEmpty()) return false

        var shuffle = false
        var source = ""
        var start = 0
        var position = 0L
        val songs: List<Song> = when (what) {
            What.RESUME -> {
                val saved = c.settings.loadQueue()
                val list = saved?.songIds?.mapNotNull { lib.song(it) }.orEmpty()
                if (list.isEmpty()) {
                    shuffle = true; source = "All songs"; lib.songs
                } else {
                    val currentId = saved?.songIds?.getOrNull(saved.index)
                    start = list.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
                    if (list[start].id == currentId) position = saved!!.positionMs
                    shuffle = saved?.shuffle == true
                    list
                }
            }
            What.SHUFFLE_ALL -> { shuffle = true; source = "All songs"; lib.songs }
            What.FAVORITES -> {
                source = "Favorites"
                c.db.favorites().ids().first().mapNotNull { lib.song(it) }
            }
            What.PLAYLIST -> {
                source = c.db.playlists().playlist(playlistId).first()?.name ?: "Playlist"
                c.db.playlists().songIdsNow(playlistId).mapNotNull { lib.song(it) }
            }
            What.SONG -> {
                source = "Recently played"
                val recent = c.db.stats().recent(50).first().mapNotNull { lib.song(it.songId) }
                val first = lib.song(songId)
                when {
                    first == null -> recent
                    else -> listOf(first) + recent.filter { it.id != songId }
                }
            }
        }
        if (songs.isEmpty()) return false

        val list = if (shuffle && what != What.RESUME) {
            val first = songs.random()
            listOf(first) + ShuffleLogic.smartShuffle(songs - first, { it.artist })
        } else songs

        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val controller = withTimeoutOrNull(8_000) { MediaController.Builder(app, token).buildAsync().await() } ?: return false
        try {
            PlayerExtras.orderBeforeShuffle = songs.map { it.id }
            PlayerExtras.shuffle.value = shuffle
            if (source.isNotEmpty() || what != What.RESUME) PlayerExtras.source.value = source
            PlayerExtras.fadeInFrom.value = if (gentle) SystemClock.elapsedRealtime() else null
            controller.setMediaItems(list.map { it.toMediaItem() }, start.coerceIn(0, list.lastIndex), position)
            controller.prepare()
            controller.play()
            // Give the commands time to reach the service before this connection closes.
            delay(800)
            return controller.playWhenReady || controller.playbackState != Player.STATE_IDLE
        } finally {
            controller.release()
        }
    }
}
