package com.novasec.sonara.data

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.novasec.sonara.util.LibraryLogic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class Library(
    val loaded: Boolean = false,
    val scanning: Boolean = false,
    val songs: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val allFolders: List<Folder> = emptyList(),
    val genres: List<Genre> = emptyList(),
    val byId: Map<Long, Song> = emptyMap(),
    val scannedAt: Long = 0,
) {
    fun song(id: Long) = byId[id]
    fun songs(ids: List<Long>) = ids.mapNotNull { byId[it] }
}

class LibraryRepository(
    private val context: Context,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {
    private val scanner = MediaScanner(context)
    private val _library = MutableStateFlow(Library())
    val library: StateFlow<Library> = _library.asStateFlow()
    private val mutex = Mutex()
    private var observerRegistered = false
    private var pendingRescan: Job? = null

    init {
        // Rescan when library filters change.
        scope.launch {
            settings.settings
                .map { Triple(it.minDurationSec, it.includeNonMusic, it.excludedFolders) }
                .distinctUntilChanged()
                .drop(1)
                .collect { if (_library.value.loaded) refresh() }
        }
    }

    suspend fun ensureLoaded(): Library {
        if (!_library.value.loaded) mutex.withLock { if (!_library.value.loaded) scan() }
        return _library.value
    }

    suspend fun refresh() = mutex.withLock { scan() }

    private suspend fun scan() {
        _library.value = _library.value.copy(scanning = true)
        val s = settings.current()
        val lib = withContext(Dispatchers.IO) {
            val all = scanner.scan(s.minDurationSec * 1000L, s.includeNonMusic)
            val allFolders = LibraryLogic.folders(all)
            val songs = all.filterNot { LibraryLogic.isExcluded(it.folder, s.excludedFolders) }
            val albums = LibraryLogic.albums(songs)
            Library(
                loaded = true,
                scanning = false,
                songs = songs.sortedBy { LibraryLogic.sortKey(it.title) },
                albums = albums,
                artists = LibraryLogic.artists(songs, albums),
                folders = LibraryLogic.folders(songs),
                allFolders = allFolders,
                genres = LibraryLogic.genres(songs),
                byId = songs.associateBy { it.id },
                scannedAt = System.currentTimeMillis(),
            )
        }
        _library.value = lib
        registerObserver()
    }

    /** Watches MediaStore so new or deleted files show up without a manual rescan. */
    private fun registerObserver() {
        if (observerRegistered) return
        observerRegistered = true
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                pendingRescan?.cancel()
                pendingRescan = scope.launch {
                    delay(2500)
                    refresh()
                }
            }
        }
        try {
            context.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        } catch (_: SecurityException) {
            observerRegistered = false
        }
    }

    suspend fun awaitLoaded(): Library = library.first { it.loaded }
}
