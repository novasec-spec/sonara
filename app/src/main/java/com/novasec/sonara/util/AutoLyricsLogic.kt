package com.novasec.sonara.util

import java.text.Normalizer
import java.util.Locale

/** One word the speech model heard, with when it was sung. */
data class HeardWord(val text: String, val startMs: Long, val endMs: Long)

/** One stretch of words the speech model heard (roughly a line or a sentence). */
data class HeardSegment(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    /** The model's own guess that this stretch holds no speech at all (0 to 1). */
    val noSpeechProb: Float = 0f,
    val words: List<HeardWord> = emptyList(),
)

/**
 * A raw token from the speech model: its bytes (may be part of a multi-byte letter) and times.
 * [alignedMs] is the model's attention-based (DTW) time for the token, or -1 when there is none;
 * it is much closer to when the word is sung than [startMs].
 */
data class HeardToken(val bytes: ByteArray, val startMs: Long, val endMs: Long, val alignedMs: Long = -1)

/**
 * Turns what the on-device speech model heard into lyrics, and lines up lyrics you already have
 * with the song. Plain Kotlin so it can be unit-tested on a computer.
 */
object AutoLyricsLogic {

    private const val DTW_LEAD_MS = 250L

    /** Phrases speech models tend to "hear" in music that has no words. */
    private val JUNK = listOf(
        "thank you for watching", "thanks for watching", "please subscribe", "subscribe to",
        "subtitles by", "subtitled by", "captions by", "transcribed by", "amara.org", "translated by",
        "music playing", "instrumental music", "upbeat music", "background music",
    )

    /**
     * Joins tokens into words. A token that starts with a space (or the first one) starts a new word;
     * the rest are glued on. Bytes are joined first, so letters split across tokens come out whole.
     */
    fun wordsFromTokens(tokens: List<HeardToken>): List<HeardWord> {
        val words = ArrayList<HeardWord>()
        var buf = java.io.ByteArrayOutputStream()
        var start = -1L
        var end = -1L
        fun flush() {
            if (buf.size() > 0) {
                val text = String(buf.toByteArray(), Charsets.UTF_8).trim()
                if (text.isNotEmpty() && normalize(text).isNotEmpty()) words += HeardWord(text, start.coerceAtLeast(0), end.coerceAtLeast(start))
            }
            buf = java.io.ByteArrayOutputStream()
            start = -1L
        }
        for (t in tokens) {
            if (t.bytes.isEmpty()) continue
            val startsWord = t.bytes[0] == ' '.code.toByte()
            if (startsWord) flush()
            // DTW times land a little after the word starts (about 0.3 s on the test songs).
            if (start < 0) start = if (t.alignedMs >= 0) (t.alignedMs - DTW_LEAD_MS).coerceAtLeast(0) else t.startMs
            end = t.endMs
            buf.write(t.bytes)
        }
        flush()
        return words
    }

    /** Lowercase letters and digits only, accents removed, for comparing words. */
    fun normalize(word: String): String {
        val n = Normalizer.normalize(word.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        val sb = StringBuilder(n.length)
        for (ch in n) {
            if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
            if (Character.isLetterOrDigit(ch)) sb.append(ch)
        }
        return sb.toString()
    }

    private fun cleanText(raw: String): String {
        var s = raw
            .replace(Regex("""\[[^\]]*]"""), " ")   // [Music], [BLANK_AUDIO]
            .replace(Regex("""\([^)]*\)"""), " ")    // (music), (singing)
            .replace(Regex("""\*[^*]*\*"""), " ")    // *music*
            .replace("♪", " ").replace("♫", " ").replace("🎵", " ").replace("🎶", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        s = s.trim('-', ' ', '.', ',').trim()
        return s
    }

    private fun isJunk(text: String): Boolean {
        val low = text.lowercase(Locale.ROOT)
        if (normalize(text).isEmpty()) return true
        return JUNK.any { low.contains(it) }
    }

    /**
     * Builds synced lyrics from what the model heard: drops stretches it thinks are silence or
     * music, the stock phrases models invent over music, and runs where it got stuck repeating
     * itself. Long stretches are split into lines of about [maxChars]. A "• • •" break goes in
     * where nothing was sung for [gapMs] or more.
     */
    fun buildLyrics(segments: List<HeardSegment>, maxChars: Int = 42, gapMs: Long = 9000): Lyrics {
        val lines = ArrayList<LyricLine>()
        var lastText = ""
        var repeats = 0
        var lastEnd = 0L
        for (seg in segments.sortedBy { it.startMs }) {
            if (seg.noSpeechProb > 0.6f) continue
            val text = cleanText(seg.text)
            if (text.isEmpty() || isJunk(text)) continue
            val key = normalize(text)
            if (key == lastText) {
                repeats++
                if (repeats >= 3) continue // stuck: a chorus repeats, a model looping repeats forever
            } else {
                repeats = 0
                lastText = key
            }
            if (lines.isNotEmpty() && seg.startMs - lastEnd >= gapMs) lines += LyricLine(lastEnd + 1000, "")
            lines += splitSegment(seg, text, maxChars)
            lastEnd = maxOf(lastEnd, seg.endMs)
        }
        // A gap marker right at the start is pointless.
        while (lines.isNotEmpty() && lines.first().text.isBlank()) lines.removeAt(0)
        val sorted = lines.sortedBy { it.timeMs }
        return Lyrics(sorted, synced = true)
    }

    private fun splitSegment(seg: HeardSegment, text: String, maxChars: Int): List<LyricLine> {
        if (text.length <= maxChars || seg.words.size < 2) return listOf(LyricLine(seg.startMs, text))
        // Split on the model's own words so every line keeps a real start time.
        val words = seg.words.filter { cleanText(it.text).isNotEmpty() }
        if (words.size < 2) return listOf(LyricLine(seg.startMs, text))
        val total = words.sumOf { cleanText(it.text).length + 1 }
        val parts = ((total + maxChars - 1) / maxChars).coerceAtLeast(1)
        val target = total / parts + 1
        val out = ArrayList<LyricLine>()
        var cur = StringBuilder()
        var curStart = words.first().startMs
        for (w in words) {
            val t = cleanText(w.text)
            if (cur.isNotEmpty() && cur.length + 1 + t.length > target && out.size < parts - 1) {
                out += LyricLine(curStart, cur.toString())
                cur = StringBuilder()
                curStart = w.startMs
            }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(t)
        }
        if (cur.isNotEmpty()) out += LyricLine(curStart, cur.toString())
        return out
    }

    /**
     * All words in the order they were heard, ready for [align]. With [keepQuiet] the model's
     * "probably no speech" guess is ignored: when timing lyrics we already know there are words,
     * and on quiet or spoken passages that guess throws real lines away.
     */
    fun allWords(segments: List<HeardSegment>, keepQuiet: Boolean = false): List<HeardWord> =
        segments.filter { (keepQuiet || it.noSpeechProb <= 0.6f) && !isJunk(cleanText(it.text)) }
            .sortedBy { it.startMs }
            .flatMap { s -> s.words.ifEmpty { evenWords(s) } }

    /** A stretch with no word times: spread its words evenly across it. */
    private fun evenWords(s: HeardSegment): List<HeardWord> {
        val ws = s.text.split(Regex("\\s+")).filter { normalize(it).isNotEmpty() }
        if (ws.isEmpty()) return emptyList()
        val step = ((s.endMs - s.startMs).coerceAtLeast(1)) / ws.size
        return ws.mapIndexed { i, w -> HeardWord(w, s.startMs + i * step, s.startMs + (i + 1) * step) }
    }

    /** Loudness of the audio in frames of [frameMs] (RMS), from 16 kHz mono samples. */
    fun frameEnergy(pcm: FloatArray, rate: Int = 16_000, frameMs: Int = 10): FloatArray {
        val size = rate * frameMs / 1000
        val frames = pcm.size / size
        return FloatArray(frames) { f ->
            var sum = 0.0
            for (k in f * size until (f + 1) * size) sum += pcm[k] * pcm[k]
            kotlin.math.sqrt(sum / size).toFloat()
        }
    }

    /**
     * The speech model's word times often start in the silence before a word. Where a word starts
     * in a quiet stretch, move it to where the sound actually begins (within [searchMs]). Words over
     * steady music are left alone, since there is no quiet stretch to go by. Later words in the
     * stretch move with it so the order stays right. Segment starts follow their first word.
     */
    fun snapToOnsets(segments: List<HeardSegment>, energy: FloatArray, frameMs: Int = 10, searchMs: Long = 5000): List<HeardSegment> {
        if (energy.size < 20) return segments
        val sorted = energy.sorted()
        val floor = sorted[sorted.size / 5]
        val peak = sorted[(sorted.size * 98) / 100]
        if (peak <= 0f) return segments
        val quiet = maxOf(floor * 2.5f, peak * 0.04f)
        val loud = maxOf(floor * 4f, peak * 0.12f)
        if (loud <= quiet) return segments
        fun frame(ms: Long) = (ms / frameMs).toInt().coerceIn(0, energy.size - 1)
        fun isQuietAt(ms: Long): Boolean {
            val f = frame(ms)
            val until = minOf(energy.size, f + 5)
            for (k in f until until) if (energy[k] > quiet) return false
            return true
        }
        fun onsetAfter(ms: Long, limitMs: Long): Long? {
            var f = frame(ms)
            val last = frame(limitMs)
            while (f < last) {
                if (energy[f] >= loud) {
                    var held = 0
                    while (f + held < energy.size && energy[f + held] >= loud * 0.6f && held < 5) held++
                    if (held >= 5) return f.toLong() * frameMs
                }
                f++
            }
            return null
        }
        return segments.map { seg ->
            if (seg.words.isEmpty()) {
                if (!isQuietAt(seg.startMs)) return@map seg
                val on = onsetAfter(seg.startMs, minOf(seg.endMs, seg.startMs + searchMs)) ?: return@map seg
                return@map seg.copy(startMs = on)
            }
            val words = seg.words.toMutableList()
            var floorMs = 0L
            for (i in words.indices) {
                var w = words[i]
                if (w.startMs < floorMs) w = w.copy(startMs = floorMs, endMs = maxOf(w.endMs, floorMs))
                if (isQuietAt(w.startMs)) {
                    val limit = minOf(maxOf(seg.endMs, w.endMs), w.startMs + searchMs)
                    val on = onsetAfter(w.startMs, limit)
                    if (on != null && on > w.startMs) {
                        w = w.copy(startMs = on, endMs = maxOf(w.endMs, on))
                        floorMs = on
                    }
                }
                words[i] = w
            }
            seg.copy(startMs = words.first().startMs, words = words)
        }
    }

    /** How the result of [align] went. */
    data class Alignment(val lines: List<LyricLine>, val matchedWords: Int, val totalWords: Int) {
        val coverage: Float get() = if (totalWords == 0) 0f else matchedWords.toFloat() / totalWords
    }

    private fun similar(a: String, b: String): Int {
        if (a.isEmpty() || b.isEmpty()) return -1
        if (a == b) return 3
        val d = editDistance(a, b)
        val longest = maxOf(a.length, b.length)
        return when {
            longest >= 4 && d <= 1 -> 2
            longest >= 7 && d <= 2 -> 2
            longest >= 5 && (a.startsWith(b) || b.startsWith(a)) && minOf(a.length, b.length) >= 3 -> 1
            else -> -2
        }
    }

    fun editDistance(a: String, b: String): Int {
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            System.arraycopy(cur, 0, prev, 0, cur.size)
        }
        return prev[b.length]
    }

    /**
     * Gives each of your lyric [lines] a time, by matching its words to the words the model heard
     * ([heard], in order). Word mistakes are expected: lines only need some of their words heard.
     * Lines with nothing heard get a time between their neighbours. Blank lines stay blank and
     * sit between the lines around them. Returns null when too few words match to trust the result.
     */
    fun align(lines: List<String>, heard: List<HeardWord>, durationMs: Long, minCoverage: Float = 0.2f): Alignment? {
        val lyricWords = ArrayList<Pair<String, Int>>() // normalized word, line index
        lines.forEachIndexed { li, line ->
            line.split(Regex("[\\s\\-–—/]+")).map { normalize(it) }.filter { it.isNotEmpty() }.forEach { lyricWords += it to li }
        }
        val heardNorm = heard.map { normalize(it.text) }.withIndex().filter { it.value.isNotEmpty() }
        val n = lyricWords.size
        val m = heardNorm.size
        if (n == 0 || m == 0) return null
        if (n.toLong() * m > 6_000_000L) return null // far longer than any song

        // Needleman-Wunsch with cheap gaps on both sides: lyrics the model missed, and words it
        // invented or heard twice.
        val gapLyric = -1
        val gapHeard = -1
        val score = Array(n + 1) { IntArray(m + 1) }
        val move = Array(n + 1) { ByteArray(m + 1) } // 1 = match/mismatch, 2 = skip lyric word, 3 = skip heard word
        for (i in 1..n) { score[i][0] = score[i - 1][0] + gapLyric; move[i][0] = 2 }
        for (j in 1..m) { score[0][j] = 0; move[0][j] = 3 } // free to skip heard words before the lyrics start
        for (i in 1..n) {
            val a = lyricWords[i - 1].first
            for (j in 1..m) {
                val diag = score[i - 1][j - 1] + similar(a, heardNorm[j - 1].value)
                val up = score[i - 1][j] + gapLyric
                val left = score[i][j - 1] + if (i == n) 0 else gapHeard // free after the lyrics end
                if (diag >= up && diag >= left) { score[i][j] = diag; move[i][j] = 1 }
                else if (up >= left) { score[i][j] = up; move[i][j] = 2 }
                else { score[i][j] = left; move[i][j] = 3 }
            }
        }
        // Trace back: which heard word each lyric word matched (only real matches count).
        val matchOf = IntArray(n) { -1 }
        var i = n
        var j = m
        while (i > 0 || j > 0) {
            when (move[i][j].toInt()) {
                1 -> {
                    if (similar(lyricWords[i - 1].first, heardNorm[j - 1].value) > 0) matchOf[i - 1] = heardNorm[j - 1].index
                    i--; j--
                }
                2 -> i--
                else -> j--
            }
        }
        val matched = matchOf.count { it >= 0 }
        if (matched.toFloat() / n < minCoverage) return null

        // A time for each line: its first matched word, moved back by the words sung before it.
        val times = arrayOfNulls<Long>(lines.size)
        val firstWordOfLine = HashMap<Int, Int>()
        lyricWords.forEachIndexed { k, (_, li) -> if (li !in firstWordOfLine) firstWordOfLine[li] = k }
        for (li in lines.indices) {
            val first = firstWordOfLine[li] ?: continue
            var k = first
            while (k < n && lyricWords[k].second == li) {
                val h = matchOf[k]
                if (h >= 0) {
                    val wordsBefore = k - first
                    times[li] = (heard[h].startMs - wordsBefore * 350L).coerceAtLeast(0)
                    break
                }
                k++
            }
        }
        // Keep the order: a time earlier than an earlier line's is not trusted.
        var last = -1L
        for (li in lines.indices) {
            val t = times[li] ?: continue
            if (t < last) times[li] = null else last = t
        }
        // Fill the gaps between known times, sharing out by how many words each line has.
        val weight = lines.map { l -> l.split(Regex("\\s+")).count { normalize(it).isNotEmpty() }.coerceAtLeast(1).toDouble() }
        val end = if (durationMs > 0) durationMs else (heard.lastOrNull()?.endMs ?: 0L) + 3000
        var li = 0
        while (li < lines.size) {
            if (times[li] != null) { li++; continue }
            val runStart = li
            while (li < lines.size && times[li] == null) li++
            val before = if (runStart > 0) times[runStart - 1] else null
            val after = if (li < lines.size) times[li] else null
            val count = li - runStart
            when {
                before != null && after != null -> {
                    // Share the time between the known line before and the next known line.
                    val ws = (runStart - 1 until li).map { weight[it] }
                    val total = ws.sum()
                    var acc = 0.0
                    for (k in 0 until count) {
                        acc += ws[k]
                        times[runStart + k] = before + ((after - before) * (acc / total)).toLong()
                    }
                }
                before != null -> {
                    // After the last match: about 3 seconds a line, but never past the end.
                    for (k in 0 until count) times[runStart + k] = minOf(before + (k + 1) * 3000L, end - 500).coerceAtLeast(before)
                }
                after != null -> {
                    for (k in 0 until count) times[runStart + k] = (after - (count - k) * 3000L).coerceAtLeast(0)
                }
                else -> for (k in 0 until count) times[runStart + k] = k * 3000L
            }
        }
        val out = lines.indices.map { LyricLine(times[it] ?: 0L, lines[it].trim()) }
        // Final safety: never go backwards.
        var prev = 0L
        val mono = out.map { l -> val t = maxOf(l.timeMs, prev); prev = t; l.copy(timeMs = t) }
        return Alignment(mono, matched, n)
    }
}

/** Helpers for the lyrics editor, where you type lyrics and tap along to time them. */
object LyricsEdit {
    /** One line in the editor: its words and, once tapped, its time. */
    data class DraftLine(val text: String, val timeMs: Long?)

    /** Lines to start the editor with, from saved lyrics (keeps times) or plain text. */
    fun fromLyrics(lyrics: Lyrics?): List<DraftLine> =
        lyrics?.lines?.map { DraftLine(it.text, if (lyrics.synced) it.timeMs else null) } ?: emptyList()

    /** The words of the draft as plain text, one lyric line per text line. */
    fun toText(lines: List<DraftLine>): String = lines.joinToString("\n") { it.text }

    /**
     * New lines from edited text, keeping a line's time when the same words are still in the
     * same order (lines can be added, removed or changed around them).
     */
    fun fromText(text: String, old: List<DraftLine>): List<DraftLine> {
        val newLines = text.replace("\r\n", "\n").split('\n').map { it.trimEnd() }
            .dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }
        // Longest common subsequence on the line texts.
        val a = old.map { it.text.trim() }
        val b = newLines.map { it.trim() }
        val l = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
            l[i][j] = if (a[i] == b[j]) l[i + 1][j + 1] + 1 else maxOf(l[i + 1][j], l[i][j + 1])
        }
        val times = arrayOfNulls<Long>(b.size)
        var i = 0
        var j = 0
        while (i < a.size && j < b.size) {
            when {
                a[i] == b[j] -> { times[j] = old[i].timeMs; i++; j++ }
                l[i + 1][j] >= l[i][j + 1] -> i++
                else -> j++
            }
        }
        return newLines.mapIndexed { k, t -> DraftLine(t, times[k]) }
    }

    /**
     * The LRC text to save. Every line timed: synced lyrics. None timed: plain lyrics. Some timed:
     * the rest get times between their timed neighbours, so the lyrics still follow the song.
     */
    fun build(lines: List<DraftLine>, durationMs: Long): Lyrics {
        if (lines.none { it.timeMs != null }) return Lyrics(lines.map { LyricLine(0, it.text) }, synced = false)
        val times = lines.map { it.timeMs }.toMutableList()
        // Ignore taps that go backwards in time.
        var last = -1L
        for (k in times.indices) { val t = times[k] ?: continue; if (t < last) times[k] = null else last = t }
        var k = 0
        while (k < times.size) {
            if (times[k] != null) { k++; continue }
            val s = k
            while (k < times.size && times[k] == null) k++
            val before = if (s > 0) times[s - 1] else null
            val after = if (k < times.size) times[k] else null
            val count = k - s
            for (x in 0 until count) times[s + x] = when {
                before != null && after != null -> before + (after - before) * (x + 1) / (count + 1)
                before != null -> if (durationMs > 0) minOf(before + (x + 1) * 3000L, durationMs) else before + (x + 1) * 3000L
                after != null -> (after - (count - x) * 3000L).coerceAtLeast(0)
                else -> x * 3000L
            }
        }
        return Lyrics(lines.indices.map { LyricLine(times[it] ?: 0L, lines[it].text) }, synced = true)
    }

    /** The line the next tap should time: the first line after the last timed one. */
    fun nextToTap(lines: List<DraftLine>): Int {
        val lastTimed = lines.indexOfLast { it.timeMs != null }
        return (lastTimed + 1).coerceAtMost(lines.size - 1).coerceAtLeast(0)
    }
}
