package com.novasec.sonara.data

import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.os.Build
import android.provider.MediaStore
import com.novasec.sonara.util.TagField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.images.AndroidArtwork
import org.jaudiotagger.tag.reference.PictureTypes
import java.io.File
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.coroutines.resume

/** Outcome of saving tags into one song file. */
sealed interface TagSaveResult {
    data object Saved : TagSaveResult
    /** Android wants the listener's permission first (Android 10). */
    data class NeedsPermission(val sender: IntentSender) : TagSaveResult
    data class Failed(val reason: String) : TagSaveResult
}

/**
 * Writes title, artist, album and the rest into the song files themselves, so every app sees the
 * change. The file is edited as a copy first and only written back once the copy saved cleanly.
 */
class TagEditor(private val context: Context) {

    init {
        runCatching { Logger.getLogger("org.jaudiotagger").level = Level.OFF }
    }

    /** On Android 11 and newer, one system prompt that lets SONARA change these files. */
    fun writeRequest(songs: List<Song>): IntentSender? =
        if (Build.VERSION.SDK_INT >= 30) {
            runCatching { MediaStore.createWriteRequest(context.contentResolver, songs.map { it.uri }).intentSender }.getOrNull()
        } else null

    suspend fun save(song: Song, changes: Map<TagField, String>, cover: CoverEdit? = null): TagSaveResult = withContext(Dispatchers.IO) {
        if (changes.isEmpty() && cover == null) return@withContext TagSaveResult.Saved
        val ext = song.path.substringAfterLast('.', "").lowercase().ifEmpty { return@withContext TagSaveResult.Failed("SONARA can't tell this file's type") }
        if (ext !in SUPPORTED) return@withContext TagSaveResult.Failed("Editing .$ext files isn't supported yet")
        val dir = File(context.cacheDir, "tag-edit").apply { mkdirs() }
        val work = File(dir, "edit-${song.id}.$ext")
        val backup = File(dir, "backup-${song.id}.$ext")
        try {
            val resolver = context.contentResolver
            resolver.openInputStream(song.uri)?.use { input -> work.outputStream().use { input.copyTo(it) } }
                ?: return@withContext TagSaveResult.Failed("SONARA couldn't open the file")
            work.copyTo(backup, overwrite = true)

            val audio = AudioFileIO.read(work)
            val tag = audio.tagOrCreateAndSetDefault
            for ((field, value) in changes) {
                val key = KEYS.getValue(field)
                if (value.isBlank()) runCatching { tag.deleteField(key) } else tag.setField(key, value)
            }
            when (cover) {
                null -> Unit
                CoverEdit.Remove -> runCatching { tag.deleteArtworkField() }
                is CoverEdit.Set -> {
                    if (ext !in COVER_SUPPORTED) return@withContext TagSaveResult.Failed("Covers can't be saved into .$ext files yet")
                    runCatching { tag.deleteArtworkField() }
                    tag.setField(coverArtwork(cover))
                }
            }
            audio.commit()
            if (work.length() < backup.length() / 2) return@withContext TagSaveResult.Failed("The edited file looked damaged, so nothing was changed")

            try {
                resolver.openOutputStream(song.uri, "wt")?.use { out -> work.inputStream().use { it.copyTo(out) } }
                    ?: return@withContext TagSaveResult.Failed("Android didn't let SONARA write to the file")
            } catch (e: SecurityException) {
                if (Build.VERSION.SDK_INT == 29 && e is RecoverableSecurityException) {
                    return@withContext TagSaveResult.NeedsPermission(e.userAction.actionIntent.intentSender)
                }
                return@withContext TagSaveResult.Failed("Android didn't let SONARA change this file")
            } catch (e: Exception) {
                // The write may have stopped half way: put the original bytes back.
                runCatching { resolver.openOutputStream(song.uri, "wt")?.use { out -> backup.inputStream().use { it.copyTo(out) } } }
                return@withContext TagSaveResult.Failed("Saving failed, and the original file was put back")
            }
            rescan(song)
            TagSaveResult.Saved
        } catch (e: Throwable) {
            TagSaveResult.Failed("SONARA couldn't read this file's tags (${e.javaClass.simpleName})")
        } finally {
            work.delete()
            backup.delete()
        }
    }

    /**
     * jaudiotagger's Android artwork class can't work out a picture's size by itself (it would
     * need desktop Java's image classes), which FLAC and Ogg need. The size is known here, so it
     * is filled in directly.
     */
    private fun coverArtwork(c: CoverEdit.Set) = object : AndroidArtwork() {
        override fun setImageFromData(): Boolean = true
    }.apply {
        binaryData = c.jpeg
        mimeType = "image/jpeg"
        pictureType = PictureTypes.DEFAULT_ID
        width = c.width
        height = c.height
        description = ""
    }

    /** Asks Android to read the file again so the new tags show up everywhere. */
    private suspend fun rescan(song: Song) {
        withTimeoutOrNull(6_000) {
            suspendCancellableCoroutine { cont ->
                MediaScannerConnection.scanFile(context, arrayOf(song.path), null) { _, _ -> if (cont.isActive) cont.resume(Unit) }
            }
        }
    }

    companion object {
        /** Formats whose tags hold a cover picture that jaudiotagger can write. */
        val COVER_SUPPORTED = setOf("mp3", "flac", "ogg", "oga", "opus", "m4a", "mp4", "wav", "aif", "aiff", "dsf")

        val SUPPORTED = setOf("mp3", "flac", "ogg", "oga", "opus", "m4a", "mp4", "aac", "wav", "aif", "aiff", "wma", "dsf")

        private val KEYS = mapOf(
            TagField.TITLE to FieldKey.TITLE,
            TagField.ARTIST to FieldKey.ARTIST,
            TagField.ALBUM to FieldKey.ALBUM,
            TagField.ALBUM_ARTIST to FieldKey.ALBUM_ARTIST,
            TagField.GENRE to FieldKey.GENRE,
            TagField.YEAR to FieldKey.YEAR,
            TagField.TRACK to FieldKey.TRACK,
        )

        fun valueOf(song: Song, field: TagField): String = when (field) {
            TagField.TITLE -> song.title
            TagField.ARTIST -> song.artist.takeUnless { it == MediaScanner.UNKNOWN_ARTIST }.orEmpty()
            TagField.ALBUM -> song.album.takeUnless { it == MediaScanner.UNKNOWN_ALBUM }.orEmpty()
            TagField.ALBUM_ARTIST -> song.albumArtist.orEmpty()
            TagField.GENRE -> song.genre.orEmpty()
            TagField.YEAR -> if (song.year > 0) song.year.toString() else ""
            TagField.TRACK -> if (song.track > 0) song.track.toString() else ""
        }
    }
}
