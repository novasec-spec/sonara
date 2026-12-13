package com.novasec.sonara.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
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

/** Items that arrive without a URI (for example from a Bluetooth or car controller) are rebuilt from their id. */
fun MediaItem.withPlayableUri(lookup: (Long) -> Song?): MediaItem {
    if (localConfiguration != null) return this
    val id = mediaId.toLongOrNull() ?: return this
    return lookup(id)?.toMediaItem() ?: buildUpon().setUri(MediaScanner.songUri(id)).build()
}

val MediaItem.songId: Long? get() = mediaId.toLongOrNull()
