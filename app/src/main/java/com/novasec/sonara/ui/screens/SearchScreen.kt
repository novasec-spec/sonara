@file:OptIn(ExperimentalMaterial3Api::class)

package com.novasec.sonara.ui.screens

import com.novasec.sonara.ui.components.bottomSpace
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novasec.sonara.container
import com.novasec.sonara.ui.components.AlbumCard
import com.novasec.sonara.ui.components.ArtSize
import com.novasec.sonara.ui.components.Artwork
import com.novasec.sonara.ui.components.EmptyState
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.Routes
import com.novasec.sonara.ui.components.SectionHeader
import com.novasec.sonara.ui.components.SongRow
import com.novasec.sonara.util.Format
import com.novasec.sonara.util.LibraryLogic
import kotlinx.coroutines.delay

private enum class Filter(val label: String) { ALL("All"), SONGS("Songs"), ALBUMS("Albums"), ARTISTS("Artists"), PLAYLISTS("Playlists"), FOLDERS("Folders") }

@Composable
fun SearchScreen() {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val focus = LocalFocusManager.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    val recentSearches by app.userData.recentSearches.collectAsStateWithLifecycle()
    val playlists by app.userData.playlists.collectAsStateWithLifecycle()
    val st by app.player.state.collectAsStateWithLifecycle()
    val favs by app.userData.favoriteSet.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var debounced by remember { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(query) { delay(150); debounced = query.trim() }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val text = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!text.isNullOrBlank()) { query = text; app.userData.addSearch(text) }
        }
    }

    val songs = remember(lib, debounced) { if (debounced.isEmpty()) emptyList() else LibraryLogic.search(lib.songs, debounced) }
    val albums = remember(lib, debounced) { if (debounced.isEmpty()) emptyList() else lib.albums.filter { LibraryLogic.matches(it.title, debounced) || LibraryLogic.matches(it.artist, debounced) } }
    val artists = remember(lib, debounced) { if (debounced.isEmpty()) emptyList() else lib.artists.filter { LibraryLogic.matches(it.name, debounced) } }
    val pls = remember(playlists, debounced) { if (debounced.isEmpty()) emptyList() else playlists.filter { LibraryLogic.matches(it.name, debounced) } }
    val folders = remember(lib, debounced) { if (debounced.isEmpty()) emptyList() else lib.folders.filter { LibraryLogic.matches(it.name, debounced) } }
    fun commit() { if (query.isNotBlank()) app.userData.addSearch(query); focus.clearFocus() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomSpace(24.dp)) {
        item {
            Text("Search", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.statusBarsPadding().padding(start = 20.dp, top = 8.dp))
            TextField(
                value = query, onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).focusRequester(focusRequester),
                placeholder = { Text("Songs, artists, albums, folders") },
                leadingIcon = { Ic(Ion.search, null, size = 20.dp) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Ic(Ion.close, "Clear search", size = 20.dp) }
                    else IconButton(onClick = {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a song, artist or album")
                        try { voice.launch(intent) } catch (_: ActivityNotFoundException) { actions.toast("Voice search isn't available on this phone") }
                    }) { Ic(Ion.mic, "Voice search", size = 20.dp) }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { commit() }),
            )
        }
        if (debounced.isEmpty()) {
            if (recentSearches.isNotEmpty()) {
                item { SectionHeader("Recent searches", action = "Clear", onAction = { app.userData.clearSearches() }) }
                items(recentSearches, key = { "r-$it" }) { q ->
                    Row(Modifier.fillMaxWidth().clickable { query = q }.padding(start = 20.dp, end = 8.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Ic(Ion.time, null, size = 18.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(14.dp))
                        Text(q, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        IconButton(onClick = { app.userData.removeSearch(q) }) { Ic(Ion.close, "Remove", size = 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            } else {
                item { EmptyState(Ion.search, "Find anything in your library", "Search by title, artist, album, genre, folder or file name. Tap the mic to search by voice.") }
            }
            return@LazyColumn
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Filter.entries) { f ->
                    FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) }, shape = RoundedCornerShape(12.dp))
                }
            }
        }
        val nothing = songs.isEmpty() && albums.isEmpty() && artists.isEmpty() && pls.isEmpty() && folders.isEmpty()
        if (nothing) {
            item { EmptyState(Ion.search, "No matches for \"$debounced\"", "Try fewer words, or check the spelling.") }
            return@LazyColumn
        }
        val all = filter == Filter.ALL
        if ((all || filter == Filter.ARTISTS) && artists.isNotEmpty()) {
            item { SectionHeader("Artists") }
            items(if (all) artists.take(4) else artists, key = { "a-${it.name}" }) { a ->
                ListLine(a.name, "Artist · ${Format.songs(a.songs.size)}", art = { Artwork(a.cover, Modifier.size(52.dp), shape = CircleShape) },
                    onClick = { commit(); actions.open(Routes.artist(a.name)) })
            }
        }
        if ((all || filter == Filter.ALBUMS) && albums.isNotEmpty()) {
            item { SectionHeader("Albums") }
            if (all) item {
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(albums.take(12), key = { it.id }) { a -> AlbumCard(a, onClick = { commit(); actions.open(Routes.album(a.id)) }) }
                }
            } else items(albums, key = { "al-${it.id}" }) { a ->
                ListLine(a.title, "${a.artist} · ${Format.songs(a.songs.size)}", art = { Artwork(a.cover, Modifier.size(52.dp), size = ArtSize.Small, shape = RoundedCornerShape(12.dp)) },
                    onClick = { commit(); actions.open(Routes.album(a.id)) })
            }
        }
        if ((all || filter == Filter.SONGS) && songs.isNotEmpty()) {
            item { SectionHeader("Songs", action = if (all && songs.size > 8) "See all ${songs.size}" else null, onAction = { filter = Filter.SONGS }) }
            val shown = if (all) songs.take(8) else songs
            items(shown.size, key = { "s-${shown[it].id}" }) { i ->
                val s = shown[i]
                SongRow(s, onClick = { commit(); app.player.play(shown, i, "Search: $debounced") }, playing = st.currentId == s.id, favorite = s.id in favs,
                    subtitle = "${s.artist} · ${s.album}")
            }
        }
        if ((all || filter == Filter.PLAYLISTS) && pls.isNotEmpty()) {
            item { SectionHeader("Playlists") }
            items(pls, key = { "p-${it.id}" }) { p ->
                ListLine(p.name, "Playlist · ${Format.songs(p.count)}", art = { IconTile(Ion.list) }, onClick = { commit(); actions.open(Routes.playlist(p.id)) })
            }
        }
        if ((all || filter == Filter.FOLDERS) && folders.isNotEmpty()) {
            item { SectionHeader("Folders") }
            items(if (all) folders.take(4) else folders, key = { "f-${it.path}" }) { f ->
                ListLine(f.name, f.path, art = { IconTile(Ion.folder) }, onClick = { commit(); actions.open(Routes.folder(f.path)) })
            }
        }
    }
}
