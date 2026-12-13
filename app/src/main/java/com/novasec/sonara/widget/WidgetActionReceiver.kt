package com.novasec.sonara.widget

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.novasec.sonara.container
import com.novasec.sonara.playback.PlaybackService
import com.novasec.sonara.playback.QuickPlay
import android.net.Uri
import com.novasec.sonara.playback.toMediaItem
import com.novasec.sonara.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Handles the widget buttons. It connects to the player service the same way the app does,
 * so a press works whether or not SONARA is open. With nothing queued, play picks up the
 * last session; with no last session either, it opens the app.
 */
class WidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            var controller: MediaController? = null
            try {
                // Favorites and recently played songs start a new queue.
                if (action == ACTION_PLAY_FAVORITES || action == ACTION_PLAY_SONG) {
                    val what = if (action == ACTION_PLAY_FAVORITES) QuickPlay.What.FAVORITES else QuickPlay.What.SONG
                    val ok = QuickPlay.run(app, what, songId = intent.getLongExtra(EXTRA_SONG_ID, -1L))
                    if (!ok) openApp(app)
                    return@launch
                }
                val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
                controller = withTimeoutOrNull(6_000) { MediaController.Builder(app, token).buildAsync().await() }
                val c = controller ?: return@launch
                when (action) {
                    ACTION_TOGGLE -> if (c.isPlaying) c.pause() else play(app, c)
                    ACTION_NEXT -> if (c.mediaItemCount > 0) c.seekToNextMediaItem()
                    ACTION_PREVIOUS -> if (c.mediaItemCount > 0) {
                        if (c.currentPosition > 3_000 || !c.hasPreviousMediaItem()) c.seekTo(0) else c.seekToPreviousMediaItem()
                    }
                }
                // Give the command a moment to reach the service before the connection closes.
                kotlinx.coroutines.delay(600)
            } finally {
                controller?.release()
                pending.finish()
            }
        }
    }

    private suspend fun play(context: Context, c: MediaController) {
        if (c.mediaItemCount == 0) {
            val container = context.container
            val saved = container.settings.loadQueue()
            val lib = container.library.ensureLoaded()
            val songs = saved?.songIds?.mapNotNull { lib.song(it) }.orEmpty()
            if (songs.isEmpty()) {
                openApp(context)
                return
            }
            val currentId = saved?.songIds?.getOrNull(saved.index)
            val index = songs.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
            c.setMediaItems(songs.map { it.toMediaItem() }, index, if (songs[index].id == currentId) saved!!.positionMs else 0L)
        }
        if (c.playbackState == Player.STATE_IDLE || c.playbackState == Player.STATE_ENDED) c.prepare()
        if (c.playbackState == Player.STATE_ENDED) c.seekTo(0, 0)
        c.play()
    }

    private fun openApp(context: Context) {
        val i = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ContextCompat.startActivity(context, i, null) }
    }

    companion object {
        const val ACTION_TOGGLE = "com.novasec.sonara.widget.TOGGLE"
        const val ACTION_NEXT = "com.novasec.sonara.widget.NEXT"
        const val ACTION_PREVIOUS = "com.novasec.sonara.widget.PREVIOUS"
        const val ACTION_PLAY_FAVORITES = "com.novasec.sonara.widget.PLAY_FAVORITES"
        const val ACTION_PLAY_SONG = "com.novasec.sonara.widget.PLAY_SONG"
        const val EXTRA_SONG_ID = "song_id"

        fun intent(context: Context, action: String): PendingIntent {
            val code = when (action) { ACTION_TOGGLE -> 41; ACTION_NEXT -> 42; ACTION_PLAY_FAVORITES -> 45; else -> 43 }
            val i = Intent(context, WidgetActionReceiver::class.java).setAction(action)
            return PendingIntent.getBroadcast(context, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        /** Plays one recently played song; each row gets its own request code and data so they don't overwrite each other. */
        fun songIntent(context: Context, songId: Long, row: Int): PendingIntent {
            val i = Intent(context, WidgetActionReceiver::class.java)
                .setAction(ACTION_PLAY_SONG)
                .setData(Uri.parse("sonara://widget/recent/$row/$songId"))
                .putExtra(EXTRA_SONG_ID, songId)
            return PendingIntent.getBroadcast(context, 50 + row, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }
}
