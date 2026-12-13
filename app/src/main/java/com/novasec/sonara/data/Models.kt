package com.novasec.sonara.data

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

/** One audio file found on the device. [id] is the MediaStore id. */
data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val albumArtist: String?,
    val durationMs: Long,
    val track: Int,
    val year: Int,
    val dateAddedSec: Long,
    val sizeBytes: Long,
    val mimeType: String,
    val path: String,
    val folder: String,
    val genre: String?,
    val bitrate: Int?,
) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val albumArtUri: Uri get() = ContentUris.withAppendedId(ALBUM_ART_BASE, albumId)
    val format: String get() = path.substringAfterLast('.', "").uppercase().ifEmpty { mimeType.substringAfter('/').uppercase() }
    val displayArtist: String get() = artist

    companion object {
        val ALBUM_ART_BASE: Uri get() = Uri.parse("content://media/external/audio/albumart")
    }
}

data class Album(
    val id: Long,
    val title: String,
    val artist: String,
    val year: Int,
    val songs: List<Song>,
) {
    val durationMs: Long get() = songs.sumOf { it.durationMs }
    val cover: Song get() = songs.first()
}

data class Artist(
    val name: String,
    val songs: List<Song>,
    val albums: List<Album>,
) {
    val cover: Song? get() = albums.firstOrNull()?.cover ?: songs.firstOrNull()
}

data class Folder(
    val path: String,
    val songs: List<Song>,
) {
    val name: String get() = path.trimEnd('/').substringAfterLast('/').ifEmpty { path }
}

data class Genre(
    val name: String,
    val songs: List<Song>,
)

enum class SongSort(val label: String) {
    TITLE("Title"), ARTIST("Artist"), ALBUM("Album"), DURATION("Duration"), DATE_ADDED("Date added");
}

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark"), AMOLED("AMOLED black") }
