package com.novasec.sonara.util

data class LyricLine(val timeMs: Long, val text: String)

/** Lyrics ready to show. [synced] lyrics have a time on every line; plain ones don't. */
data class Lyrics(val lines: List<LyricLine>, val synced: Boolean) {
    val isEmpty: Boolean get() = lines.none { it.text.isNotBlank() }
    fun toLrc(): String = if (synced) lines.joinToString("\n") { "[${Lrc.stamp(it.timeMs)}]${it.text}" } else lines.joinToString("\n") { it.text }
}

/** Reads LRC lyrics (also plain text). Handles several times per line, [offset:], and word-level <mm:ss.xx> marks. */
object Lrc {
    private val TIME = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val META = Regex("""^\[([A-Za-z#]+):(.*)]\s*$""")
    private val WORD_TIME = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")

    fun parse(text: String): Lyrics {
        val clean = text.removePrefix("﻿").replace("\r\n", "\n").replace('\r', '\n')
        var offset = 0L
        val timed = ArrayList<LyricLine>()
        val plain = ArrayList<String>()
        for (raw in clean.split('\n')) {
            val line = raw.trim()
            val stamps = ArrayList<Long>()
            var rest = line
            while (true) {
                val m = TIME.find(rest) ?: break
                if (m.range.first != 0) break
                stamps += toMs(m)
                rest = rest.substring(m.range.last + 1)
            }
            if (stamps.isNotEmpty()) {
                val words = WORD_TIME.replace(rest, "").replace(Regex("\\s+"), " ").trim()
                stamps.forEach { timed += LyricLine(it, words) }
                continue
            }
            val meta = META.matchEntire(line)
            if (meta != null) {
                if (meta.groupValues[1].equals("offset", true)) offset = meta.groupValues[2].trim().removePrefix("+").toLongOrNull() ?: 0L
                continue
            }
            plain += WORD_TIME.replace(raw, "").trimEnd()
        }
        if (timed.isNotEmpty()) {
            // A positive offset shows the lyrics earlier.
            val lines = timed.map { it.copy(timeMs = (it.timeMs - offset).coerceAtLeast(0)) }.sortedBy { it.timeMs }
            return Lyrics(lines, synced = true)
        }
        val trimmed = plain.dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }
        return Lyrics(trimmed.map { LyricLine(0, it) }, synced = false)
    }

    private fun toMs(m: MatchResult): Long {
        val min = m.groupValues[1].toLong()
        val sec = m.groupValues[2].toLong()
        val frac = m.groupValues[3]
        val fracMs = when (frac.length) {
            0 -> 0L
            1 -> frac.toLong() * 100
            2 -> frac.toLong() * 10
            else -> frac.take(3).toLong()
        }
        return min * 60_000 + sec * 1000 + fracMs
    }

    /** Index of the line being sung at [positionMs], or -1 before the first line. */
    fun indexAt(lines: List<LyricLine>, positionMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= positionMs) { ans = mid; lo = mid + 1 } else hi = mid - 1
        }
        return ans
    }

    fun stamp(ms: Long): String {
        val m = ms / 60_000
        val s = (ms / 1000) % 60
        val cs = (ms % 1000) / 10
        return String.format(java.util.Locale.US, "%02d:%02d.%02d", m, s, cs)
    }
}
