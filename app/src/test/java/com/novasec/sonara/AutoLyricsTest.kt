package com.novasec.sonara

import com.novasec.sonara.util.AutoLyricsLogic
import com.novasec.sonara.util.HeardSegment
import com.novasec.sonara.util.HeardToken
import com.novasec.sonara.util.HeardWord
import com.novasec.sonara.util.LyricsEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AutoLyricsTest {
    private fun tok(s: String, t0: Long, t1: Long) = HeardToken(s.toByteArray(Charsets.UTF_8), t0, t1)

    /** Words spoken one after another, [stepMs] apart, starting at [startMs]. */
    private fun spoken(text: String, startMs: Long, stepMs: Long = 400): List<HeardWord> =
        text.split(" ").mapIndexed { i, w -> HeardWord(w, startMs + i * stepMs, startMs + (i + 1) * stepMs) }

    @Test fun joinsTokensIntoWords() {
        val words = AutoLyricsLogic.wordsFromTokens(listOf(tok(" Hel", 0, 100), tok("lo", 100, 200), tok(" world", 250, 600), tok(",", 600, 610)))
        assertEquals(listOf("Hello", "world,"), words.map { it.text })
        assertEquals(0L, words[0].startMs)
        assertEquals(250L, words[1].startMs)
    }

    @Test fun joinsLettersSplitAcrossTokens() {
        // "é" is two bytes in UTF-8; a model can hand them over in two tokens.
        val e = "é".toByteArray(Charsets.UTF_8)
        val words = AutoLyricsLogic.wordsFromTokens(listOf(HeardToken(" caf".toByteArray() + e.copyOfRange(0, 1), 0, 100), HeardToken(e.copyOfRange(1, 2), 100, 200)))
        assertEquals("café", words.single().text)
    }

    @Test fun normalizesWords() {
        assertEquals("cafe", AutoLyricsLogic.normalize("Café!"))
        assertEquals("dont", AutoLyricsLogic.normalize("don't"))
        assertEquals("", AutoLyricsLogic.normalize("..."))
        assertEquals("habari", AutoLyricsLogic.normalize("Habari,"))
    }

    @Test fun buildsLyricsAndDropsNoise() {
        val segs = listOf(
            HeardSegment(0, 4000, " [Music]"),
            HeardSegment(5000, 8000, " The quick brown fox"),
            HeardSegment(8000, 9000, " Thanks for watching!"),
            HeardSegment(9000, 12000, " jumps over the lazy dog", noSpeechProb = 0.1f),
            HeardSegment(12000, 15000, " nothing here", noSpeechProb = 0.9f),
            HeardSegment(30000, 33000, " ♪ Back again ♪"),
        )
        val l = AutoLyricsLogic.buildLyrics(segs)
        assertTrue(l.synced)
        assertEquals(listOf("The quick brown fox", "jumps over the lazy dog", "", "Back again"), l.lines.map { it.text })
        assertEquals(5000L, l.lines[0].timeMs)
        assertEquals(30000L, l.lines[3].timeMs)
    }

    @Test fun stopsAModelRepeatingItself() {
        val segs = (0 until 10).map { HeardSegment(it * 3000L, it * 3000L + 2500, " I love you") }
        val l = AutoLyricsLogic.buildLyrics(segs)
        assertEquals(3, l.lines.size)
    }

    @Test fun splitsLongStretchesOnWordTimes() {
        val words = spoken("one two three four five six seven eight nine ten eleven twelve thirteen fourteen", 1000)
        val seg = HeardSegment(1000, words.last().endMs, words.joinToString(" ") { it.text }, words = words)
        val l = AutoLyricsLogic.buildLyrics(listOf(seg), maxChars = 30)
        assertTrue(l.lines.size >= 3)
        assertEquals(1000L, l.lines[0].timeMs)
        assertTrue(l.lines.zipWithNext().all { (a, b) -> a.timeMs < b.timeMs })
        assertEquals(words.joinToString(" ") { it.text }, l.lines.joinToString(" ") { it.text })
    }

    @Test fun alignsLyricsToWhatWasHeard() {
        val lines = listOf("The quick brown fox", "jumps over the lazy dog", "", "Music makes the world feel bright")
        // The model mishears some words and misses others, as it does with singing.
        val heard = spoken("the quick brown box", 2000) + spoken("jump over a lazy dog", 6000) + spoken("music make the world fill bright", 14000)
        val a = AutoLyricsLogic.align(lines, heard, 30000)
        assertNotNull(a)
        a!!
        assertTrue("coverage ${a.coverage}", a.coverage > 0.6f)
        assertTrue(abs(a.lines[0].timeMs - 2000) <= 400)
        assertTrue(abs(a.lines[1].timeMs - 6000) <= 400)
        assertTrue(abs(a.lines[3].timeMs - 14000) <= 400)
        // The blank line sits between its neighbours.
        assertTrue(a.lines[2].timeMs in a.lines[1].timeMs..a.lines[3].timeMs)
        assertEquals("", a.lines[2].text)
    }

    @Test fun alignsWhenTheIntroHasNoise() {
        val lines = listOf("Hello darkness my old friend", "I've come to talk with you again")
        val heard = spoken("la la la", 0) + spoken("hello darkness my old friend", 10000) + spoken("ive come to talk with you again", 15000)
        val a = AutoLyricsLogic.align(lines, heard, 20000)!!
        assertTrue(abs(a.lines[0].timeMs - 10000) <= 400)
        assertTrue(abs(a.lines[1].timeMs - 15000) <= 400)
    }

    @Test fun fillsLinesNobodyHeard() {
        val lines = listOf("First line here", "zzz qqq xxx", "Third line here", "never heard at all")
        val heard = spoken("first line here", 1000) + spoken("third line here", 9000)
        val a = AutoLyricsLogic.align(lines, heard, 20000)!!
        assertTrue(a.lines[1].timeMs in 1001 until 9000)
        assertTrue(a.lines[3].timeMs > a.lines[2].timeMs)
        assertTrue(a.lines[3].timeMs < 20000)
    }

    @Test fun refusesWhenNothingMatches() {
        val lines = listOf("completely different words", "nothing alike at all")
        val heard = spoken("banana orange apple grape", 0)
        assertNull(AutoLyricsLogic.align(lines, heard, 10000))
    }

    @Test fun alignedTimesNeverGoBackwards() {
        val lines = listOf("a b c", "d e f", "a b c", "g h i")
        val heard = spoken("a b c d e f g h i a b c", 0, 500)
        val a = AutoLyricsLogic.align(lines, heard, 20000)!!
        assertTrue(a.lines.zipWithNext().all { (x, y) -> x.timeMs <= y.timeMs })
    }

    @Test fun editorKeepsTimesWhenTextChanges() {
        val old = listOf(LyricsEdit.DraftLine("one", 1000), LyricsEdit.DraftLine("two", 2000), LyricsEdit.DraftLine("three", 3000))
        val new = LyricsEdit.fromText("zero\none\nthree\nfour", old)
        assertEquals(listOf("zero", "one", "three", "four"), new.map { it.text })
        assertEquals(listOf(null, 1000L, 3000L, null), new.map { it.timeMs })
    }

    @Test fun editorBuildsSyncedOrPlain() {
        val plain = LyricsEdit.build(listOf(LyricsEdit.DraftLine("a", null), LyricsEdit.DraftLine("b", null)), 60000)
        assertFalse(plain.synced)
        val partial = LyricsEdit.build(listOf(LyricsEdit.DraftLine("a", 1000), LyricsEdit.DraftLine("b", null), LyricsEdit.DraftLine("c", 5000), LyricsEdit.DraftLine("d", null)), 60000)
        assertTrue(partial.synced)
        assertEquals(listOf(1000L, 3000L, 5000L, 8000L), partial.lines.map { it.timeMs })
        assertTrue(partial.toLrc().startsWith("[00:01.00]a"))
    }

    @Test fun editorIgnoresBackwardTaps() {
        val l = LyricsEdit.build(listOf(LyricsEdit.DraftLine("a", 5000), LyricsEdit.DraftLine("b", 2000), LyricsEdit.DraftLine("c", 9000)), 60000)
        assertEquals(listOf(5000L, 7000L, 9000L), l.lines.map { it.timeMs })
    }

    @Test fun nextLineToTap() {
        val lines = listOf(LyricsEdit.DraftLine("a", 1000), LyricsEdit.DraftLine("b", null), LyricsEdit.DraftLine("c", null))
        assertEquals(1, LyricsEdit.nextToTap(lines))
        assertEquals(0, LyricsEdit.nextToTap(lines.map { it.copy(timeMs = null) }))
        assertEquals(2, LyricsEdit.nextToTap(lines.map { it.copy(timeMs = 1L) }))
    }

    // A quiet stretch, then sound from 3.0 s to 5.0 s, then quiet again; 10 ms frames.
    private fun energyWithSoundAt(fromMs: Int, toMs: Int, totalMs: Int = 8000, bed: Float = 0.002f) =
        FloatArray(totalMs / 10) { f -> if (f * 10 in fromMs until toMs) 0.3f else bed }

    @Test fun wordsStartingInSilenceMoveToWhereTheSoundStarts() {
        val seg = HeardSegment(0, 6000, "Every river finds", words = listOf(
            HeardWord("Every", 0, 1120), HeardWord("river", 1120, 2240), HeardWord("finds", 3000, 3360)))
        val out = AutoLyricsLogic.snapToOnsets(listOf(seg), energyWithSoundAt(3000, 5000)).single()
        assertEquals(3000L, out.startMs)
        assertEquals(listOf(3000L, 3000L, 3000L), out.words.map { it.startMs })
    }

    @Test fun wordsOverSteadyMusicKeepTheirTimes() {
        val seg = HeardSegment(0, 6000, "Every river", words = listOf(HeardWord("Every", 500, 1000), HeardWord("river", 1000, 1500)))
        val music = FloatArray(800) { 0.2f + (it % 7) * 0.01f }
        val out = AutoLyricsLogic.snapToOnsets(listOf(seg), music).single()
        assertEquals(listOf(500L, 1000L), out.words.map { it.startMs })
    }

    @Test fun keepQuietKeepsStretchesTheModelDoubted() {
        val segs = listOf(
            HeardSegment(0, 2000, "every river", noSpeechProb = 0.9f, words = listOf(HeardWord("every", 0, 500), HeardWord("river", 500, 900))),
            HeardSegment(2000, 4000, "bright stars", words = listOf(HeardWord("bright", 2000, 2500), HeardWord("stars", 2500, 3000))))
        assertEquals(2, AutoLyricsLogic.allWords(segs).size)
        assertEquals(4, AutoLyricsLogic.allWords(segs, keepQuiet = true).size)
    }

    @Test fun attentionTimesAreUsedForWordStartsWhenPresent() {
        val toks = listOf(
            HeardToken(" every".toByteArray(), 0, 1120, alignedMs = 3360),
            HeardToken(" river".toByteArray(), 1120, 2240, alignedMs = 3840),
            HeardToken(" finds".toByteArray(), 3000, 3360))
        val words = AutoLyricsLogic.wordsFromTokens(toks)
        assertEquals(listOf(3110L, 3590L, 3000L), words.map { it.startMs })
    }
}
