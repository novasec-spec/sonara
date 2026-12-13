package com.novasec.sonara.playback

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.novasec.sonara.ui.MainActivity

/** Quick Settings tile: shows the current song and plays or pauses it; long-press opens SONARA. */
class SonaraTileService : TileService() {
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = updateTile()
    }

    override fun onStartListening() {
        super.onStartListening()
        val f = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
        future = f
        f.addListener({
            controller = runCatching { f.get() }.getOrNull()
            controller?.addListener(listener)
            updateTile()
        }, ContextCompat.getMainExecutor(this))
        updateTile()
    }

    override fun onStopListening() {
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val c = controller
        if (c == null || c.mediaItemCount == 0) {
            openApp()
            return
        }
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val c = controller
        val playing = c?.isPlaying == true
        val title = c?.mediaMetadata?.title?.toString()
        tile.state = if (playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = title ?: "SONARA"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                c == null || c.mediaItemCount == 0 -> "Open player"
                playing -> c.mediaMetadata.artist?.toString() ?: "Playing"
                else -> "Paused"
            }
        }
        tile.updateTile()
    }
}
