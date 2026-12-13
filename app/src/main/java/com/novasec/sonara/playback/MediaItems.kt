package com.novasec.sonara.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import com.novasec.sonara.online.OnlineLogic
import com.novasec.sonara.online.OnlineTrack
import com.novasec.sonara.data.MediaScanner
import com.novasec.sonara.data.Song

fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setAlbumArtist(albumArtist)
            .setGenre(genre)
            .setTrackNumber(track.takeIf { it > 0 })
            .setReleaseYear(year.takeIf { it > 0 })
            .setArtworkUri(albumArtUri)
            .setDurationMs(durationMs)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build(),
    )
    .build()

const val EXTRA_ONLINE_SOURCE = "sonara.online.source"
const val EXTRA_LIVE = "sonara.online.live"
const val EXTRA_HLS = "sonara.online.hls"

/**
 * An online track or station. Its id starts with "net:" so local-only features (stats, tag
 * editing, the saved queue) can tell it apart. The stream address also travels in the request
 * metadata, because the session strips the URI when items cross from the app to the service.
 */
fun OnlineTrack.toMediaItem(): MediaItem {
    val extras = Bundle().apply {
        putString(EXTRA_ONLINE_SOURCE, source.code)
        putBoolean(EXTRA_LIVE, isLive)
        putBoolean(EXTRA_HLS, hls)
    }
    return MediaItem.Builder()
        .setMediaId(key)
        .setUri(streamUrl)
        .apply { if (hls) setMimeType(MimeTypes.APPLICATION_M3U8) }
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(streamUrl)).setExtras(extras).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album.ifBlank { null })
                .setGenre(genre)
                .setArtworkUri(artworkUrl?.let { Uri.parse(it) })
                .apply { if (durationMs > 0) setDurationMs(durationMs) }
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(if (isLive) MediaMetadata.MEDIA_TYPE_RADIO_STATION else MediaMetadata.MEDIA_TYPE_MUSIC)
                .setExtras(extras)
                .build(),
        )
        .build()
}

/** Items that arrive without a URI (for example from a Bluetooth or car controller) are rebuilt from their id. */
fun MediaItem.withPlayableUri(lookup: (Long) -> Song?): MediaItem {
    if (localConfiguration != null) return this
    if (OnlineLogic.isOnlineKey(mediaId)) {
        val uri = requestMetadata.mediaUri ?: return this
        val hls = requestMetadata.extras?.getBoolean(EXTRA_HLS) == true || mediaMetadata.extras?.getBoolean(EXTRA_HLS) == true
        return buildUpon().setUri(uri).apply { if (hls) setMimeType(MimeTypes.APPLICATION_M3U8) }.build()
    }
    val id = mediaId.toLongOrNull() ?: return this
    return lookup(id)?.toMediaItem() ?: buildUpon().setUri(MediaScanner.songUri(id)).build()
}

val MediaItem.songId: Long? get() = mediaId.toLongOrNull()

val MediaItem.isOnline: Boolean get() = OnlineLogic.isOnlineKey(mediaId)

val MediaItem.isLive: Boolean get() = mediaMetadata.extras?.getBoolean(EXTRA_LIVE) == true ||
    requestMetadata.extras?.getBoolean(EXTRA_LIVE) == true
