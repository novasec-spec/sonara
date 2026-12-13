package com.novasec.sonara

import com.novasec.sonara.data.Song

fun song(
    id: Long,
    title: String = "Song $id",
    artist: String = "Artist",
    album: String = "Album",
    albumId: Long = 1,
    durationMs: Long = 200_000,
    track: Int = 0,
    dateAdded: Long = id,
    folder: String = "/Music",
    genre: String? = null,
    albumArtist: String? = null,
    path: String = "$folder/$title.mp3",
) = Song(id, title, artist, album, albumId, albumArtist, durationMs, track, 2024, dateAdded, 1000, "audio/mpeg", path, folder, genre, 320_000)
