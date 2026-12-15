@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.novasec.sonara.ui.screens

import com.novasec.sonara.ui.components.bottomSpace
import com.novasec.sonara.ui.components.verticalSpace
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novasec.sonara.container
import com.novasec.sonara.data.SongSort
import com.novasec.sonara.ui.components.AlbumCard
import com.novasec.sonara.ui.components.ArtSize
import com.novasec.sonara.ui.components.Artwork
import com.novasec.sonara.ui.components.EmptyState
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.PlayShuffleRow
import com.novasec.sonara.ui.components.Routes
import com.novasec.sonara.ui.components.SongRow
import com.novasec.sonara.util.Format
import com.novasec.sonara.util.LibraryLogic
import com.novasec.sonara.util.M3u
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Tabs = listOf("Songs", "Albums", "Artists", "Playlists", "Folders", "Genres")

@Composable
fun LibraryScreen() {
    val pager = rememberPagerState { Tabs.size }
    val scope = rememberCoroutineScope()
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Library", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { actions.toast("Scanning your music"); app.scope.launch { app.library.refresh() } }) {
                Ic(Ion.refresh, "Rescan library")
            }
            IconButton(onClick = { actions.open(Routes.SEARCH) }) { Ic(Ion.search, "Search") }
        }
        if (lib.scanning) {
            androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp))
        }
        ScrollableTabRow(
            selectedTabIndex = pager.currentPage, edgePadding = 12.dp,
            containerColor = MaterialTheme.colorScheme.background, divider = {},
        ) {
            Tabs.forEachIndexed { i, t ->
                Tab(selected = pager.currentPage == i, onClick = { scope.launch { pager.animateScrollToPage(i) } }, text = { Text(t) })
            }
        }
        HorizontalPager(pager, Modifier.weight(1f), beyondViewportPageCount = 0, verticalAlignment = Alignment.Top) { page ->
            when (page) {
                0 -> SongsTab()
                1 -> AlbumsTab()
                2 -> ArtistsTab()
                3 -> PlaylistsTab()
                4 -> FoldersTab()
                else -> GenresTab()
            }
        }
    }
}

@Composable
private fun SongsTab() {
    val app = LocalContext.current.container
    val lib by app.library.library.collectAsStateWithLifecycle()
    val settings by app.settings.settings.collectAsStateWithLifecycle()
    val st by app.player.state.collectAsStateWithLifecycle()
    val favs by app.userData.favoriteSet.collectAsStateWithLifecycle()
    val sorted = remember(lib, settings.songSort, settings.songSortDesc) { LibraryLogic.sort(lib.songs, settings.songSort, settings.songSortDesc) }
    var sortOpen by remember { mutableStateOf(false) }
    if (lib.loaded && sorted.isEmpty()) {
        NoMusic(); return
    }
    LazyColumn(contentPadding = bottomSpace(24.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${Format.songs(sorted.size)} · ${Format.listening(sorted.sumOf { it.durationMs })}", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Box {
                    TextButton(onClick = { sortOpen = true }) {
                        Ic(Ion.sort, null, size = 16.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(settings.songSort.label)
                    }
                    DropdownMenu(sortOpen, onDismissRequest = { sortOpen = false }) {
                        SongSort.entries.forEach { s ->
                            DropdownMenuItem(
                                text = { Text(s.label) },
                                trailingIcon = { if (s == settings.songSort) Ic(if (settings.songSortDesc) Ion.down else Ion.up, null, size = 16.dp) },
                                onClick = {
                                    sortOpen = false
                                    app.scope.launch {
                                        app.settings.update { c -> if (c.songSort == s) c.copy(songSortDesc = !c.songSortDesc) else c.copy(songSort = s, songSortDesc = s == SongSort.DATE_ADDED) }
                                    }
                                },
                            )
                        }
                    }
                }
            }
            PlayShuffleRow(onPlay = { app.player.play(sorted, 0, "All songs") }, onShuffle = { app.player.shuffleAll(sorted, "All songs") })
        }
        itemsIndexed(sorted, key = { _, s -> s.id }) { i, s ->
            SongRow(s, onClick = { app.player.play(sorted, i, "All songs") }, playing = st.currentId == s.id, favorite = s.id in favs)
        }
    }
}

@Composable
private fun NoMusic() {
    val app = LocalContext.current.container
    EmptyState(
        Ion.notesOutline, "No music found",
        "SONARA plays audio files saved on this phone. Copy some songs over, or check the folders you've hidden in Settings.",
        action = "Rescan", onAction = { app.scope.launch { app.library.refresh() } },
    )
}

@Composable
private fun AlbumsTab() {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    if (lib.loaded && lib.albums.isEmpty()) { NoMusic(); return }
    LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = verticalSpace(12.dp, horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(lib.albums, key = { it.id }) { a -> AlbumCard(a, onClick = { actions.open(Routes.album(a.id)) }, width = null) }
    }
}

@Composable
private fun ArtistsTab() {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    if (lib.loaded && lib.artists.isEmpty()) { NoMusic(); return }
    LazyColumn(contentPadding = verticalSpace(8.dp)) {
        items(lib.artists, key = { it.name }) { a ->
            ListLine(
                title = a.name,
                subtitle = "${a.albums.size} albums · ${Format.songs(a.songs.size)}",
                art = { Artwork(a.cover, Modifier.size(52.dp), shape = androidx.compose.foundation.shape.CircleShape) },
                onClick = { actions.open(Routes.artist(a.name)) },
            )
        }
    }
}

@Composable
private fun FoldersTab() {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    if (lib.loaded && lib.folders.isEmpty()) { NoMusic(); return }
    LazyColumn(contentPadding = verticalSpace(8.dp)) {
        items(lib.folders, key = { it.path }) { f ->
            ListLine(
                title = f.name, subtitle = "${Format.songs(f.songs.size)} · ${f.path}",
                art = { IconTile(Ion.folder) },
                onClick = { actions.open(Routes.folder(f.path)) },
            )
        }
    }
}

@Composable
private fun GenresTab() {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    if (lib.loaded && lib.genres.isEmpty()) {
        EmptyState(Ion.layers, "No genres yet", "Genres come from the tags inside your files. Songs without a genre tag won't show here.")
        return
    }
    LazyColumn(contentPadding = verticalSpace(8.dp)) {
        items(lib.genres, key = { it.name }) { g ->
            ListLine(
                title = g.name, subtitle = Format.songs(g.songs.size),
                art = { Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(com.novasec.sonara.ui.components.placeholderBrush(g.name.hashCode().toLong())), contentAlignment = Alignment.Center) { Ic(Ion.layers, null, tint = androidx.compose.ui.graphics.Color.White) } },
                onClick = { actions.open(Routes.genre(g.name)) },
            )
        }
    }
}

@Composable
private fun PlaylistsTab() {
    val context = LocalContext.current
    val app = context.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    val playlists by app.userData.playlists.collectAsStateWithLifecycle()
    val favs by app.userData.favoriteIds.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        app.scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull() }
            if (text == null) { actions.toast("Couldn't read that file"); return@launch }
            val entries = M3u.parse(text)
            val found = M3u.match(entries, lib.songs)
            if (found.isEmpty()) { actions.toast("None of the ${entries.size} songs in that playlist are on this phone"); return@launch }
            val name = (uri.lastPathSegment ?: "Imported").substringAfterLast('/').substringBeforeLast('.').ifBlank { "Imported playlist" }
            app.userData.createPlaylist(name, songIds = found.map { it.id })
            actions.toast("Imported \"$name\": ${found.size} of ${entries.size} songs found")
        }
    }
    LazyColumn(contentPadding = verticalSpace(8.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.FilledTonalButton(onClick = { creating = true }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                    Ic(Ion.add, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("New playlist")
                }
                androidx.compose.material3.OutlinedButton(onClick = { importer.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "application/x-mpegurl", "text/plain", "*/*")) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                    Ic(Ion.download, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("Import M3U")
                }
            }
        }
        item { SmartLine(Ion.heart, "Favorites", Format.songs(favs.size)) { actions.open(Routes.smart("favorites")) } }
        item { SmartLine(Ion.time, "Recently played", "Your listening history") { actions.open(Routes.smart("recent")) } }
        item { SmartLine(Ion.trophy, "Most played", "Your top songs") { actions.open(Routes.smart("most")) } }
        item { SmartLine(Ion.sparkles, "Recently added", "New on this phone") { actions.open(Routes.smart("added")) } }
        item { SmartLine(Ion.hourglass, "Never played", "Songs you haven't heard here yet") { actions.open(Routes.smart("unplayed")) } }
        if (playlists.isNotEmpty()) item { com.novasec.sonara.ui.components.SectionHeader("Your playlists") }
        items(playlists, key = { it.id }) { p ->
            ListLine(
                title = p.name, subtitle = Format.songs(p.count) + if (p.description.isNotBlank()) " · ${p.description}" else "",
                art = { Artwork(p.firstSongId?.let { lib.song(it) }, Modifier.size(52.dp), size = ArtSize.Small, shape = RoundedCornerShape(12.dp)) },
                onClick = { actions.open(Routes.playlist(p.id)) },
            )
        }
        if (playlists.isEmpty()) item {
            Text("Make a playlist with the button above, or long-press any song and choose Add to playlist.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
        }
    }
    if (creating) NamePlaylistDialog("New playlist", "", "", onDismiss = { creating = false }) { name, desc ->
        creating = false
        app.scope.launch {
            val id = app.userData.createPlaylist(name, desc)
            actions.open(Routes.playlist(id))
        }
    }
}

@Composable
fun NamePlaylistDialog(title: String, name: String, description: String, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var n by remember { mutableStateOf(name) }
    var d by remember { mutableStateOf(description) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(n, { n = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(d, { d = it }, label = { Text("Description (optional)") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onSave(n.trim(), d.trim()) }, enabled = n.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SmartLine(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    ListLine(title, subtitle, art = { IconTile(icon) }, onClick = onClick)
}

@Composable
fun IconTile(icon: Int) {
    Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Ic(icon, null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun ListLine(title: String, subtitle: String, art: @Composable () -> Unit, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        art()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) trailing() else Ic(Ion.forward, null, size = 18.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
