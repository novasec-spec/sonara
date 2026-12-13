package com.novasec.sonara

import com.novasec.sonara.data.SongSort
import com.novasec.sonara.util.LibraryLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryLogicTest {
    @Test fun sortIgnoresLeadingArticlesAndAccents() {
        val songs = listOf(song(1, "The Zebra"), song(2, "Ébano"), song(3, "apple"), song(4, "A Moon"))
        assertEquals(listOf(3L, 2L, 4L, 1L), LibraryLogic.sort(songs, SongSort.TITLE, false).map { it.id })
        assertEquals(listOf(1L, 4L, 2L, 3L), LibraryLogic.sort(songs, SongSort.TITLE, true).map { it.id })
    }

    @Test fun albumsGroupByIdAndOrderTracks() {
        val songs = listOf(song(1, "b", albumId = 7, track = 2, album = "X"), song(2, "a", albumId = 7, track = 1, album = "X"), song(3, albumId = 8, album = "Y"))
        val albums = LibraryLogic.albums(songs)
        assertEquals(2, albums.size)
        assertEquals(listOf(2L, 1L), albums.first { it.id == 7L }.songs.map { it.id })
    }

    @Test fun albumArtistWinsOverTrackArtists() {
        val songs = listOf(song(1, artist = "Guest", albumArtist = "Main"), song(2, artist = "Other", albumArtist = "Main"))
        assertEquals("Main", LibraryLogic.albums(songs).single().artist)
    }

    @Test fun splitsFeaturedArtists() {
        assertEquals(listOf("Sauti Sol", "Nyashinski"), LibraryLogic.splitArtists("Sauti Sol feat. Nyashinski"))
        assertEquals(listOf("A", "B", "C"), LibraryLogic.splitArtists("A, B & C"))
        assertEquals(listOf("Solo"), LibraryLogic.splitArtists("Solo"))
    }

    @Test fun artistsIncludeFeaturedSongs() {
        val songs = listOf(song(1, artist = "A feat. B"), song(2, artist = "B"))
        val artists = LibraryLogic.artists(songs, LibraryLogic.albums(songs))
        assertEquals(2, artists.first { it.name == "B" }.songs.size)
    }

    @Test fun excludedFoldersCoverSubfolders() {
        val ex = setOf("/storage/emulated/0/WhatsApp")
        assertTrue(LibraryLogic.isExcluded("/storage/emulated/0/WhatsApp/Media", ex))
        assertTrue(LibraryLogic.isExcluded("/storage/emulated/0/WhatsApp", ex))
        assertFalse(LibraryLogic.isExcluded("/storage/emulated/0/WhatsAppBackup", ex))
    }

    @Test fun duplicatesNeedCloseDurations() {
        val songs = listOf(
            song(1, "Hello!", "Adele", durationMs = 295_000),
            song(2, "hello", "adele", durationMs = 296_500),
            song(3, "Hello", "Adele", durationMs = 400_000),
            song(4, "Other", "Adele"),
        )
        val groups = LibraryLogic.duplicates(songs)
        assertEquals(1, groups.size)
        assertEquals(setOf(1L, 2L), groups.single().map { it.id }.toSet())
    }

    @Test fun searchRanksTitleMatchesFirst() {
        val songs = listOf(song(1, "Love Me", artist = "X"), song(2, "Other", artist = "Love Band"), song(3, "Lovely"), song(4, "Unrelated"))
        val r = LibraryLogic.search(songs, "love")
        assertEquals(listOf(1L, 3L, 2L), r.map { it.id })
        assertTrue(LibraryLogic.search(songs, "   ").isEmpty())
    }

    @Test fun searchNeedsEveryWord() {
        val songs = listOf(song(1, "Night Drive", artist = "Kaytra"), song(2, "Night", artist = "Other"))
        assertEquals(listOf(1L), LibraryLogic.search(songs, "night kaytra").map { it.id })
    }

    @Test fun genresSkipBlank() {
        val songs = listOf(song(1, genre = "Afrobeat"), song(2, genre = " "), song(3, genre = null), song(4, genre = "Afrobeat"))
        val g = LibraryLogic.genres(songs)
        assertEquals(1, g.size)
        assertEquals(2, g.single().songs.size)
    }
}
