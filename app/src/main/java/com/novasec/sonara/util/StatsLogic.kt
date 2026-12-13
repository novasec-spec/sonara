package com.novasec.sonara.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class TimedListen(val startedAt: Long, val listenedMs: Long)

object StatsLogic {
    fun day(epochMs: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()

    /** Listening ms per day for the [days] days ending [today], oldest first. */
    fun dailyTotals(events: List<TimedListen>, today: LocalDate, days: Int, zone: ZoneId): List<Pair<LocalDate, Long>> {
        val start = today.minusDays((days - 1).toLong())
        val map = HashMap<LocalDate, Long>()
        for (e in events) {
            val d = day(e.startedAt, zone)
            if (!d.isBefore(start) && !d.isAfter(today)) map[d] = (map[d] ?: 0L) + e.listenedMs
        }
        return (0 until days).map { start.plusDays(it.toLong()) }.map { it to (map[it] ?: 0L) }
    }

    /** Consecutive days with listening, counting back from today (or yesterday if nothing yet today). */
    fun currentStreak(listenDays: Set<LocalDate>, today: LocalDate): Int {
        var d = if (today in listenDays) today else today.minusDays(1)
        var n = 0
        while (d in listenDays) { n++; d = d.minusDays(1) }
        return n
    }

    fun longestStreak(listenDays: Set<LocalDate>): Int {
        var best = 0
        for (d in listenDays) {
            if (d.minusDays(1) in listenDays) continue
            var n = 0
            var x = d
            while (x in listenDays) { n++; x = x.plusDays(1) }
            if (n > best) best = n
        }
        return best
    }

    /** A play counts once the listener heard 30 s or half the track, whichever is shorter. */
    fun countsAsPlay(listenedMs: Long, durationMs: Long): Boolean {
        val threshold = if (durationMs > 0) minOf(30_000L, durationMs / 2) else 30_000L
        return listenedMs >= threshold
    }
}
