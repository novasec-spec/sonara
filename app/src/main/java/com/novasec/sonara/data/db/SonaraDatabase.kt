package com.novasec.sonara.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "play_events", indices = [Index("songId"), Index("startedAt")])
data class PlayEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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

@Entity(tableName = "favorites")
data class Favorite(@PrimaryKey val songId: Long, val addedAt: Long)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "playlist_songs", indices = [Index("playlistId")])
data class PlaylistSong(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val playlistId: Long,
    val songId: Long,
    val position: Int,
)

@Entity(tableName = "search_history")
data class SearchQuery(@PrimaryKey val query: String, val at: Long)

data class SongPlayStat(val songId: Long, val plays: Int, val ms: Long, val lastAt: Long)
data class RecentPlay(val songId: Long, val lastAt: Long)
data class NamePlayStat(val name: String, val plays: Int, val ms: Long)
data class AlbumPlayStat(val albumId: Long, val album: String, val artist: String, val plays: Int, val ms: Long)
data class ListenSlice(val startedAt: Long, val listenedMs: Long)
data class PlaylistWithCount(val id: Long, val name: String, val description: String, val updatedAt: Long, val count: Int, val firstSongId: Long?)

@Dao
interface StatsDao {
    @Insert
    suspend fun insert(e: PlayEvent)

    @Query("SELECT songId, COUNT(*) AS plays, SUM(listenedMs) AS ms, MAX(startedAt) AS lastAt FROM play_events WHERE counted = 1 AND startedAt >= :since GROUP BY songId ORDER BY plays DESC, ms DESC LIMIT :limit")
    fun topSongs(since: Long, limit: Int): Flow<List<SongPlayStat>>

    @Query("SELECT songId, COUNT(*) AS plays, SUM(listenedMs) AS ms, MAX(startedAt) AS lastAt FROM play_events WHERE counted = 1 GROUP BY songId")
    fun allSongStats(): Flow<List<SongPlayStat>>

    @Query("SELECT songId, MAX(startedAt) AS lastAt FROM play_events GROUP BY songId ORDER BY lastAt DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<RecentPlay>>

    @Query("SELECT artist AS name, COUNT(*) AS plays, SUM(listenedMs) AS ms FROM play_events WHERE counted = 1 AND startedAt >= :since GROUP BY artist ORDER BY plays DESC LIMIT :limit")
    fun topArtists(since: Long, limit: Int): Flow<List<NamePlayStat>>

    @Query("SELECT genre AS name, COUNT(*) AS plays, SUM(listenedMs) AS ms FROM play_events WHERE counted = 1 AND startedAt >= :since AND genre IS NOT NULL AND genre != '' GROUP BY genre ORDER BY plays DESC LIMIT :limit")
    fun topGenres(since: Long, limit: Int): Flow<List<NamePlayStat>>

    @Query("SELECT albumId, album, artist, COUNT(*) AS plays, SUM(listenedMs) AS ms FROM play_events WHERE counted = 1 AND startedAt >= :since GROUP BY albumId ORDER BY plays DESC LIMIT :limit")
    fun topAlbums(since: Long, limit: Int): Flow<List<AlbumPlayStat>>

    @Query("SELECT startedAt, listenedMs FROM play_events WHERE startedAt >= :since ORDER BY startedAt")
    fun slices(since: Long): Flow<List<ListenSlice>>

    @Query("SELECT COUNT(*) FROM play_events WHERE counted = 1 AND startedAt >= :since")
    fun playCount(since: Long): Flow<Int>

    @Query("SELECT * FROM play_events ORDER BY startedAt DESC LIMIT :limit")
    fun history(limit: Int): Flow<List<PlayEvent>>

    @Query("SELECT * FROM play_events WHERE startedAt >= :start AND startedAt < :end ORDER BY startedAt")
    suspend fun eventsBetween(start: Long, end: Long): List<PlayEvent>

    @Query("SELECT MIN(startedAt) FROM play_events")
    suspend fun firstEventAt(): Long?

    @Query("DELETE FROM play_events")
    suspend fun clear()
}

@Dao
interface FavoriteDao {
    @Query("SELECT songId FROM favorites ORDER BY addedAt DESC")
    fun ids(): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(f: Favorite)

    @Query("DELETE FROM favorites WHERE songId = :songId")
    suspend fun remove(songId: Long)

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE songId = :songId)")
    suspend fun isFavorite(songId: Long): Boolean
}

@Dao
interface PlaylistDao {
    @Query("SELECT p.id, p.name, p.description, p.updatedAt, (SELECT COUNT(*) FROM playlist_songs s WHERE s.playlistId = p.id) AS `count`, (SELECT s.songId FROM playlist_songs s WHERE s.playlistId = p.id ORDER BY s.position LIMIT 1) AS firstSongId FROM playlists p ORDER BY p.updatedAt DESC")
    fun playlists(): Flow<List<PlaylistWithCount>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    fun playlist(id: Long): Flow<PlaylistEntity?>

    @Query("SELECT songId FROM playlist_songs WHERE playlistId = :id ORDER BY position")
    fun songIds(id: Long): Flow<List<Long>>

    @Query("SELECT songId FROM playlist_songs WHERE playlistId = :id ORDER BY position")
    suspend fun songIdsNow(id: Long): List<Long>

    @Insert
    suspend fun insertPlaylist(p: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, description = :description, updatedAt = :at WHERE id = :id")
    suspend fun rename(id: Long, name: String, description: String, at: Long)

    @Query("UPDATE playlists SET updatedAt = :at WHERE id = :id")
    suspend fun touch(id: Long, at: Long)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :id")
    suspend fun clearSongs(id: Long)

    @Insert
    suspend fun insertSongs(rows: List<PlaylistSong>)

    @Transaction
    suspend fun replaceSongs(id: Long, songIds: List<Long>, at: Long) {
        clearSongs(id)
        insertSongs(songIds.mapIndexed { i, s -> PlaylistSong(playlistId = id, songId = s, position = i) })
        touch(id, at)
    }

    @Transaction
    suspend fun delete(id: Long) {
        clearSongs(id)
        deletePlaylist(id)
    }
}

@Dao
interface SearchDao {
    @Query("SELECT `query` FROM search_history ORDER BY at DESC LIMIT 12")
    fun recent(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(q: SearchQuery)

    @Query("DELETE FROM search_history WHERE `query` = :q")
    suspend fun remove(q: String)

    @Query("DELETE FROM search_history")
    suspend fun clear()
}

@Database(
    entities = [PlayEvent::class, Favorite::class, PlaylistEntity::class, PlaylistSong::class, SearchQuery::class],
    version = 1,
    exportSchema = true,
)
abstract class SonaraDatabase : RoomDatabase() {
    abstract fun stats(): StatsDao
    abstract fun favorites(): FavoriteDao
    abstract fun playlists(): PlaylistDao
    abstract fun search(): SearchDao

    companion object {
        fun create(context: Context): SonaraDatabase =
            Room.databaseBuilder(context, SonaraDatabase::class.java, "sonara.db").build()
    }
}
