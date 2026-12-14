package com.novasec.sonara.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.novasec.sonara.BuildConfig
import com.novasec.sonara.util.ByteSource
import com.novasec.sonara.util.Lrc
import com.novasec.sonara.util.Lyrics
import com.novasec.sonara.util.TagLyrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

enum class LyricsSource(val label: String) {
    SAVED("Added by you"),
    FILE("From an .lrc file next to the song"),
    TAGS("Stored inside the song file"),
    LRCLIB("From LRCLIB, a free lyrics library"),
    /** Plain lyrics from lyrics.ovh, tried when LRCLIB has nothing. */
    OVH("From lyrics.ovh, a free lyrics site"),
    /** Written out by SONARA's speech model from the song's own audio. */
    AUTO("Heard by SONARA from the song, may have mistakes"),
    /** Lyrics you had, given times by matching them to what the speech model heard. */
    ALIGNED("Timed by SONARA to the song"),
}

sealed interface LyricsState {
    data object Loading : LyricsState
    data class Found(val lyrics: Lyrics, val source: LyricsSource) : LyricsState
    /** LRCLIB lists the song as instrumental. */
    data object Instrumental : LyricsState
    /** Nothing found. [searchedOnline] says whether LRCLIB was asked; [offline] that it couldn't be reached. */
    data class Missing(val searchedOnline: Boolean, val offline: Boolean = false) : LyricsState
}

/**
 * Finds lyrics for a song, nearest source first: lyrics the listener added, an .lrc file next to
 * the song, lyrics stored in the song's tags, then (only when allowed) LRCLIB. Results from
 * LRCLIB, including "not found", are kept on the phone so each song is looked up once.
 */
class LyricsRepository(private val context: Context) {
    private val dir = File(context.filesDir, "lyrics").apply { mkdirs() }
    private val memory = ConcurrentHashMap<Long, LyricsState>()

    private fun userFile(id: Long) = File(dir, "$id.user.lrc")
    private fun lrclibFile(id: Long) = File(dir, "$id.lrclib.lrc")
    private fun lrclibNone(id: Long) = File(dir, "$id.lrclib.none")
    private fun lrclibInstrumental(id: Long) = File(dir, "$id.lrclib.instrumental")
    private fun ovhFile(id: Long) = File(dir, "$id.ovh.lrc")
    private fun autoFile(id: Long) = File(dir, "$id.auto.lrc")
    private fun alignedFile(id: Long) = File(dir, "$id.aligned.lrc")

    fun cached(song: Song): LyricsState? = memory[song.id]

    suspend fun load(song: Song, online: Boolean): LyricsState = withContext(Dispatchers.IO) {
        memory[song.id]?.let { prev ->
            // A previous "missing" without an online search can be upgraded by searching now.
            if (!(online && prev is LyricsState.Missing && !prev.searchedOnline)) return@withContext prev
        }
        val state = findLocal(song) ?: findCachedOnline(song) ?: findAuto(song) ?: findLrclib(song, online)
        memory[song.id] = state
        state
    }

    private fun findLocal(song: Song): LyricsState? {
        readText(userFile(song.id))?.let { found(it, LyricsSource.SAVED)?.let { s -> return s } }
        readText(alignedFile(song.id))?.let { found(it, LyricsSource.ALIGNED)?.let { s -> return s } }
        sidecar(song)?.let { found(it, LyricsSource.FILE)?.let { s -> return s } }
        tagText(song)?.let { found(it, LyricsSource.TAGS)?.let { s -> return s } }
        return null
    }

    private fun findCachedOnline(song: Song): LyricsState? {
        readText(lrclibFile(song.id))?.let { found(it, LyricsSource.LRCLIB)?.let { s -> return s } }
        readText(ovhFile(song.id))?.let { found(it, LyricsSource.OVH)?.let { s -> return s } }
        return null
    }

    private fun findAuto(song: Song): LyricsState? =
        readText(autoFile(song.id))?.let { found(it, LyricsSource.AUTO) }

    private fun found(text: String, source: LyricsSource): LyricsState.Found? {
        val l = Lrc.parse(text)
        return if (l.isEmpty) null else LyricsState.Found(l, source)
    }

    private fun sidecar(song: Song): String? {
        if (song.path.isBlank()) return null
        val base = song.path.substringBeforeLast('.')
        // Readable on older Android; newer versions only let apps open media files, so this may be skipped.
        return listOf("$base.lrc", "$base.LRC", "$base.txt").firstNotNullOfOrNull { readText(File(it)) }
    }

    private fun tagText(song: Song): String? = runCatching {
        context.contentResolver.openFileDescriptor(song.uri, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).use { input ->
                val ch = input.channel
                TagLyrics.read(object : ByteSource {
                    override val size: Long = ch.size()
                    override fun read(pos: Long, len: Int): ByteArray {
                        if (pos >= size || len <= 0) return ByteArray(0)
                        val buf = ByteBuffer.allocate(minOf(len.toLong(), size - pos).toInt())
                        var at = pos
                        while (buf.hasRemaining()) {
                            val n = ch.read(buf, at)
                            if (n <= 0) break
                            at += n
                        }
                        return buf.array().copyOf(buf.position())
                    }
                })
            }
        }
    }.onFailure { Log.w(TAG, "tag read failed", it) }.getOrNull()

    private fun findLrclib(song: Song, online: Boolean): LyricsState {
        readText(lrclibFile(song.id))?.let { found(it, LyricsSource.LRCLIB)?.let { s -> return s } }
        if (lrclibInstrumental(song.id).exists()) return LyricsState.Instrumental
        if (lrclibNone(song.id).exists()) return LyricsState.Missing(searchedOnline = true)
        if (!online) return LyricsState.Missing(searchedOnline = false)
        if (song.title.isBlank() || song.artist.isBlank() || song.artist == "<unknown>" || song.artist == "Unknown artist") {
            return LyricsState.Missing(searchedOnline = false)
        }
        return try {
            val hit = lrclibGet(song) ?: lrclibSearch(song)
            when {
                hit == null -> {
                    // LRCLIB has nothing: try lyrics.ovh, which only has plain (unsynced) lyrics.
                    val ovh = runCatching { ovhLookup(song) }.onFailure { Log.w(TAG, "lyrics.ovh lookup failed", it) }.getOrNull()
                    val state = ovh?.let { found(it, LyricsSource.OVH) }
                    if (state != null) { ovhFile(song.id).writeText(ovh); state }
                    else { lrclibNone(song.id).writeText(""); LyricsState.Missing(searchedOnline = true) }
                }
                hit.optBoolean("instrumental", false) -> { lrclibInstrumental(song.id).writeText(""); LyricsState.Instrumental }
                else -> {
                    val text = hit.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
                        ?: hit.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
                    val state = text?.let { found(it, LyricsSource.LRCLIB) }
                    if (state != null) lrclibFile(song.id).writeText(text) else lrclibNone(song.id).writeText("")
                    state ?: LyricsState.Missing(searchedOnline = true)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "LRCLIB lookup failed", e)
            LyricsState.Missing(searchedOnline = false, offline = true)
        }
    }

    private fun lrclibGet(song: Song): JSONObject? {
        val q = buildString {
            append("track_name=").append(enc(song.title))
            append("&artist_name=").append(enc(song.artist))
            if (song.album.isNotBlank()) append("&album_name=").append(enc(song.album))
            if (song.durationMs > 0) append("&duration=").append(song.durationMs / 1000)
        }
        val (code, body) = http("https://lrclib.net/api/get?$q")
        return if (code == 200) JSONObject(body) else null
    }

    private fun lrclibSearch(song: Song): JSONObject? {
        val (code, body) = http("https://lrclib.net/api/search?track_name=${enc(song.title)}&artist_name=${enc(song.artist)}")
        if (code != 200) return null
        val arr = JSONArray(body)
        val secs = song.durationMs / 1000.0
        val items = (0 until arr.length()).map { arr.getJSONObject(it) }
        return items.firstOrNull { secs <= 0 || abs(it.optDouble("duration", 0.0) - secs) <= 3.0 }
    }

    /** lyrics.ovh: free, no account, plain lyrics only. Answers 404 when it has none. */
    private fun ovhLookup(song: Song): String? {
        val (code, body) = http("https://api.lyrics.ovh/v1/${encPath(song.artist)}/${encPath(song.title)}")
        if (code != 200) return null
        val text = JSONObject(body).optString("lyrics").takeIf { it.isNotBlank() } ?: return null
        return cleanOvh(text)
    }

    private fun encPath(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun http(url: String): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000
            c.readTimeout = 10000
            c.setRequestProperty("User-Agent", "SONARA/${BuildConfig.VERSION_NAME} (Android music player)")
            val code = c.responseCode
            val body = if (code == 200) c.inputStream.bufferedReader().use { it.readText() } else ""
            return code to body
        } finally {
            c.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Saves lyrics from a file the listener picked. Returns false if it holds no lyrics. */
    suspend fun import(song: Song, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().take(1_000_000).toByteArray() }?.let { decodeText(it) }
        }.getOrNull() ?: return@withContext false
        val state = found(text, LyricsSource.SAVED) ?: return@withContext false
        userFile(song.id).writeText(text)
        memory[song.id] = state
        true
    }

    /** Forgets added, made and downloaded lyrics for this song, and stops looking it up online. */
    suspend fun remove(song: Song) = withContext(Dispatchers.IO) {
        userFile(song.id).delete()
        alignedFile(song.id).delete()
        autoFile(song.id).delete()
        lrclibFile(song.id).delete()
        ovhFile(song.id).delete()
        lrclibInstrumental(song.id).delete()
        lrclibNone(song.id).writeText("")
        memory.remove(song.id)
    }

    /** Forgets only the lyrics from [source], so the next source in line shows instead. */
    suspend fun remove(song: Song, source: LyricsSource) = withContext(Dispatchers.IO) {
        when (source) {
            LyricsSource.SAVED -> userFile(song.id).delete()
            LyricsSource.ALIGNED -> alignedFile(song.id).delete()
            LyricsSource.AUTO -> autoFile(song.id).delete()
            LyricsSource.LRCLIB, LyricsSource.OVH -> {
                lrclibFile(song.id).delete(); ovhFile(song.id).delete(); lrclibNone(song.id).writeText("")
            }
            LyricsSource.FILE, LyricsSource.TAGS -> Unit // those live in the music files themselves
        }
        memory.remove(song.id)
    }

    /** Saves lyrics written or timed in the lyrics editor. */
    suspend fun saveUser(song: Song, lyrics: Lyrics) = save(song, userFile(song.id), lyrics, LyricsSource.SAVED)

    /** Saves lyrics the speech model heard. */
    suspend fun saveAuto(song: Song, lyrics: Lyrics) = save(song, autoFile(song.id), lyrics, LyricsSource.AUTO)

    /** Saves lyrics that were given times by matching them to the song. */
    suspend fun saveAligned(song: Song, lyrics: Lyrics) = save(song, alignedFile(song.id), lyrics, LyricsSource.ALIGNED)

    private suspend fun save(song: Song, file: File, lyrics: Lyrics, source: LyricsSource) = withContext(Dispatchers.IO) {
        file.writeText(lyrics.toLrc())
        memory.remove(song.id)
        // Read back what was written, so what shows is exactly what was saved (and its rightful place in line).
        memory[song.id] = findLocal(song) ?: findCachedOnline(song) ?: findAuto(song) ?: LyricsState.Found(lyrics, source)
    }

    /** Clears every downloaded result, so songs are looked up again. Lyrics you added stay. */
    suspend fun clearDownloaded() = withContext(Dispatchers.IO) {
        dir.listFiles()?.filter { it.name.contains(".lrclib.") || it.name.contains(".ovh.") }?.forEach { it.delete() }
        memory.clear()
    }

    private fun readText(f: File): String? =
        runCatching { if (f.isFile && f.canRead() && f.length() in 1..1_000_000) decodeText(f.readBytes()) else null }.getOrNull()

    private fun decodeText(b: ByteArray): String = when {
        b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte() -> String(b, Charsets.UTF_16LE).removePrefix("﻿")
        b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte() -> String(b, Charsets.UTF_16BE).removePrefix("﻿")
        else -> String(b, Charsets.UTF_8)
    }

    companion object {
        private const val TAG = "SonaraLyrics"

        /** lyrics.ovh sometimes starts with a French heading ("Paroles de la chanson ... par ...") and uses \r. */
        fun cleanOvh(text: String): String {
            val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n').toMutableList()
            if (lines.isNotEmpty() && lines[0].trim().startsWith("Paroles de la chanson", ignoreCase = true)) lines.removeAt(0)
            // Collapse the doubled blank lines it often has.
            val out = ArrayList<String>()
            for (l in lines.map { it.trimEnd() }) if (!(l.isBlank() && out.lastOrNull()?.isBlank() == true)) out += l
            return out.joinToString("\n").trim()
        }
    }
}
