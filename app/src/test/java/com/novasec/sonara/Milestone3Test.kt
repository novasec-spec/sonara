package com.novasec.sonara

import com.novasec.sonara.util.AudioMix
import com.novasec.sonara.util.ListeningTime
import com.novasec.sonara.util.TagField
import com.novasec.sonara.util.TagLogic
import com.novasec.sonara.util.WrapEvent
import com.novasec.sonara.util.WrappedLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import java.time.ZoneId
import kotlin.math.abs

class Milestone3Test {

    // --- Balance and mono ---

    @Test fun balanceCentreKeepsBothSidesFull() {
        assertEquals(1f to 1f, AudioMix.balanceGains(0f))
    }

    @Test fun balanceLowersOnlyTheFarSide() {
        val (l, r) = AudioMix.balanceGains(0.25f)
        assertEquals(0.75f, l, 1e-6f)
        assertEquals(1f, r, 1e-6f)
        assertEquals(1f to 0f, AudioMix.balanceGains(-3f)) // clamped to full left
    }

    @Test fun monoAveragesBothChannels() {
        val (l, r) = AudioMix.mixFrame(1000, -1000, 1f, 1f, mono = true)
        assertEquals(0.toShort(), l)
        assertEquals(0.toShort(), r)
        val (l2, r2) = AudioMix.mixFrame(2000, 4000, 1f, 0.5f, mono = true)
        assertEquals(3000.toShort(), l2)
        assertEquals(1500.toShort(), r2)
    }

    @Test fun mixingNeverWrapsAround() {
        assertEquals(Short.MAX_VALUE, AudioMix.clip16(40000f))
        assertEquals(Short.MIN_VALUE, AudioMix.clip16(-40000f))
    }

    // --- Crossfade ---

    @Test fun crossfadeKeepsPowerSteady() {
        for (i in 0..10) {
            val (o, n) = AudioMix.crossfadeGains(i / 10f)
            assertEquals(1f, o * o + n * n, 1e-4f)
        }
        assertEquals(1f to 0f, AudioMix.crossfadeGains(0f).let { (a, b) -> round(a) to round(b) })
        assertEquals(0f to 1f, AudioMix.crossfadeGains(1f).let { (a, b) -> round(a) to round(b) })
    }

    private fun round(f: Float) = if (abs(f) < 1e-6f) 0f else if (abs(f - 1f) < 1e-6f) 1f else f

    private fun input(position: Long, fade: Long = 6000, duration: Long = 200_000, next: Long = 180_000, hasNext: Boolean = true,
                      repeatOne: Boolean = false, stopAfter: Boolean = false, sameAlbum: Boolean = false, skipAlbums: Boolean = true) =
        AudioMix.CrossfadeInput(fade, duration, position, next, hasNext, repeatOne, stopAfter, sameAlbum, skipAlbums)

    @Test fun crossfadeStartsOnlyInTheLastSeconds() {
        assertFalse(AudioMix.shouldStartCrossfade(input(100_000)))
        assertTrue(AudioMix.shouldStartCrossfade(input(195_000)))
        assertFalse(AudioMix.shouldStartCrossfade(input(200_000))) // already at the end
    }

    @Test fun crossfadeStaysOffWhenItShould() {
        assertFalse(AudioMix.shouldStartCrossfade(input(195_000, fade = 0)))
        assertFalse(AudioMix.shouldStartCrossfade(input(195_000, hasNext = false)))
        assertFalse(AudioMix.shouldStartCrossfade(input(195_000, repeatOne = true)))
        assertFalse(AudioMix.shouldStartCrossfade(input(195_000, stopAfter = true)))
        assertFalse(AudioMix.shouldStartCrossfade(input(195_000, sameAlbum = true)))
        assertTrue(AudioMix.shouldStartCrossfade(input(195_000, sameAlbum = true, skipAlbums = false)))
        assertFalse(AudioMix.shouldStartCrossfade(input(10_000, duration = 15_000))) // short clip
        assertFalse(AudioMix.shouldStartCrossfade(input(195_000, next = 10_000))) // short next song
    }

    @Test fun fadeLengthFitsWhatIsLeft() {
        assertEquals(6000L, AudioMix.fadeLength(6000, 9000))
        assertEquals(2500L, AudioMix.fadeLength(6000, 2500))
        assertEquals(300L, AudioMix.fadeLength(6000, 50))
    }

    // --- Tag editing ---

    @Test fun commonValueOnlyWhenAllMatch() {
        assertEquals("Rock", TagLogic.common(listOf("Rock", " Rock ")))
        assertNull(TagLogic.common(listOf("Rock", "Jazz")))
    }

    @Test fun validationCatchesBadInput() {
        val bad = TagLogic.validate(mapOf(TagField.YEAR to "99", TagField.TRACK to "0", TagField.TITLE to "  "))
        assertEquals(setOf(TagField.YEAR, TagField.TRACK, TagField.TITLE), bad.keys)
        assertTrue(TagLogic.validate(mapOf(TagField.YEAR to "2024", TagField.TRACK to "7", TagField.TITLE to "Song")).isEmpty())
        assertTrue(TagLogic.validate(mapOf(TagField.YEAR to "", TagField.TRACK to "")).isEmpty()) // blank clears
        assertEquals(setOf(TagField.ALBUM), TagLogic.validate(mapOf(TagField.ALBUM to "x".repeat(251))).keys)
    }

    @Test fun onlyEditedFieldsAreWritten() {
        val original = mapOf(TagField.ALBUM to "Old", TagField.GENRE to null, TagField.ARTIST to "Same")
        val edited = mapOf(TagField.ALBUM to " New ", TagField.GENRE to "", TagField.ARTIST to "Same")
        assertEquals(mapOf(TagField.ALBUM to "New"), TagLogic.changes(original, edited))
        // Mixed values left blank stay untouched; typed ones are written to every song.
        assertEquals(mapOf(TagField.GENRE to "Jazz"), TagLogic.changes(original, mapOf(TagField.GENRE to "Jazz")))
        // Clearing a shared value writes a blank.
        assertEquals(mapOf(TagField.ARTIST to ""), TagLogic.changes(original, mapOf(TagField.ARTIST to "")))
    }

    // --- Wrapped ---

    private val zone = ZoneId.of("Africa/Nairobi")
    private fun at(y: Int, m: Int, d: Int, h: Int) = LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()
    private fun ev(song: Long, artist: String, album: Long, time: Long, ms: Long = 180_000, counted: Boolean = true, genre: String? = "Pop") =
        WrapEvent(song, "Song $song", artist, "Album $album", album, genre, time, ms, counted)

    @Test fun wrappedRanksAndTotals() {
        val events = listOf(
            ev(1, "Ada", 10, at(2026, 3, 1, 22)),
            ev(1, "Ada", 10, at(2026, 3, 2, 23)),
            ev(1, "Ada", 10, at(2026, 3, 3, 21)),
            ev(2, "Ada feat. Ben", 10, at(2026, 3, 3, 23)),
            ev(3, "Cy", 20, at(2026, 7, 9, 8), genre = "Jazz"),
            ev(4, "Cy", 20, at(2026, 7, 9, 9), ms = 10_000, counted = false),
            ev(5, "Old", 30, at(2025, 12, 31, 12)), // last year: left out
        )
        val s = WrappedLogic.build(2026, events, zone)
        assertEquals(5, s.plays)
        assertEquals(3, s.songs)
        assertEquals((5 * 180_000L + 10_000L) / 60_000, s.minutes)
        assertEquals("Song 1", s.topSongs.first().name)
        assertEquals(3, s.topSongs.first().plays)
        assertEquals("Ada", s.topArtists.first().name)
        assertEquals(4, s.topArtists.first().plays)
        assertTrue(s.topArtists.any { it.name == "Ben" })
        assertEquals("Album 10", s.topAlbums.first().name)
        assertEquals("Pop", s.topGenres.first().name)
        assertEquals(Month.MARCH, s.topMonth)
        assertEquals(LocalDate.of(2026, 3, 3), s.busiestDay)
        assertEquals(3, s.longestStreak)
        assertEquals(ListeningTime.NIGHT_OWL, s.listeningTime)
        assertEquals("Song 1", s.firstSong?.name)
        assertFalse(s.isEmpty)
    }

    @Test fun wrappedEmptyYear() {
        val s = WrappedLogic.build(2024, emptyList(), zone)
        assertTrue(s.isEmpty)
        assertNull(s.listeningTime)
        assertNull(s.topMonth)
    }

    @Test fun wrappedYearsAndParts() {
        assertEquals(listOf(2026), WrappedLogic.years(null, 2026, zone))
        assertEquals(listOf(2026, 2025, 2024), WrappedLogic.years(at(2024, 5, 1, 12), 2026, zone))
        assertEquals(ListeningTime.EARLY_BIRD, WrappedLogic.partOfDay(6))
        assertEquals(ListeningTime.DAYTIME, WrappedLogic.partOfDay(13))
        assertEquals(ListeningTime.EVENING, WrappedLogic.partOfDay(19))
        assertEquals(ListeningTime.NIGHT_OWL, WrappedLogic.partOfDay(2))
        val (start, end) = WrappedLogic.yearBounds(2026, zone)
        assertEquals(at(2026, 1, 1, 0), start)
        assertEquals(at(2027, 1, 1, 0), end)
    }
}
