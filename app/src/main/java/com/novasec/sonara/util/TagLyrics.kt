package com.novasec.sonara.util

import java.nio.charset.Charset

/** Random-access bytes of an audio file (a file descriptor on the phone, a byte array in tests). */
interface ByteSource {
    val size: Long
    /** Reads up to [len] bytes at [pos]; may return fewer at the end of the file. */
    fun read(pos: Long, len: Int): ByteArray
}

class ArraySource(private val bytes: ByteArray) : ByteSource {
    override val size: Long get() = bytes.size.toLong()
    override fun read(pos: Long, len: Int): ByteArray {
        if (pos >= bytes.size) return ByteArray(0)
        val end = minOf(bytes.size.toLong(), pos + len).toInt()
        return bytes.copyOfRange(pos.toInt(), end)
    }
}

/**
 * Finds lyrics stored inside the audio file itself: ID3v2 USLT/SYLT/TXXX frames (MP3, also some
 * WAV/AAC), Vorbis comments (FLAC, Ogg, Opus) and the iTunes lyrics atom (M4A). Returns the raw
 * text (often LRC), or null when the file has none. Never throws on damaged files.
 */
object TagLyrics {
    private const val MAX_TAG = 8 * 1024 * 1024

    fun read(src: ByteSource): String? = runCatching {
        val head = src.read(0, 12)
        when {
            head.size >= 3 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte() -> id3(src)
            head.size >= 4 && String(head, 0, 4, Charsets.ISO_8859_1) == "fLaC" -> flac(src)
            head.size >= 4 && String(head, 0, 4, Charsets.ISO_8859_1) == "OggS" -> ogg(src)
            head.size >= 8 && String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp" -> mp4(src)
            else -> null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    // ---------- ID3v2 ----------
    private fun id3(src: ByteSource): String? {
        val h = src.read(0, 10)
        if (h.size < 10) return null
        val major = h[3].toInt()
        if (major < 3 || major > 4) return null
        val flags = h[5].toInt() and 0xFF
        val tagSize = synchsafe(h, 6)
        if (tagSize <= 0 || tagSize > MAX_TAG) return null
        var body = src.read(10, tagSize)
        if (major == 3 && flags and 0x80 != 0) body = deUnsync(body)
        var p = 0
        if (flags and 0x40 != 0) {
            p = if (major == 4) synchsafe(body, 0) else int32(body, 0) + 4
        }
        var unsynced: String? = null
        var synced: String? = null
        var txxx: String? = null
        while (p + 10 <= body.size) {
            val id = String(body, p, 4, Charsets.ISO_8859_1)
            if (id[0] == '\u0000') break
            val size = if (major == 4) synchsafe(body, p + 4) else int32(body, p + 4)
            val f2 = body[p + 9].toInt() and 0xFF
            val start = p + 10
            if (size <= 0 || start + size > body.size) break
            var data = body.copyOfRange(start, start + size)
            p = start + size
            if (major == 4) {
                if (f2 and 0x08 != 0 || f2 and 0x04 != 0) continue // compressed or encrypted
                if (f2 and 0x02 != 0) data = deUnsync(data.copyOfRange(if (f2 and 0x01 != 0) 4 else 0, data.size))
                else if (f2 and 0x01 != 0) data = data.copyOfRange(4, data.size)
            } else if (f2 and 0xC0 != 0) continue
            when (id) {
                "USLT" -> if (unsynced == null) unsynced = uslt(data)
                "SYLT" -> if (synced == null) synced = sylt(data)
                "TXXX" -> if (txxx == null) txxx = txxxLyrics(data)
            }
        }
        // Prefer text that already carries times.
        return listOf(synced, unsynced, txxx).firstOrNull { it != null && looksSynced(it) } ?: synced ?: unsynced ?: txxx
    }

    private fun uslt(d: ByteArray): String? {
        if (d.size < 5) return null
        val enc = d[0].toInt()
        val (_, after) = terminated(d, 4, enc)
        return decode(d, after, d.size, enc)
    }

    private fun txxxLyrics(d: ByteArray): String? {
        if (d.isEmpty()) return null
        val enc = d[0].toInt()
        val (desc, after) = terminated(d, 1, enc)
        val key = desc.trim().uppercase()
        // ffmpeg and some taggers write lyrics as TXXX:USLT or TXXX:LYRICS-eng
        if (!(key == "LYRICS" || key == "UNSYNCEDLYRICS" || key == "SYNCEDLYRICS" || key == "USLT" || key.startsWith("LYRICS-"))) return null
        return decode(d, after, d.size, enc)
    }

    /** Synchronised lyrics with millisecond times become LRC text. */
    private fun sylt(d: ByteArray): String? {
        if (d.size < 6) return null
        val enc = d[0].toInt()
        val format = d[4].toInt()
        if (format != 2) return null
        var (_, p) = terminated(d, 6, enc)
        val sb = StringBuilder()
        while (p < d.size) {
            val (text, after) = terminated(d, p, enc)
            if (after + 4 > d.size) break
            val t = int32(d, after).toLong()
            sb.append('[').append(Lrc.stamp(t)).append(']').append(text.trim('\n', '\r', ' ')).append('\n')
            p = after + 4
        }
        return sb.toString().ifBlank { null }
    }

    /** Reads a terminated string at [from]; returns it and the index just after the terminator. */
    private fun terminated(d: ByteArray, from: Int, enc: Int): Pair<String, Int> {
        if (from >= d.size) return "" to d.size
        val wide = enc == 1 || enc == 2
        var i = from
        if (wide) {
            while (i + 1 < d.size && !(d[i].toInt() == 0 && d[i + 1].toInt() == 0)) i += 2
            return decode(d, from, i.coerceAtMost(d.size), enc).orEmpty() to (i + 2).coerceAtMost(d.size)
        }
        while (i < d.size && d[i].toInt() != 0) i++
        return decode(d, from, i, enc).orEmpty() to (i + 1).coerceAtMost(d.size)
    }

    private fun decode(d: ByteArray, from: Int, to: Int, enc: Int): String? {
        if (from >= to) return null
        val cs: Charset = when (enc) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        return String(d, from, to - from, cs).trimEnd('\u0000')
    }

    private fun synchsafe(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0x7F) shl 21) or ((b[o + 1].toInt() and 0x7F) shl 14) or ((b[o + 2].toInt() and 0x7F) shl 7) or (b[o + 3].toInt() and 0x7F)

    private fun int32(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    private fun le32(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0xFF)) or ((b[o + 1].toLong() and 0xFF) shl 8) or ((b[o + 2].toLong() and 0xFF) shl 16) or ((b[o + 3].toLong() and 0xFF) shl 24)

    private fun deUnsync(b: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(b.size)
        var i = 0
        while (i < b.size) {
            out.write(b[i].toInt())
            if ((b[i].toInt() and 0xFF) == 0xFF && i + 1 < b.size && b[i + 1].toInt() == 0) i++
            i++
        }
        return out.toByteArray()
    }

    // ---------- Vorbis comments (FLAC, Ogg Vorbis, Opus) ----------
    private fun flac(src: ByteSource): String? {
        var pos = 4L
        repeat(64) {
            val h = src.read(pos, 4)
            if (h.size < 4) return null
            val last = h[0].toInt() and 0x80 != 0
            val type = h[0].toInt() and 0x7F
            val len = ((h[1].toInt() and 0xFF) shl 16) or ((h[2].toInt() and 0xFF) shl 8) or (h[3].toInt() and 0xFF)
            if (type == 4) return vorbisComments(src.read(pos + 4, len), 0)
            pos += 4 + len
            if (last) return null
        }
        return null
    }

    private fun ogg(src: ByteSource): String? {
        // Join the payloads of the first pages; the comment packet sits right after the first header.
        val joined = java.io.ByteArrayOutputStream()
        var pos = 0L
        var pages = 0
        while (pages < 40 && joined.size() < MAX_TAG) {
            val h = src.read(pos, 27)
            if (h.size < 27 || String(h, 0, 4, Charsets.ISO_8859_1) != "OggS") break
            val segs = h[26].toInt() and 0xFF
            val table = src.read(pos + 27, segs)
            val len = table.sumOf { it.toInt() and 0xFF }
            if (pages > 0) joined.write(src.read(pos + 27 + segs, len))
            pos += 27 + segs + len
            pages++
        }
        val data = joined.toByteArray()
        val opus = indexOf(data, "OpusTags".toByteArray(Charsets.ISO_8859_1))
        if (opus >= 0) return vorbisComments(data, opus + 8)
        val vorbis = indexOf(data, byteArrayOf(3) + "vorbis".toByteArray(Charsets.ISO_8859_1))
        if (vorbis >= 0) return vorbisComments(data, vorbis + 7)
        return null
    }

    private fun vorbisComments(d: ByteArray, start: Int): String? {
        var p = start
        if (p + 4 > d.size) return null
        val vendorLen = le32(d, p).toInt(); p += 4 + vendorLen
        if (vendorLen < 0 || p + 4 > d.size) return null
        val count = le32(d, p).toInt(); p += 4
        var synced: String? = null
        var plain: String? = null
        for (i in 0 until count.coerceAtMost(10_000)) {
            if (p + 4 > d.size) break
            val len = le32(d, p).toInt(); p += 4
            if (len < 0 || p + len > d.size) break
            val c = String(d, p, len, Charsets.UTF_8); p += len
            val eq = c.indexOf('=')
            if (eq <= 0) continue
            val key = c.substring(0, eq).uppercase()
            val value = c.substring(eq + 1)
            when (key) {
                "SYNCEDLYRICS" -> synced = synced ?: value
                "LYRICS", "UNSYNCEDLYRICS" -> plain = plain ?: value
            }
        }
        return synced ?: plain
    }

    // ---------- MP4 / M4A ----------
    private val LYR = byteArrayOf(0xA9.toByte(), 'l'.code.toByte(), 'y'.code.toByte(), 'r'.code.toByte())

    private fun mp4(src: ByteSource): String? {
        val moov = findAtom(src, 0, src.size, "moov") ?: return null
        val udta = findAtom(src, moov.first, moov.second, "udta") ?: return null
        val meta = findAtom(src, udta.first, udta.second, "meta") ?: return null
        val ilst = findAtom(src, meta.first + 4, meta.second, "ilst") ?: return null // meta is a full box
        val lyr = findAtom(src, ilst.first, ilst.second, null, LYR) ?: return null
        val data = findAtom(src, lyr.first, lyr.second, "data") ?: return null
        val len = (data.second - data.first - 8).toInt()
        if (len <= 0 || len > MAX_TAG) return null
        return String(src.read(data.first + 8, len), Charsets.UTF_8)
    }

    /** Finds a child atom between [from] and [to]; returns the bounds of its payload. */
    private fun findAtom(src: ByteSource, from: Long, to: Long, name: String?, raw: ByteArray? = null): Pair<Long, Long>? {
        var pos = from
        val want = raw ?: name!!.toByteArray(Charsets.ISO_8859_1)
        var guard = 0
        while (pos + 8 <= to && guard++ < 4096) {
            val h = src.read(pos, 16)
            if (h.size < 8) return null
            var size = int32(h, 0).toLong() and 0xFFFFFFFFL
            var header = 8L
            if (size == 1L && h.size >= 16) {
                size = (int32(h, 8).toLong() shl 32) or (int32(h, 12).toLong() and 0xFFFFFFFFL)
                header = 16
            } else if (size == 0L) size = to - pos
            if (size < header) return null
            if (h.copyOfRange(4, 8).contentEquals(want)) return (pos + header) to minOf(pos + size, to)
            pos += size
        }
        return null
    }

    private fun indexOf(hay: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..hay.size - needle.size) {
            for (j in needle.indices) if (hay[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }

    fun looksSynced(text: String): Boolean = Regex("""(?m)^\s*\[\d{1,3}:\d{1,2}""").containsMatchIn(text)
}
