package com.novasec.sonara.util

import com.novasec.sonara.data.Album
import com.novasec.sonara.data.Artist
import com.novasec.sonara.data.Folder
import com.novasec.sonara.data.Genre
import com.novasec.sonara.data.Song
import com.novasec.sonara.data.SongSort
import java.text.Normalizer
import java.util.Locale

/** Pure library logic, kept free of Android types so it is unit tested on the JVM. */
object LibraryLogic {

    fun sortKey(text: String): String {
        val t = text.trim().lowercase(Locale.ROOT)
        val stripped = when {
            t.startsWith("the ") -> t.removePrefix("the ")
            t.startsWith("a ") -> t.removePrefix("a ")
            else -> t
        }
        return Normalizer.normalize(stripped, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
    }

    fun sort(songs: List<Song>, sort: SongSort, descending: Boolean): List<Song> {
        val sorted = when (sort) {
            SongSort.TITLE -> songs.sortedBy { sortKey(it.title) }
            SongSort.ARTIST -> songs.sortedWith(compareBy<Song>({ sortKey(it.artist) }, { sortKey(it.album) }, { it.track }))
            SongSort.ALBUM -> songs.sortedWith(compareBy<Song>({ sortKey(it.album) }, { it.track }, { sortKey(it.title) }))
            SongSort.DURATION -> songs.sortedBy { it.durationMs }
            SongSort.DATE_ADDED -> songs.sortedBy { it.dateAddedSec }
        }
        return if (descending) sorted.reversed() else sorted
    }

    fun albums(songs: List<Song>): List<Album> =
        songs.groupBy { it.albumId }.map { (id, list) ->
            val tracks = list.sortedWith(compareBy<Song>({ it.track }, { sortKey(it.title) }))
            val artist = tracks.firstNotNullOfOrNull { it.albumArtist?.takeIf { a -> a.isNotBlank() } }
                ?: tracks.groupingBy { it.artist }.eachCount().maxByOrNull { it.value }?.key ?: ""
            Album(id, tracks.first().album, artist, tracks.maxOf { it.year }, tracks)
        }.sortedBy { sortKey(it.title) }

    /** Splits "A feat. B" / "A, B" / "A & B" style artist strings into primary artists. */
    fun splitArtists(artist: String): List<String> =
        artist.split(Regex("\\s*(;|/|,| feat\\. | ft\\. | featuring | & | x )\\s*", RegexOption.IGNORE_CASE))
            .map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(artist) }

    fun artists(songs: List<Song>, albums: List<Album>): List<Artist> {
        val byArtist = LinkedHashMap<String, MutableList<Song>>()
        for (s in songs) for (a in splitArtists(s.artist)) byArtist.getOrPut(a) { mutableListOf() }.add(s)
        return byArtist.map { (name, list) ->
            val albumIds = list.map { it.albumId }.toSet()
            Artist(name, list.sortedBy { sortKey(it.title) }, albums.filter { it.id in albumIds })
        }.sortedBy { sortKey(it.name) }
    }

    fun folders(songs: List<Song>): List<Folder> =
        songs.groupBy { it.folder }.map { (path, list) -> Folder(path, list.sortedBy { sortKey(it.title) }) }
            .sortedBy { it.path.lowercase(Locale.ROOT) }

    fun genres(songs: List<Song>): List<Genre> =
        songs.filter { !it.genre.isNullOrBlank() }.groupBy { it.genre!!.trim() }
            .map { (name, list) -> Genre(name, list.sortedBy { sortKey(it.title) }) }
            .sortedByDescending { it.songs.size }

    fun isExcluded(folder: String, excluded: Set<String>): Boolean =
        excluded.any { ex -> folder == ex || folder.startsWith(ex.trimEnd('/') + "/") }

    /** Songs that look like the same recording: same normalised title + artist and durations within 2s. */
    fun duplicates(songs: List<Song>): List<List<Song>> {
        val groups = songs.groupBy { sortKey(it.title).replace(Regex("[^a-z0-9]"), "") + "|" + sortKey(it.artist) }
        val result = mutableListOf<List<Song>>()
        for (g in groups.values) {
            if (g.size < 2) continue
            val sorted = g.sortedBy { it.durationMs }
            var cluster = mutableListOf(sorted.first())
            for (s in sorted.drop(1)) {
                if (s.durationMs - cluster.last().durationMs <= 2000) cluster.add(s) else {
                    if (cluster.size > 1) result.add(cluster)
                    cluster = mutableListOf(s)
                }
            }
            if (cluster.size > 1) result.add(cluster)
        }
        return result
    }

    fun search(songs: List<Song>, query: String): List<Song> {
        val q = sortKey(query)
        if (q.isBlank()) return emptyList()
        val terms = q.split(' ').filter { it.isNotBlank() }
        return songs.mapNotNull { s ->
            val hay = sortKey("${s.title} ${s.artist} ${s.album} ${s.genre ?: ""}")
            if (terms.all { hay.contains(it) }) {
                val title = sortKey(s.title)
                val score = when {
                    title == q -> 0
                    title.startsWith(q) -> 1
                    title.contains(q) -> 2
                    sortKey(s.artist).startsWith(q) -> 3
                    else -> 4
                }
                score to s
            } else null
        }.sortedWith(compareBy({ it.first }, { sortKey(it.second.title) })).map { it.second }
    }

    fun matches(text: String, query: String): Boolean {
        val q = sortKey(query)
        val hay = sortKey(text)
        return q.split(' ').filter { it.isNotBlank() }.all { hay.contains(it) }
    }
}
