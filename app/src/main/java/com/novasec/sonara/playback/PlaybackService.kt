package com.novasec.sonara.playback

import android.app.PendingIntent
import android.content.Intent
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.novasec.sonara.AppContainer
import com.novasec.sonara.R
import com.novasec.sonara.container
import com.novasec.sonara.data.SavedQueue
import com.novasec.sonara.data.db.PlayEvent
import com.novasec.sonara.ui.MainActivity
import com.novasec.sonara.util.StatsLogic
import com.novasec.sonara.ui.components.ArtSize
import com.novasec.sonara.widget.SonaraWidgets
import com.novasec.sonara.widget.WidgetInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Owns the ExoPlayer and the MediaSession. Media3 turns the session into the lock-screen,
 * notification-shade, Bluetooth and headset controls, and keeps the service in the
 * foreground while music plays, so playback continues with the screen off or the app closed.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var app: AppContainer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var saveJob: Job? = null
    private var effects: AudioEffects? = null
    private lateinit var renderers: SonaraRenderersFactory
    private lateinit var crossfader: Crossfader
    private var sleepGain = 1f
    private var fadeGain = 1f
    private var devices: HeadphoneWatcher? = null

    // Listening-time tracking for the current item
    private var trackedItem: MediaItem? = null
    private var trackedStartWall = 0L
    private var accumulatedMs = 0L
    private var playingSince = -1L

    override fun onCreate() {
        super.onCreate()
        app = applicationContext.container
        renderers = SonaraRenderersFactory(this)
        // Online streams follow redirects across http and https (Audius and many radio stations do).
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent("SONARA/${com.novasec.sonara.BuildConfig.VERSION_NAME} (Android music player)")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        player = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http)))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true, // pauses for calls and other apps, ducks for short sounds
            )
            .setHandleAudioBecomingNoisy(true) // pause when headphones are unplugged or Bluetooth drops
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        // A session id of our own lets the equalizer attach before the first song plays.
        runCatching { (getSystemService(AUDIO_SERVICE) as AudioManager).generateAudioSessionId() }
            .getOrNull()?.takeIf { it > 0 }?.let { player.audioSessionId = it }
        attachEffects(player.audioSessionId)
        crossfader = Crossfader(
            context = this,
            main = player,
            scope = scope,
            renderers = renderers,
            settings = { app.settings.settings.value },
            songOf = { item -> item?.mediaId?.toLongOrNull()?.let { app.library.library.value.song(it) } },
            sleepGain = { sleepGain * fadeGain },
        )
        crossfader.start()

        val openIntent = Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val sessionActivity = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        session = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .setCallback(SessionCallback())
            .build()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelName(R.string.notification_channel)
                .build()
                .also { it.setSmallIcon(R.drawable.ic_stat_sonara) },
        )

        player.addListener(listener)
        player.addListener(widgetListener)

        scope.launch { restoreSession() }
        scope.launch {
            app.settings.settings.map { it.skipSilence }.distinctUntilChanged().collect { player.skipSilenceEnabled = it }
        }
        scope.launch { PlayerExtras.stopAfterCurrent.collect { updatePauseAtEnd() } }
        scope.launch { PlayerExtras.stopAfterQueue.collect { updatePauseAtEnd() } }
        scope.launch {
            app.settings.settings.map { it.pauseOnDisconnect }.distinctUntilChanged()
                .collect { player.setHandleAudioBecomingNoisy(it) }
        }
        scope.launch { runFadeIn() }
        devices = HeadphoneWatcher(this) { onHeadphonesConnected() }.also { it.start() }
        scope.launch { app.eq.eq.collect { effects?.apply(it) } }
        scope.launch {
            app.settings.settings.map { it.balance to it.monoAudio }.distinctUntilChanged()
                .collect { (balance, mono) -> AudioMixState.set(balance, mono) }
        }
        scope.launch { runSleepTimer() }
        scope.launch {
            PlayerExtras.shuffle.collect { scheduleQueueSave() }
        }
        scope.launch {
            while (isActive) {
                delay(5_000)
                if (player.isPlaying) saveLocalPosition()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep playing when the app is swiped away; stop the service only if nothing is playing.
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0 || p.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        devices?.stop()
        commitListen()
        crossfader.release()
        detachEffects()
        SonaraWidgets.markStopped()
        runCatching { SonaraWidgets.update(this, SonaraWidgets.load(this)) } // show paused
        val p = player
        if (p.mediaItemCount > 0) {
            val q = snapshot()
            // Best effort: write the final position synchronously-ish before the scope dies.
            kotlinx.coroutines.runBlocking { app.settings.saveQueue(q) }
        }
        session?.run {
            player.release()
            release()
        }
        session = null
        scope.cancel()
        super.onDestroy()
    }

    private fun attachEffects(sessionId: Int) {
        detachEffects()
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId <= 0) return
        val fx = AudioEffects(sessionId)
        effects = fx
        PlayerExtras.effects.value = fx.support
        fx.apply(app.eq.eq.value)
        // Tells system-wide sound apps (e.g. Dolby, Wavelet) about this session, as Android recommends.
        runCatching {
            sendBroadcast(
                Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                    .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                    .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                    .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC),
            )
        }
        effectsSession = sessionId
    }

    private var effectsSession = 0

    private fun detachEffects() {
        effects?.release()
        effects = null
        if (effectsSession > 0) {
            runCatching {
                sendBroadcast(
                    Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
                        .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, effectsSession)
                        .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName),
                )
            }
            effectsSession = 0
        }
    }

    private val listener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            if (audioSessionId != effectsSession) attachEffects(audioSessionId)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                playingSince = SystemClock.elapsedRealtime()
                if (trackedItem == null) startTracking(player.currentMediaItem)
            } else {
                pauseTracking()
                scope.launch { saveLocalPosition() }
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            updatePauseAtEnd()
            commitListen()
            startTracking(mediaItem)
            if (player.isPlaying) playingSince = SystemClock.elapsedRealtime()
            scheduleQueueSave()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            updatePauseAtEnd()
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) scheduleQueueSave()
        }

        override fun onRepeatModeChanged(repeatMode: Int) = scheduleQueueSave()

        override fun onPlaybackStateChanged(playbackState: Int) {
            // The queue ran out with "stop after the queue" on: nothing more to wait for.
            if (playbackState == Player.STATE_ENDED) PlayerExtras.stopAfterQueue.value = false
        }

        override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) = scheduleQueueSave()

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                PlayerExtras.stopAfterCurrent.value = false
                PlayerExtras.stopAfterQueue.value = false
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            // SONARA shuffles by reordering the queue; an external shuffle request maps onto that.
            if (shuffleModeEnabled) {
                player.shuffleModeEnabled = false
                QueueOps.setShuffle(player, !PlayerExtras.shuffle.value, app.library.library.value)
            }
        }
    }

    // Home screen widgets follow the player: song, artist, art and play/pause.
    private var widgetArtId = -1L

    private val widgetListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_MEDIA_METADATA_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY,
                )
            ) refreshWidgets()
        }
    }

    private fun refreshWidgets() {
        val item = player.currentMediaItem
        val id = item?.mediaId?.toLongOrNull() ?: -1L
        val song = if (id >= 0) app.library.library.value.song(id) else null
        val md = item?.mediaMetadata
        val info = widgetInfo()
        SonaraWidgets.save(this, info)
        if (!SonaraWidgets.hasWidgets(this)) return
        SonaraWidgets.update(this, info)
        if (song != null && id != widgetArtId) {
            widgetArtId = id
            scope.launch {
                val bmp = runCatching { app.artwork.load(song, ArtSize.Small) }.getOrNull()
                SonaraWidgets.setArt(id, bmp)
                if (SonaraWidgets.hasLarge(this@PlaybackService)) {
                    SonaraWidgets.setLargeArt(id, runCatching { app.artwork.load(song, ArtSize.Medium) }.getOrNull())
                }
                if (player.currentMediaItem?.mediaId?.toLongOrNull() == id) {
                    SonaraWidgets.update(this@PlaybackService, widgetInfo())
                }
            }
        }
        startWidgetTicker()
    }

    private fun widgetInfo(): WidgetInfo {
        val item = player.currentMediaItem
        val id = item?.mediaId?.toLongOrNull() ?: -1L
        val song = if (id >= 0) app.library.library.value.song(id) else null
        val md = item?.mediaMetadata
        val dur = if (item?.isLive == true) 0L
            else player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: song?.durationMs ?: 0L
        return WidgetInfo(
            songId = id,
            title = song?.title ?: md?.title?.toString(),
            artist = song?.artist ?: md?.artist?.toString(),
            playing = player.isPlaying,
            hasQueue = player.mediaItemCount > 0,
            positionMs = player.currentPosition.coerceAtLeast(0),
            durationMs = dur,
        )
    }

    private var widgetTicker: Job? = null

    /** Keeps the large widget's progress line moving while music plays (its clock counts by itself). */
    private fun startWidgetTicker() {
        if (!player.isPlaying || !SonaraWidgets.hasLarge(this)) {
            widgetTicker?.cancel(); widgetTicker = null
            return
        }
        if (widgetTicker?.isActive == true) return
        widgetTicker = scope.launch {
            while (isActive && player.isPlaying) {
                delay(10_000)
                if (player.isPlaying) SonaraWidgets.update(this@PlaybackService, widgetInfo())
            }
        }
    }

    private fun startTracking(item: MediaItem?) {
        trackedItem = item
        trackedStartWall = System.currentTimeMillis()
        accumulatedMs = 0
        playingSince = if (player.isPlaying) SystemClock.elapsedRealtime() else -1L
    }

    private fun pauseTracking() {
        if (playingSince >= 0) {
            accumulatedMs += SystemClock.elapsedRealtime() - playingSince
            playingSince = -1
        }
    }

    /** Records how long the last item was heard. Stored only on this device, and only if history is on. */
    private fun commitListen() {
        pauseTracking()
        val item = trackedItem ?: return
        val ms = accumulatedMs
        trackedItem = null
        accumulatedMs = 0
        if (ms < 5_000) return
        val id = item.mediaId.toLongOrNull() ?: return
        if (!app.settings.settings.value.recordHistory) return
        val song = app.library.library.value.song(id)
        val md = item.mediaMetadata
        val duration = song?.durationMs ?: (md.durationMs ?: 0L)
        val event = PlayEvent(
            songId = id,
            title = song?.title ?: md.title?.toString() ?: "",
            artist = song?.artist ?: md.artist?.toString() ?: "",
            album = song?.album ?: md.albumTitle?.toString() ?: "",
            albumId = song?.albumId ?: 0L,
            genre = song?.genre ?: md.genre?.toString(),
            startedAt = trackedStartWall,
            listenedMs = ms,
            counted = StatsLogic.countsAsPlay(ms, duration),
        )
        scope.launch(Dispatchers.IO) {
            app.userData.recordPlay(event)
            runCatching { SonaraWidgets.updateRecent(this@PlaybackService) }
        }
    }

    /** Saves where the current song is, counted among the songs on the phone only. */
    private suspend fun saveLocalPosition() {
        val cur = player.currentMediaItemIndex
        val item = player.currentMediaItem ?: return
        if (item.isOnline) return
        val localIndex = (0..cur).count { player.getMediaItemAt(it).mediaId.toLongOrNull() != null } - 1
        app.settings.savePosition(localIndex.coerceAtLeast(0), player.currentPosition)
    }

    /** Only songs on the phone are saved; online tracks and stations aren't brought back after a restart. */
    private fun snapshot(): SavedQueue {
        val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
        val cur = player.currentMediaItemIndex.coerceAtLeast(0)
        val ids = items.mapNotNull { it.mediaId.toLongOrNull() }
        val localIndex = items.take(cur + 1).count { it.mediaId.toLongOrNull() != null } - 1
        val currentIsLocal = items.getOrNull(cur)?.mediaId?.toLongOrNull() != null
        return SavedQueue(
            songIds = ids,
            index = localIndex.coerceAtLeast(0),
            positionMs = if (currentIsLocal) player.currentPosition.coerceAtLeast(0) else 0L,
            shuffle = PlayerExtras.shuffle.value,
            repeatMode = player.repeatMode,
            speed = player.playbackParameters.speed,
        )
    }

    private fun scheduleQueueSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(800)
            if (player.mediaItemCount > 0) app.settings.saveQueue(snapshot())
        }
    }

    private suspend fun restoreSession() {
        val settings = app.settings.current()
        if (!settings.resumeLastSession) return
        val saved = app.settings.loadQueue() ?: return
        val lib = app.library.ensureLoaded()
        if (player.mediaItemCount > 0) return // something started playing meanwhile
        val songs = saved.songIds.mapNotNull { lib.song(it) }
        if (songs.isEmpty()) return
        val currentId = saved.songIds.getOrNull(saved.index)
        val index = songs.indexOfFirst { it.id == currentId }.let { if (it < 0) 0 else it }
        val pos = if (index >= 0 && songs[index].id == currentId) saved.positionMs else 0L
        player.setMediaItems(songs.map { it.toMediaItem() }, index, pos)
        player.repeatMode = saved.repeatMode
        player.setPlaybackSpeed(saved.speed.coerceIn(0.25f, 3f))
        PlayerExtras.shuffle.value = saved.shuffle
        PlayerExtras.orderBeforeShuffle = songs.map { it.id }
        // Not prepared on purpose: nothing plays, and no notification shows, until the listener presses play.
    }

    /** The sleep timer's share of the volume; crossfade multiplies by it. */
    private fun setSleepGain(g: Float) {
        sleepGain = g
        player.volume = sleepGain * fadeGain * crossfader.mainGain
    }

    private fun setFadeGain(g: Float) {
        fadeGain = g
        player.volume = sleepGain * fadeGain * crossfader.mainGain
    }

    /** Stop after this song, or after the last song when "stop after the queue" is on. */
    private fun updatePauseAtEnd() {
        player.pauseAtEndOfMediaItems = com.novasec.sonara.util.AutomationLogic.pauseAtEnd(
            PlayerExtras.stopAfterCurrent.value,
            PlayerExtras.stopAfterQueue.value,
            player.currentMediaItemIndex,
            player.mediaItemCount,
        )
    }

    /** A gentle start (scheduled playback) rises from quiet to full volume over 30 seconds. */
    private suspend fun runFadeIn() {
        PlayerExtras.fadeInFrom.collectLatest { from ->
            if (from == null) {
                setFadeGain(1f)
                return@collectLatest
            }
            while (true) {
                val g = com.novasec.sonara.util.AutomationLogic.fadeInGain(SystemClock.elapsedRealtime() - from, FADE_IN_MS)
                setFadeGain(g)
                if (g >= 1f) break
                delay(200)
            }
            PlayerExtras.fadeInFrom.value = null
        }
    }

    /** Headphones or Bluetooth audio connected: play, if the listener turned that on. */
    private fun onHeadphonesConnected() {
        if (!app.settings.settings.value.resumeOnConnect) return
        if (player.isPlaying || player.mediaItemCount == 0) return
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
        player.play()
        android.util.Log.i("SonaraAutomation", "Headphones connected: playing")
    }

    private suspend fun runSleepTimer() {
        PlayerExtras.sleepAt.collectLatest { target ->
            if (target == null) {
                setSleepGain(1f)
                return@collectLatest
            }
            while (true) {
                val remaining = target - System.currentTimeMillis()
                if (remaining <= 0) {
                    player.pause()
                    setSleepGain(1f)
                    PlayerExtras.sleepAt.value = null
                    break
                }
                if (app.settings.settings.value.sleepFadeOut && remaining < FADE_MS) {
                    setSleepGain((remaining.toFloat() / FADE_MS).coerceIn(0.05f, 1f))
                } else if (sleepGain != 1f) {
                    setSleepGain(1f)
                }
                delay(if (remaining < FADE_MS) 250 else 1000)
            }
        }
    }

    private inner class SessionCallback : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val lib = app.library.library.value
            return Futures.immediateFuture(mediaItems.map { it.withPlayableUri { id -> lib.song(id) } }.toMutableList())
        }

        /** Lets Bluetooth headsets and system media controls resume the last session after a restart. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            val saved = app.settings.loadQueue()
            val lib = app.library.ensureLoaded()
            val songs = saved?.songIds?.mapNotNull { lib.song(it) }.orEmpty()
            if (saved == null || songs.isEmpty()) {
                val fallback = lib.songs.take(200)
                MediaSession.MediaItemsWithStartPosition(fallback.map { it.toMediaItem() }, 0, 0L)
            } else {
                val currentId = saved.songIds.getOrNull(saved.index)
                val index = songs.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
                MediaSession.MediaItemsWithStartPosition(songs.map { it.toMediaItem() }, index, saved.positionMs)
            }
        }
    }

    companion object {
        private const val FADE_MS = 30_000L
        private const val FADE_IN_MS = 30_000L
    }
}
