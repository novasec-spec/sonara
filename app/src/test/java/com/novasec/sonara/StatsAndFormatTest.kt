package com.novasec.sonara

import com.novasec.sonara.util.Format
import com.novasec.sonara.util.StatsLogic
import com.novasec.sonara.util.TimedListen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class StatsAndFormatTest {
    private val zone = ZoneId.of("Africa/Nairobi")
    private val today = LocalDate.of(2026, 12, 13)
    private fun at(d: LocalDate) = d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun durations() {
        assertEquals("0:00", Format.duration(0))
        assertEquals("3:05", Format.duration(185_000))
        assertEquals("1:01:01", Format.duration(3_661_000))
    }

    @Test fun listeningTime() {
        assertEquals("under a minute", Format.listening(30_000))
        assertEquals("45 min", Format.listening(45 * 60_000L))
        assertEquals("2 h 5 min", Format.listening(125 * 60_000L))
    }

    @Test fun sizesAndCounts() {
        assertEquals("1.5 MB", Format.size(1_572_864))
        assertEquals("1 song", Format.songs(1))
        assertEquals("3 songs", Format.songs(3))
    }

    @Test fun dailyTotalsFillGaps() {
        val ev = listOf(TimedListen(at(today), 60_000), TimedListen(at(today), 30_000), TimedListen(at(today.minusDays(2)), 10_000), TimedListen(at(today.minusDays(30)), 5))
        val totals = StatsLogic.dailyTotals(ev, today, 7, zone)
        assertEquals(7, totals.size)
        assertEquals(today, totals.last().first)
        assertEquals(90_000L, totals.last().second)
        assertEquals(10_000L, totals[4].second)
        assertEquals(0L, totals[5].second)
    }

    @Test fun streaks() {
        val days = setOf(today.minusDays(1), today.minusDays(2), today.minusDays(3), today.minusDays(10), today.minusDays(11))
        assertEquals(3, StatsLogic.currentStreak(days, today))
        assertEquals(4, StatsLogic.currentStreak(days + today, today))
        assertEquals(0, StatsLogic.currentStreak(setOf(today.minusDays(5)), today))
        assertEquals(3, StatsLogic.longestStreak(days))
    }

    @Test fun playThreshold() {
        assertTrue(StatsLogic.countsAsPlay(30_000, 240_000))
        assertFalse(StatsLogic.countsAsPlay(29_000, 240_000))
        assertTrue(StatsLogic.countsAsPlay(10_000, 20_000))
    }
}
