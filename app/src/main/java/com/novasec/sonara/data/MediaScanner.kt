package com.novasec.sonara.data

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import android.util.Log

/** Reads the device's audio files through MediaStore. Only what the user granted access to is visible. */
class MediaScanner(private val context: Context) {

    fun scan(minDurationMs: Long, includeNonMusic: Boolean): List<Song> {
        val resolver = context.contentResolver
        val cols = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DISPLAY_NAME,
        )
        val q = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val r = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        if (q) cols += MediaStore.Audio.Media.RELATIVE_PATH
        if (r) {
            cols += MediaStore.Audio.Media.ALBUM_ARTIST
            cols += MediaStore.Audio.Media.GENRE
            cols += MediaStore.Audio.Media.BITRATE
        }
        val selection = buildString {
            append("${MediaStore.Audio.Media.DURATION} >= ?")
            if (!includeNonMusic) append(" AND ${MediaStore.Audio.Media.IS_MUSIC} != 0")
        }
        val out = ArrayList<Song>()
        try {
            resolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols.toTypedArray(), selection,
                arrayOf(minDurationMs.toString()), null,
            )?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val iAlbumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val iTrack = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                val iYear = c.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
                val iAdded = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val iSize = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val iMime = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val iData = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                val iName = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val iRel = if (q) c.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH) else -1
                val iAlbumArtist = if (r) c.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST) else -1
                val iGenre = if (r) c.getColumnIndex(MediaStore.Audio.Media.GENRE) else -1
                val iBitrate = if (r) c.getColumnIndex(MediaStore.Audio.Media.BITRATE) else -1
                while (c.moveToNext()) {
                    val data = c.getString(iData) ?: ""
                    val name = c.getString(iName) ?: data.substringAfterLast('/')
                    val folder = when {
                        data.contains('/') -> data.substringBeforeLast('/')
                        iRel >= 0 -> (c.getString(iRel) ?: "").trimEnd('/')
                        else -> ""
                    }
                    val rawArtist = c.getString(iArtist)
                    out += Song(
                        id = c.getLong(iId),
                        title = c.getString(iTitle)?.takeIf { it.isNotBlank() } ?: name.substringBeforeLast('.'),
                        artist = rawArtist?.takeIf { it.isNotBlank() && it != MediaStore.UNKNOWN_STRING } ?: UNKNOWN_ARTIST,
                        album = c.getString(iAlbum)?.takeIf { it.isNotBlank() } ?: UNKNOWN_ALBUM,
                        albumId = c.getLong(iAlbumId),
                        albumArtist = if (iAlbumArtist >= 0) c.getString(iAlbumArtist) else null,
                        durationMs = c.getLong(iDur),
                        track = c.getInt(iTrack) % 1000,
                        year = c.getInt(iYear),
                        dateAddedSec = c.getLong(iAdded),
                        sizeBytes = c.getLong(iSize),
                        mimeType = c.getString(iMime) ?: "audio/*",
                        path = data.ifEmpty { name },
                        folder = folder,
                        genre = if (iGenre >= 0) c.getString(iGenre) else null,
                        bitrate = if (iBitrate >= 0 && !c.isNull(iBitrate)) c.getInt(iBitrate) else null,
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "No permission to read audio", e)
            return emptyList()
        }
        return if (!r) attachLegacyGenres(out) else out
    }

    /** Before Android 11 the genre lives in a separate table. */
    private fun attachLegacyGenres(songs: List<Song>): List<Song> {
        val genreOf = HashMap<Long, String>()
        try {
            context.contentResolver.query(
                MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME), null, null, null,
            )?.use { g ->
                while (g.moveToNext()) {
                    val gid = g.getLong(0)
                    val name = g.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                    context.contentResolver.query(
                        MediaStore.Audio.Genres.Members.getContentUri("external", gid),
                        arrayOf(MediaStore.Audio.Genres.Members.AUDIO_ID), null, null, null,
                    )?.use { m -> while (m.moveToNext()) genreOf[m.getLong(0)] = name }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Genre lookup failed", e)
        }
        if (genreOf.isEmpty()) return songs
        return songs.map { s -> genreOf[s.id]?.let { s.copy(genre = it) } ?: s }
    }

    companion object {
        const val UNKNOWN_ARTIST = "Unknown artist"
        const val UNKNOWN_ALBUM = "Unknown album"
        private const val TAG = "SonaraScanner"
        fun songUri(id: Long) = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    }
}
