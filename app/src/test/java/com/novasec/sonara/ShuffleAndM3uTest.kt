package com.novasec.sonara

import com.novasec.sonara.ui.screens.buildDailyMix
import com.novasec.sonara.util.M3u
import com.novasec.sonara.util.ShuffleLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ShuffleAndM3uTest {
    @Test fun shuffleKeepsEveryItem() {
        val items = (1..50).toList()
        val out = ShuffleLogic.smartShuffle(items, { (it % 5).toString() }, Random(4))
        assertEquals(items.toSet(), out.toSet())
        assertEquals(items.size, out.size)
    }

    @Test fun shuffleSpreadsOutSameArtist() {
        val items = (1..40).map { if (it <= 20) "A$it" else "B$it" }
        repeat(20) { seed ->
            val out = ShuffleLogic.smartShuffle(items, { it.take(1) }, Random(seed))
            val adjacent = out.zipWithNext().count { (a, b) -> a[0] == b[0] }
            assertTrue("seed $seed had $adjacent repeats", adjacent <= 2)
        }
    }

    @Test fun m3uRoundTrip() {
        val songs = listOf(song(1, "One", path = "/Music/one.mp3"), song(2, "Two", path = "/Music/two.flac"))
        val text = M3u.export(songs)
        assertTrue(text.startsWith("#EXTM3U"))
        val entries = M3u.parse(text)
        assertEquals(listOf("/Music/one.mp3", "/Music/two.flac"), entries.map { it.path })
        assertEquals(songs, M3u.match(entries, songs))
    }

    @Test fun m3uMatchesByFileNameAndLabel() {
        val lib = listOf(song(1, "Sunrise", artist = "Nviiri", path = "/storage/emulated/0/Music/sunrise.mp3"), song(2, "Moon", artist = "Bien", path = "/x/moon.ogg"))
        val text = "﻿#EXTM3U\r\n#EXTINF:200,Nviiri - Sunrise\r\nC:\\Users\\john\\Music\\sunrise.mp3\r\n#EXTINF:100,Bien - Moon\r\nmissing/elsewhere.mp3\r\nnot-here.mp3\r\n"
        val matched = M3u.match(M3u.parse(text), lib)
        assertEquals(listOf(1L, 2L), matched.map { it.id })
    }

    @Test fun dailyMixIsStablePerDay() {
        val songs = (1..40L).map { song(it) }
        val a = buildDailyMix(songs, setOf(1, 2, 3), setOf(5, 6), 100)
        val b = buildDailyMix(songs, setOf(1, 2, 3), setOf(5, 6), 100)
        assertEquals(a, b)
        assertTrue(a.size >= 8)
        assertEquals(a.size, a.map { it.id }.toSet().size)
        assertTrue(buildDailyMix(songs.take(5), emptySet(), emptySet(), 1).isEmpty())
    }
}
