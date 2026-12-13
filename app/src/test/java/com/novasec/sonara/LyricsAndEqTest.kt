package com.novasec.sonara

import com.novasec.sonara.util.ArraySource
import com.novasec.sonara.util.EqLogic
import com.novasec.sonara.util.Lrc
import com.novasec.sonara.util.TagLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class LyricsAndEqTest {
    // ---------- LRC ----------
    @Test fun parsesSyncedLrcWithMetaAndRepeats() {
        val l = Lrc.parse(
            """
            [ar:Signal Choir]
            [ti:Night Drive]
            [00:12.50]Second
            [00:05.00][00:20.00]Chorus
            [00:01]First
            """.trimIndent(),
        )
        assertTrue(l.synced)
        assertEquals(listOf(1000L, 5000L, 12500L, 20000L), l.lines.map { it.timeMs })
        assertEquals(listOf("First", "Chorus", "Second", "Chorus"), l.lines.map { it.text })
    }

    @Test fun appliesOffsetAndStripsWordTimes() {
        val l = Lrc.parse("[offset:+500]\n[00:02.00]<00:02.00>Hello <00:02.40>there")
        assertEquals(1500L, l.lines.single().timeMs)
        assertEquals("Hello there", l.lines.single().text)
    }

    @Test fun threeDigitFractionsAreMilliseconds() {
        assertEquals(61_234L, Lrc.parse("[01:01.234]x").lines.single().timeMs)
        assertEquals(61_200L, Lrc.parse("[01:01.2]x").lines.single().timeMs)
    }

    @Test fun plainTextIsNotSynced() {
        val l = Lrc.parse("\n\nLine one\nLine two\n\n")
        assertFalse(l.synced)
        assertEquals(listOf("Line one", "Line two"), l.lines.map { it.text })
    }

    @Test fun indexAtFindsCurrentLine() {
        val lines = Lrc.parse("[00:01.00]a\n[00:03.00]b\n[00:05.00]c").lines
        assertEquals(-1, Lrc.indexAt(lines, 500))
        assertEquals(0, Lrc.indexAt(lines, 1000))
        assertEquals(1, Lrc.indexAt(lines, 4999))
        assertEquals(2, Lrc.indexAt(lines, 99_000))
    }

    @Test fun roundTripsToLrc() {
        val text = "[00:01.50]a\n[01:02.00]b"
        assertEquals(text, Lrc.parse(text).toLrc())
    }

    // ---------- Tags ----------
    private fun synchsafe(n: Int) = byteArrayOf(((n shr 21) and 0x7F).toByte(), ((n shr 14) and 0x7F).toByte(), ((n shr 7) and 0x7F).toByte(), (n and 0x7F).toByte())
    private fun be32(n: Int) = byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte())
    private fun le32(n: Int) = byteArrayOf(n.toByte(), (n ushr 8).toByte(), (n ushr 16).toByte(), (n ushr 24).toByte())

    private fun id3v23(vararg frames: Pair<String, ByteArray>): ByteArray {
        val body = ByteArrayOutputStream()
        frames.forEach { (id, data) -> body.write(id.toByteArray()); body.write(be32(data.size)); body.write(byteArrayOf(0, 0)); body.write(data) }
        body.write(ByteArray(32)) // padding
        val b = body.toByteArray()
        return "ID3".toByteArray() + byteArrayOf(3, 0, 0) + synchsafe(b.size) + b + ByteArray(64) { 0x55 }
    }

    @Test fun readsUtf16UsltFromId3v23() {
        val text = "[00:01.00]Ünïcode line"
        val data = byteArrayOf(1) + "eng".toByteArray() + byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0, 0) + text.toByteArray(Charsets.UTF_16)
        val got = TagLyrics.read(ArraySource(id3v23("TIT2" to byteArrayOf(3, 'x'.code.toByte()), "USLT" to data)))
        assertEquals(text, got)
    }

    @Test fun readsSyltAsLrc() {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(3) + "eng".toByteArray() + byteArrayOf(2, 1) + byteArrayOf(0))
        out.write("Hello".toByteArray()); out.write(0); out.write(be32(1500))
        out.write("World".toByteArray()); out.write(0); out.write(be32(4000))
        val got = TagLyrics.read(ArraySource(id3v23("SYLT" to out.toByteArray())))!!
        val l = Lrc.parse(got)
        assertTrue(l.synced)
        assertEquals(listOf(1500L to "Hello", 4000L to "World"), l.lines.map { it.timeMs to it.text })
    }

    @Test fun readsFlacVorbisComment() {
        val comments = listOf("TITLE=Song", "LYRICS=[00:02.00]From FLAC")
        val vc = ByteArrayOutputStream()
        val vendor = "test".toByteArray()
        vc.write(le32(vendor.size)); vc.write(vendor); vc.write(le32(comments.size))
        comments.forEach { c -> val b = c.toByteArray(); vc.write(le32(b.size)); vc.write(b) }
        val block = vc.toByteArray()
        val streamInfo = ByteArray(34)
        val file = "fLaC".toByteArray() +
            byteArrayOf(0, 0, 0, 34) + streamInfo +
            byteArrayOf(0x84.toByte(), (block.size shr 16).toByte(), (block.size shr 8).toByte(), block.size.toByte()) + block
        assertEquals("[00:02.00]From FLAC", TagLyrics.read(ArraySource(file)))
    }

    @Test fun noLyricsGivesNull() {
        assertNull(TagLyrics.read(ArraySource(id3v23("TIT2" to byteArrayOf(3, 'x'.code.toByte())))))
        assertNull(TagLyrics.read(ArraySource(ByteArray(100))))
        assertNull(TagLyrics.read(ArraySource("ID3".toByteArray() + byteArrayOf(3, 0, 0, 0x7F, 0x7F, 0x7F, 0x7F))))
    }

    // ---------- Equalizer ----------
    @Test fun gainsMatchReferenceBandsExactly() {
        val ref = listOf(1f, 2f, 3f, 4f, 5f)
        val got = EqLogic.gainsForBands(ref, EqLogic.REF_HZ)
        got.zip(ref).forEach { (a, b) -> assertEquals(b, a, 0.001f) }
    }

    @Test fun gainsInterpolateAndClampAtEdges() {
        val ref = listOf(0f, 0f, 6f, 0f, 0f)
        val got = EqLogic.gainsForBands(ref, listOf(20, 500, 910, 20000))
        assertEquals(0f, got[0], 0.001f)
        assertTrue(got[1] > 0f && got[1] < 6f)
        assertEquals(6f, got[2], 0.001f)
        assertEquals(0f, got[3], 0.001f)
    }

    @Test fun millibelsAreClamped() {
        assertEquals(1500.toShort(), EqLogic.toMillibels(20f, -1500, 1500))
        assertEquals(1200.toShort(), EqLogic.toMillibels(12f, -1500, 1500))
        assertEquals((-1500).toShort(), EqLogic.toMillibels(-20f, -1500, 1500))
        assertEquals(350.toShort(), EqLogic.toMillibels(3.5f, -1500, 1500))
    }

    @Test fun customPresetsRoundTrip() {
        val p = listOf(EqLogic.Preset("custom:Car", "Car", listOf(3f, 1.5f, 0f, -2f, 4f), custom = true))
        val back = EqLogic.decodeCustom(EqLogic.encodeCustom(p))
        assertEquals(p, back)
        assertTrue(EqLogic.decodeCustom("broken\nname|1,2").isEmpty())
    }

    @Test fun everyBuiltInPresetHasFiveBands() {
        EqLogic.BUILT_IN.forEach { assertEquals(it.name, 5, it.gainsDb.size) }
        assertEquals(EqLogic.BUILT_IN.size, EqLogic.BUILT_IN.map { it.id }.toSet().size)
    }
}
