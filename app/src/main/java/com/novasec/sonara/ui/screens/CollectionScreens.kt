@file:OptIn(ExperimentalMaterial3Api::class)

package com.novasec.sonara.ui.screens

import com.novasec.sonara.ui.components.bottomSpace
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novasec.sonara.container
import com.novasec.sonara.data.Song
import com.novasec.sonara.ui.components.AlbumCard
import com.novasec.sonara.ui.components.ArtSize
import com.novasec.sonara.ui.components.Artwork
import com.novasec.sonara.ui.components.EmptyState
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.MenuExtra
import com.novasec.sonara.ui.components.PlayShuffleRow
import com.novasec.sonara.ui.components.Routes
import com.novasec.sonara.ui.components.SectionHeader
import com.novasec.sonara.ui.components.SongRow
import com.novasec.sonara.util.Format
import com.novasec.sonara.util.LibraryLogic
import com.novasec.sonara.util.M3u
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Header shared by album, artist, folder, genre, playlist and smart-list pages. */
@Composable
private fun CollectionHeader(
    title: String,
    subtitle: String,
    cover: Song?,
    onBack: () -> Unit,
    round: Boolean = false,
    icon: Int? = null,
    menu: (@Composable () -> Unit)? = null,
) {
    val primary = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(primary.copy(alpha = 0.28f), Color.Transparent)))) {
        Column(Modifier.fillMaxWidth().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Ic(Ion.back, "Back") }
                Spacer(Modifier.weight(1f))
                menu?.invoke()
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (icon != null && cover == null) {
                    Box(Modifier.size(180.dp).clip(RoundedCornerShape(28.dp)).background(primary.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                        Ic(icon, null, size = 72.dp, tint = primary)
                    }
                } else {
                    Artwork(cover, Modifier.size(210.dp), size = ArtSize.Medium, shape = if (round) CircleShape else RoundedCornerShape(24.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun SongListPage(
    title: String,
    subtitle: String,
    songs: List<Song>,
    source: String,
    onBack: () -> Unit,
    cover: Song? = songs.firstOrNull(),
    round: Boolean = false,
    icon: Int? = null,
    numbered: Boolean = false,
    emptyText: String = "Nothing here yet.",
    menu: (@Composable () -> Unit)? = null,
    extraTop: (androidx.compose.foundation.lazy.LazyListScope.() -> Unit)? = null,
    rowExtra: ((Song, Int) -> MenuExtra?)? = null,
    rowSubtitle: ((Song) -> String?)? = null,
) {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val st by app.player.state.collectAsStateWithLifecycle()
    val favs by app.userData.favoriteSet.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomSpace(24.dp)) {
        item {
            CollectionHeader(title, "$subtitle${if (songs.isNotEmpty()) " · " + Format.listening(songs.sumOf { it.durationMs }) else ""}", cover, onBack, round, icon, menu)
            if (songs.isNotEmpty()) PlayShuffleRow(onPlay = { app.player.play(songs, 0, source) }, onShuffle = { app.player.shuffleAll(songs, source) })
        }
        extraTop?.invoke(this)
        if (songs.isEmpty()) item { EmptyState(Ion.notesOutline, "No songs", emptyText) }
        itemsIndexed(songs, key = { i, s -> "${s.id}-$i" }) { i, s ->
            val extra = rowExtra?.invoke(s, i)
            val numberLead: (@Composable () -> Unit)? = if (numbered) (@Composable {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    Text(if (s.track > 0) (s.track % 1000).toString() else "${i + 1}", style = MaterialTheme.typography.titleSmall,
                        color = if (st.currentId == s.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }) else null
            SongRow(
                s, onClick = { app.player.play(songs, i, source) },
                playing = st.currentId == s.id, favorite = s.id in favs,
                subtitle = rowSubtitle?.invoke(s),
                leading = numberLead,
                onLongClick = { actions.songMenu(s, extra) },
                trailing = {
                    IconButton(onClick = { actions.songMenu(s, extra) }) { Ic(Ion.more, "More options", size = 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                },
            )
        }
    }
}

@Composable
fun AlbumScreen(id: Long, onBack: () -> Unit) {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    // Renaming an album gives it a new id, so remember one of its songs to find it again.
    var anchorSong by androidx.compose.runtime.saveable.rememberSaveable(id) { mutableStateOf(-1L) }
    val album = remember(lib, id, anchorSong) {
        lib.albums.firstOrNull { it.id == id }
            ?: anchorSong.takeIf { it >= 0 }?.let { sid -> lib.albums.firstOrNull { a -> a.songs.any { it.id == sid } } }
    }
    androidx.compose.runtime.LaunchedEffect(album) { album?.songs?.firstOrNull()?.let { anchorSong = it.id } }
    if (album == null) { Missing(onBack); return }
    val sub = listOfNotNull(album.artist, album.year.takeIf { it > 0 }?.toString(), Format.songs(album.songs.size)).joinToString(" · ")
    SongListPage(album.title, sub, album.songs, album.title, onBack, numbered = true, menu = {
        IconButton(onClick = { actions.addToPlaylist(album.songs) }) { Ic(Ion.addCircle, "Add album to playlist") }
        IconButton(onClick = { actions.open(Routes.albumTags(album.id)) }) { Ic(Ion.pencil, "Edit album") }
        IconButton(onClick = { actions.open(Routes.artist(album.artist)) }) { Ic(Ion.person, "Go to artist") }
    })
}

@Composable
fun ArtistScreen(name: String, onBack: () -> Unit) {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    val stats by app.userData.songStats.collectAsStateWithLifecycle()
    val artist = remember(lib, name) { lib.artists.firstOrNull { it.name == name } }
    if (artist == null) { Missing(onBack); return }
    val top = remember(artist, stats) {
        artist.songs.filter { (stats[it.id]?.plays ?: 0) > 0 }.sortedByDescending { stats[it.id]?.plays ?: 0 }.take(5)
    }
    val songs = remember(artist) { artist.songs.sortedWith(compareBy({ -(it.year) }, { it.album }, { it.track })) }
    SongListPage(
        artist.name, "${artist.albums.size} albums · ${Format.songs(artist.songs.size)}", songs, artist.name, onBack,
        cover = artist.cover, round = true,
        menu = { IconButton(onClick = { actions.addToPlaylist(songs) }) { Ic(Ion.addCircle, "Add all to playlist") } },
        rowSubtitle = { "${it.album} · ${Format.duration(it.durationMs)}" },
        extraTop = {
            if (top.isNotEmpty()) {
                item { SectionHeader("Your most played") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(top.size) { i -> com.novasec.sonara.ui.components.SongCard(top[i], onClick = { app.player.play(top, i, artist.name) }, caption = "${stats[top[i].id]?.plays ?: 0} plays") }
                    }
                }
            }
            if (artist.albums.size > 0) {
                item { SectionHeader("Albums") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(artist.albums, key = { it.id }) { a -> AlbumCard(a, onClick = { actions.open(Routes.album(a.id)) }) }
                    }
                }
            }
            item { SectionHeader("All songs") }
        },
    )
}

@Composable
fun FolderScreen(path: String, onBack: () -> Unit) {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    val folder = remember(lib, path) { lib.folders.firstOrNull { it.path == path } }
    if (folder == null) { Missing(onBack); return }
    val songs = remember(folder) { folder.songs.sortedBy { it.path.substringAfterLast('/').lowercase() } }
    SongListPage(folder.name, folder.path, songs, folder.name, onBack, cover = null, icon = Ion.folderOpen,
        rowSubtitle = { it.path.substringAfterLast('/') },
        menu = {
            var open by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { open = true }) { Ic(Ion.more, "More") }
                DropdownMenu(open, { open = false }) {
                    DropdownMenuItem(text = { Text("Add folder to playlist") }, leadingIcon = { Ic(Ion.addCircle, null, size = 18.dp) }, onClick = { open = false; actions.addToPlaylist(songs) })
                    DropdownMenuItem(text = { Text("Hide this folder") }, leadingIcon = { Ic(Ion.eyeOff, null, size = 18.dp) }, onClick = {
                        open = false
                        app.scope.launch { app.settings.update { it.copy(excludedFolders = it.excludedFolders + folder.path) } }
                        actions.toast("Hidden. You can bring it back in Settings.")
                        onBack()
                    })
                }
            }
        })
}

@Composable
fun GenreScreen(name: String, onBack: () -> Unit) {
    val app = LocalContext.current.container
    val lib by app.library.library.collectAsStateWithLifecycle()
    val genre = remember(lib, name) { lib.genres.firstOrNull { it.name == name } }
    if (genre == null) { Missing(onBack); return }
    val songs = remember(genre) { LibraryLogic.sort(genre.songs, com.novasec.sonara.data.SongSort.ARTIST, false) }
    SongListPage(genre.name, "Genre · ${Format.songs(songs.size)}", songs, genre.name, onBack, cover = null, icon = Ion.layers)
}

@Composable
fun SmartScreen(kind: String, onBack: () -> Unit) {
    val app = LocalContext.current.container
    val lib by app.library.library.collectAsStateWithLifecycle()
    val favIds by app.userData.favoriteIds.collectAsStateWithLifecycle()
    val recent by app.userData.recentPlays.collectAsStateWithLifecycle()
    val stats by app.userData.songStats.collectAsStateWithLifecycle()
    val (title, icon, songs) = remember(kind, lib, favIds, recent, stats) {
        when (kind) {
            "favorites" -> Triple("Favorites", Ion.heart, favIds.mapNotNull { lib.song(it) })
            "recent" -> Triple("Recently played", Ion.time, recent.mapNotNull { lib.song(it.songId) })
            "most" -> Triple("Most played", Ion.trophy, stats.values.filter { it.plays > 0 }.sortedByDescending { it.plays }.mapNotNull { lib.song(it.songId) }.take(100))
            "unplayed" -> Triple("Never played", Ion.hourglass, lib.songs.filter { it.id !in stats }.sortedByDescending { it.dateAddedSec })
            else -> Triple("Recently added", Ion.sparkles, lib.songs.sortedByDescending { it.dateAddedSec }.take(100))
        }
    }
    val empty = when (kind) {
        "favorites" -> "Tap the heart on Now Playing, or long-press a song, to add favorites."
        "recent", "most" -> "Play some music and your history shows up here. You can turn history off in Settings."
        else -> "Nothing here yet."
    }
    SongListPage(title, Format.songs(songs.size), songs, title, onBack, cover = null, icon = icon, emptyText = empty,
        rowSubtitle = if (kind == "most") ({ s: Song -> "${s.artist} · ${stats[s.id]?.plays ?: 0} plays" }) else null)
}

@Composable
fun PlaylistScreen(id: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    val playlist by remember(id) { app.db.playlists().playlist(id) }.collectAsStateWithLifecycle(null)
    val ids by remember(id) { app.db.playlists().songIds(id) }.collectAsStateWithLifecycle(emptyList())
    val songs = remember(ids, lib) { lib.songs(ids) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val p = playlist
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        app.scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(M3u.export(songs)) } }.isSuccess
            }
            actions.toast(if (ok) "Playlist exported" else "Couldn't save the file")
        }
    }
    if (p == null) {
        // Playlist still loading or was deleted.
        Box(Modifier.fillMaxSize().statusBarsPadding()) { IconButton(onClick = onBack) { Ic(Ion.back, "Back") } }
        return
    }
    if (editing) {
        PlaylistEditor(p.name, songs, onDone = { newOrder ->
            app.userData.setPlaylistSongs(id, newOrder.map { it.id })
            editing = false
        }, onCancel = { editing = false })
        return
    }
    SongListPage(
        p.name, (if (p.description.isNotBlank()) p.description + " · " else "") + Format.songs(songs.size), songs, p.name, onBack,
        cover = songs.firstOrNull(), icon = Ion.list,
        emptyText = "Add songs with the + button, or long-press any song in your library.",
        menu = {
            IconButton(onClick = { adding = true }) { Ic(Ion.add, "Add songs") }
            var open by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { open = true }) { Ic(Ion.more, "More") }
                DropdownMenu(open, { open = false }) {
                    DropdownMenuItem(text = { Text("Edit order") }, leadingIcon = { Ic(Ion.drag, null, size = 18.dp) }, enabled = songs.size > 1, onClick = { open = false; editing = true })
                    DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Ic(Ion.pencil, null, size = 18.dp) }, onClick = { open = false; renaming = true })
                    DropdownMenuItem(text = { Text("Add to queue") }, leadingIcon = { Ic(Ion.list, null, size = 18.dp) }, onClick = { open = false; app.player.addToQueue(songs); actions.toast("Added to queue") })
                    DropdownMenuItem(text = { Text("Export as M3U") }, leadingIcon = { Ic(Ion.save, null, size = 18.dp) }, onClick = { open = false; exporter.launch("${p.name}.m3u") })
                    DropdownMenuItem(text = { Text("Delete playlist") }, leadingIcon = { Ic(Ion.trash, null, size = 18.dp) }, onClick = { open = false; deleting = true })
                }
            }
        },
        rowExtra = { _, index ->
            MenuExtra("Remove from this playlist", Ion.removeCircle) {
                val list = ids.toMutableList()
                if (index in list.indices) { list.removeAt(index); app.userData.setPlaylistSongs(id, list) }
            }
        },
    )
    if (renaming) NamePlaylistDialog("Rename playlist", p.name, p.description, onDismiss = { renaming = false }) { n, d ->
        renaming = false; app.userData.renamePlaylist(id, n, d)
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Delete \"${p.name}\"?") },
        text = { Text("The playlist goes away. Your songs stay on the phone.") },
        confirmButton = { TextButton(onClick = { deleting = false; app.userData.deletePlaylist(id); onBack() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
    )
    if (adding) AddSongsDialog(exclude = ids.toSet(), onDismiss = { adding = false }) { picked ->
        adding = false
        app.userData.addToPlaylist(id, picked.map { it.id })
        actions.toast("Added ${Format.songs(picked.size)}")
    }
}

@Composable
private fun PlaylistEditor(name: String, initial: List<Song>, onDone: (List<Song>) -> Unit, onCancel: () -> Unit) {
    val items = remember { mutableStateListOf<Song>().apply { addAll(initial) } }
    androidx.activity.compose.BackHandler(onBack = onCancel)
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel) { Ic(Ion.close, "Cancel") }
            Text("Edit \"$name\"", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = { onDone(items.toList()) }) { Text("Save") }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = bottomSpace(24.dp)) {
            itemsIndexed(items, key = { i, s -> "${s.id}-$i" }) { i, s ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Artwork(s, Modifier.size(44.dp), shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { if (i > 0) { val x = items.removeAt(i); items.add(i - 1, x) } }, enabled = i > 0) { Ic(Ion.up, "Move up", size = 18.dp) }
                    IconButton(onClick = { if (i < items.lastIndex) { val x = items.removeAt(i); items.add(i + 1, x) } }, enabled = i < items.lastIndex) { Ic(Ion.down, "Move down", size = 18.dp) }
                    IconButton(onClick = { items.removeAt(i) }) { Ic(Ion.removeCircle, "Remove", size = 18.dp, tint = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
}

@Composable
private fun AddSongsDialog(exclude: Set<Long>, onDismiss: () -> Unit, onAdd: (List<Song>) -> Unit) {
    val app = LocalContext.current.container
    val lib by app.library.library.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val picked = remember { mutableStateListOf<Long>() }
    val results = remember(lib, query) {
        val base = if (query.isBlank()) LibraryLogic.sort(lib.songs, com.novasec.sonara.data.SongSort.TITLE, false) else LibraryLogic.search(lib.songs, query)
        base.filter { it.id !in exclude }.take(300)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add songs") },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, placeholder = { Text("Search your library") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    leadingIcon = { Ic(Ion.search, null, size = 18.dp) })
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(results, key = { it.id }) { s ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(s.id in picked, { on -> if (on) picked.add(s.id) else picked.remove(s.id) })
                            Column(Modifier.weight(1f)) {
                                Text(s.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(s.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(picked.mapNotNull { lib.song(it) }) }, enabled = picked.isNotEmpty()) { Text(if (picked.isEmpty()) "Add" else "Add ${picked.size}") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Missing(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        IconButton(onClick = onBack) { Ic(Ion.back, "Back") }
        EmptyState(Ion.notesOutline, "Not on this phone anymore", "This item isn't in your library now. It may have been moved, deleted or hidden.")
    }
}
