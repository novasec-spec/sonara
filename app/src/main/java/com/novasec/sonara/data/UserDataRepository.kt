package com.novasec.sonara.data

import com.novasec.sonara.data.db.Favorite
import com.novasec.sonara.data.db.PlayEvent
import com.novasec.sonara.data.db.PlaylistEntity
import com.novasec.sonara.data.db.SearchQuery
import com.novasec.sonara.data.db.SonaraDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Favorites, playlists, listening history and search history, all stored on the device. */
class UserDataRepository(val db: SonaraDatabase, private val scope: CoroutineScope) {

    val favoriteIds: StateFlow<List<Long>> = db.favorites().ids().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val favoriteSet: StateFlow<Set<Long>> = favoriteIds.map { it.toSet() }.stateIn(scope, SharingStarted.Eagerly, emptySet())

    val playlists = db.playlists().playlists().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val recentSearches = db.search().recent().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val recentPlays = db.stats().recent(60).stateIn(scope, SharingStarted.Eagerly, emptyList())
    val songStats = db.stats().allSongStats().map { list -> list.associateBy { it.songId } }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    fun toggleFavorite(songId: Long) = scope.launch {
        if (db.favorites().isFavorite(songId)) db.favorites().remove(songId)
        else db.favorites().add(Favorite(songId, System.currentTimeMillis()))
    }

    fun setFavorite(songId: Long, fav: Boolean) = scope.launch {
        if (fav) db.favorites().add(Favorite(songId, System.currentTimeMillis())) else db.favorites().remove(songId)
    }

    suspend fun createPlaylist(name: String, description: String = "", songIds: List<Long> = emptyList()): Long {
        val now = System.currentTimeMillis()
        val id = db.playlists().insertPlaylist(PlaylistEntity(name = name.trim(), description = description.trim(), createdAt = now, updatedAt = now))
        if (songIds.isNotEmpty()) db.playlists().replaceSongs(id, songIds, now)
        return id
    }

    fun renamePlaylist(id: Long, name: String, description: String) = scope.launch {
        db.playlists().rename(id, name.trim(), description.trim(), System.currentTimeMillis())
    }

    fun deletePlaylist(id: Long) = scope.launch { db.playlists().delete(id) }

    fun addToPlaylist(id: Long, songIds: List<Long>) = scope.launch {
        val cur = db.playlists().songIdsNow(id)
        db.playlists().replaceSongs(id, cur + songIds.filterNot { it in cur }, System.currentTimeMillis())
    }

    fun setPlaylistSongs(id: Long, songIds: List<Long>) = scope.launch {
        db.playlists().replaceSongs(id, songIds, System.currentTimeMillis())
    }

    fun addSearch(q: String) = scope.launch {
        if (q.isNotBlank()) db.search().add(SearchQuery(q.trim(), System.currentTimeMillis()))
    }

    fun removeSearch(q: String) = scope.launch { db.search().remove(q) }
    fun clearSearches() = scope.launch { db.search().clear() }
    fun clearHistory() = scope.launch { db.stats().clear() }

    suspend fun recordPlay(e: PlayEvent) = db.stats().insert(e)
}
