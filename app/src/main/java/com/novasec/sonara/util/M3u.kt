package com.novasec.sonara.util

import com.novasec.sonara.data.Song

/** Plain M3U import and export, so playlists move to and from other players. */
object M3u {
    data class Entry(val path: String, val title: String?)

    fun export(songs: List<Song>): String = buildString {
        append("#EXTM3U\n")
        for (s in songs) {
            append("#EXTINF:").append(s.durationMs / 1000).append(',').append(s.artist).append(" - ").append(s.title).append('\n')
            append(s.path).append('\n')
        }
    }

    fun parse(text: String): List<Entry> {
        val out = mutableListOf<Entry>()
        var pendingTitle: String? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim().removePrefix("﻿")
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                pendingTitle = line.substringAfter(',', "").trim().ifEmpty { null }
                continue
            }
            if (line.startsWith("#")) continue
            out += Entry(line.replace('\\', '/'), pendingTitle)
            pendingTitle = null
        }
        return out
    }

    /** Finds library songs for playlist entries: exact path, then file name, then "Artist - Title". */
    fun match(entries: List<Entry>, songs: List<Song>): List<Song> {
        val byPath = songs.associateBy { it.path }
        val byName = songs.groupBy { it.path.substringAfterLast('/').lowercase() }
        val byLabel = songs.groupBy { "${it.artist} - ${it.title}".lowercase() }
        return entries.mapNotNull { e ->
            byPath[e.path]
                ?: byName[e.path.substringAfterLast('/').lowercase()]?.firstOrNull()
                ?: e.title?.let { byLabel[it.lowercase()]?.firstOrNull() }
        }
    }
}
