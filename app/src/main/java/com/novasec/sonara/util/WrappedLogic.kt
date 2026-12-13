package com.novasec.sonara.util

import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId

/** One listen, as Wrapped needs it. */
data class WrapEvent(
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val genre: String?,
    val startedAt: Long,
    val listenedMs: Long,
    val counted: Boolean,
)

data class WrapRank(val name: String, val detail: String, val plays: Int, val minutes: Long, val songId: Long = -1L, val albumId: Long = -1L)

enum class ListeningTime(val title: String, val blurb: String) {
    EARLY_BIRD("Early bird", "Most of your listening happened between 5 and 11 in the morning."),
    DAYTIME("Daytime listener", "Your music filled the hours between 11 and 5."),
    EVENING("Evening unwinder", "Evenings from 5 to 10 were your time for music."),
    NIGHT_OWL("Night owl", "You did most of your listening after 10 at night."),
}

data class WrappedSummary(
    val year: Int,
    val minutes: Long,
    val plays: Int,
    val songs: Int,
    val artists: Int,
    val topSongs: List<WrapRank>,
    val topArtists: List<WrapRank>,
    val topAlbums: List<WrapRank>,
    val topGenres: List<WrapRank>,
    val topMonth: Month?,
    val topMonthMinutes: Long,
    val busiestDay: LocalDate?,
    val busiestDayMinutes: Long,
    val longestStreak: Int,
    val listeningTime: ListeningTime?,
    val firstSong: WrapRank?,
) {
    val isEmpty: Boolean get() = plays == 0
}

object WrappedLogic {

    fun yearBounds(year: Int, zone: ZoneId): Pair<Long, Long> {
        val start = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        return start to end
    }

    fun build(year: Int, events: List<WrapEvent>, zone: ZoneId): WrappedSummary {
        val inYear = events.filter { Instant.ofEpochMilli(it.startedAt).atZone(zone).year == year }
        val counted = inYear.filter { it.counted }
        val totalMs = inYear.sumOf { it.listenedMs }

        fun minutes(ms: Long) = ms / 60_000

        val topSongs = counted.groupBy { it.songId }.map { (id, list) ->
            val last = list.last()
            WrapRank(last.title, last.artist, list.size, minutes(list.sumOf { it.listenedMs }), songId = id)
        }.sortedWith(compareByDescending<WrapRank> { it.plays }.thenByDescending { it.minutes }.thenBy { it.name }).take(5)

        val artistPlays = HashMap<String, MutableList<WrapEvent>>()
        for (e in counted) for (a in LibraryLogic.splitArtists(e.artist)) artistPlays.getOrPut(a) { mutableListOf() }.add(e)
        val topArtists = artistPlays.map { (name, list) ->
            val songs = list.map { it.songId }.distinct().size
            WrapRank(name, "$songs song${if (songs == 1) "" else "s"}", list.size, minutes(list.sumOf { it.listenedMs }))
        }.sortedWith(compareByDescending<WrapRank> { it.plays }.thenByDescending { it.minutes }.thenBy { it.name }).take(5)

        val topAlbums = counted.groupBy { it.albumId }.map { (id, list) ->
            val last = list.last()
            WrapRank(last.album, last.artist, list.size, minutes(list.sumOf { it.listenedMs }), songId = last.songId, albumId = id)
        }.sortedWith(compareByDescending<WrapRank> { it.plays }.thenByDescending { it.minutes }.thenBy { it.name }).take(5)

        val topGenres = counted.filter { !it.genre.isNullOrBlank() }.groupBy { it.genre!!.trim() }.map { (g, list) ->
            WrapRank(g, "", list.size, minutes(list.sumOf { it.listenedMs }))
        }.sortedWith(compareByDescending<WrapRank> { it.plays }.thenBy { it.name }).take(3)

        val byMonth = inYear.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(zone).month }.mapValues { (_, l) -> l.sumOf { it.listenedMs } }
        val topMonth = byMonth.maxByOrNull { it.value }

        val byDay = inYear.groupBy { StatsLogic.day(it.startedAt, zone) }.mapValues { (_, l) -> l.sumOf { it.listenedMs } }
        val busiest = byDay.maxWithOrNull(compareBy<Map.Entry<LocalDate, Long>> { it.value }.thenBy { it.key })

        val byPart = inYear.groupBy { partOfDay(Instant.ofEpochMilli(it.startedAt).atZone(zone).hour) }.mapValues { (_, l) -> l.sumOf { it.listenedMs } }
        val part = byPart.maxByOrNull { it.value }?.key

        val first = counted.minByOrNull { it.startedAt }?.let { WrapRank(it.title, it.artist, 1, 0, songId = it.songId) }

        return WrappedSummary(
            year = year,
            minutes = minutes(totalMs),
            plays = counted.size,
            songs = counted.map { it.songId }.distinct().size,
            artists = artistPlays.size,
            topSongs = topSongs,
            topArtists = topArtists,
            topAlbums = topAlbums,
            topGenres = topGenres,
            topMonth = topMonth?.key,
            topMonthMinutes = minutes(topMonth?.value ?: 0),
            busiestDay = busiest?.key,
            busiestDayMinutes = minutes(busiest?.value ?: 0),
            longestStreak = StatsLogic.longestStreak(byDay.keys),
            listeningTime = if (inYear.isEmpty()) null else part,
            firstSong = first,
        )
    }

    fun partOfDay(hour: Int): ListeningTime = when (hour) {
        in 5..10 -> ListeningTime.EARLY_BIRD
        in 11..16 -> ListeningTime.DAYTIME
        in 17..21 -> ListeningTime.EVENING
        else -> ListeningTime.NIGHT_OWL
    }

    /** Years that have any listening, newest first, from the first recorded listen to [currentYear]. */
    fun years(firstEventAt: Long?, currentYear: Int, zone: ZoneId): List<Int> {
        val first = firstEventAt?.let { Instant.ofEpochMilli(it).atZone(zone).year } ?: return listOf(currentYear)
        return (currentYear downTo minOf(first, currentYear)).toList()
    }
}
