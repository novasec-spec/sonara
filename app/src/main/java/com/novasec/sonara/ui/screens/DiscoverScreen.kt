@file:OptIn(ExperimentalFoundationApi::class)

package com.novasec.sonara.ui.screens

import com.novasec.sonara.ui.components.glassOn
import com.novasec.sonara.ui.components.GlassIcon
import com.novasec.sonara.ui.components.bottomSpace
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novasec.sonara.container
import com.novasec.sonara.data.OnlineException
import com.novasec.sonara.online.ArchiveItem
import com.novasec.sonara.online.OnlineLogic
import com.novasec.sonara.online.OnlineTrack
import com.novasec.sonara.ui.components.Artwork
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.Routes
import com.novasec.sonara.ui.components.ScreenTitle
import com.novasec.sonara.util.Format
import kotlinx.coroutines.launch
import java.util.Locale

/** What an online list shows while it loads, when it fails, and when it has results. */
sealed interface Loadable<out T> {
    data object Loading : Loadable<Nothing>
    data class Failed(val message: String) : Loadable<Nothing>
    data class Ready<T>(val value: T) : Loadable<T>
}

private suspend fun <T> load(block: suspend () -> T): Loadable<T> = try {
    Loadable.Ready(block())
} catch (e: OnlineException) {
    Loadable.Failed(e.message ?: "Something went wrong.")
} catch (e: Exception) {
    Loadable.Failed("Something went wrong. Try again.")
}

private enum class DiscoverTab(val label: String, val hint: String) {
    AUDIUS("Stream", "Search Audius"),
    FREE("Free downloads", "Search Creative Commons albums"),
    RADIO("Radio", "Search radio stations"),
}

private val radioTags = listOf("pop", "rock", "jazz", "news", "classical", "hiphop", "electronic", "chillout", "gospel", "reggae", "afrobeats", "lofi")

/**
 * Starts a download, first asking for storage access on Android 9 and older, where the
 * download manager needs it to write into the Music folder.
 */
@Composable
fun rememberDownloader(): (OnlineTrack) -> Unit {
    val ctx = LocalContext.current
    val app = ctx.container
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    var waiting by remember { mutableStateOf<List<OnlineTrack>>(emptyList()) }
    val start: (List<OnlineTrack>) -> Unit = { list ->
        scope.launch {
            var last = ""
            for (t in list) last = runCatching { app.online.download(t) }.getOrElse { it.message ?: "Couldn't start the download" }
            actions.toast(if (list.size > 1) "Downloading ${list.size} tracks to Music/SONARA" else last)
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) start(waiting) else actions.toast("SONARA needs storage access to save downloads on this Android version.")
        waiting = emptyList()
    }
    return { track ->
        val needs = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        if (needs) { waiting = listOf(track); launcher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) } else start(listOf(track))
    }
}

@Composable
fun DiscoverScreen() {
    val app = LocalContext.current.container
    val settings by app.settings.settings.collectAsStateWithLifecycle()
    if (!settings.loaded) return
    if (!settings.onlineEnabled) DiscoverOff { app.scope.launch { app.settings.update { it.copy(onlineEnabled = true) } } }
    else DiscoverOn()
}

@Composable
private fun DiscoverOff(onTurnOn: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(primary.copy(alpha = 0.22f), MaterialTheme.colorScheme.background)))
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        if (glassOn) GlassIcon(Ion.compass, null, size = 42.dp, bubble = 88.dp, tint = primary, selected = true)
        else Box(Modifier.size(88.dp).clip(CircleShape).background(primary.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Ic(Ion.compass, null, size = 42.dp, tint = primary)
        }
        Spacer(Modifier.height(20.dp))
        Text("Discover new music", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text(
            "Stream free tracks from independent artists on Audius, download Creative Commons albums from the Internet Archive, and listen to radio stations from around the world.",
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "SONARA stays offline until you turn this on. Your library, playlists and stats never leave your phone.",
            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onTurnOn, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text("Turn on Discover")
        }
        Spacer(Modifier.height(8.dp))
        Text("You can turn it off again in Settings.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DiscoverOn() {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val focus = LocalFocusManager.current
    var tab by rememberSaveable { mutableStateOf(DiscoverTab.AUDIUS) }
    var input by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var genre by rememberSaveable { mutableStateOf<String?>(null) }
    var radioFilter by rememberSaveable { mutableStateOf("popular") }
    var reload by remember { mutableIntStateOf(0) }
    val country = remember { Locale.getDefault().country.takeIf { it.length == 2 } }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Discover")
        OutlinedTextField(
            value = input, onValueChange = { input = it }, singleLine = true,
            placeholder = { Text(tab.hint) },
            leadingIcon = { Ic(Ion.search, null, size = 20.dp) },
            trailingIcon = {
                if (input.isNotEmpty()) IconButton(onClick = { input = ""; query = "" }) { Ic(Ion.close, "Clear search", size = 18.dp) }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { query = input.trim(); focus.clearFocus() }),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(DiscoverTab.entries) { t ->
                FilterChip(selected = tab == t, onClick = { tab = t }, label = { Text(t.label) })
            }
        }

        when (tab) {
            DiscoverTab.AUDIUS -> {
                val state by produceState<Loadable<List<OnlineTrack>>>(Loadable.Loading, query, genre, reload) {
                    value = Loadable.Loading
                    value = load { if (query.isNotBlank()) app.online.audiusSearch(query) else app.online.audiusTrending(genre) }
                }
                TrackList(
                    state = state,
                    header = {
                        if (query.isBlank()) {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item { FilterChip(selected = genre == null, onClick = { genre = null }, label = { Text("All") }) }
                                items(OnlineLogic.audiusGenres) { g -> FilterChip(selected = genre == g, onClick = { genre = g }, label = { Text(g) }) }
                            }
                        }
                        ListHeading(if (query.isBlank()) "Trending this week" + (genre?.let { " in $it" } ?: "") else "Results for “$query”")
                    },
                    footer = "Tracks are streamed from Audius, where independent artists share their music. Download appears only where the artist allows it.",
                    source = if (query.isBlank()) "Audius trending" else "Audius: $query",
                    onRetry = { reload++ },
                )
            }
            DiscoverTab.FREE -> {
                val state by produceState<Loadable<List<ArchiveItem>>>(Loadable.Loading, query, reload) {
                    value = Loadable.Loading
                    value = load { app.online.archiveSearch(query.ifBlank { null }) }
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomSpace(24.dp)) {
                    item { ListHeading(if (query.isBlank()) "Most downloaded netlabel albums" else "Albums matching “$query”") }
                    when (val s = state) {
                        Loadable.Loading -> item { LoadingRow() }
                        is Loadable.Failed -> item { ErrorRow(s.message) { reload++ } }
                        is Loadable.Ready -> {
                            if (s.value.isEmpty()) item { NothingRow("No Creative Commons albums matched. Try other words.") }
                            items(s.value, key = { it.id }) { item -> ArchiveRow(item) { actions.open(Routes.archive(item.id)) } }
                        }
                    }
                    item { Footer("Albums come from netlabels on the Internet Archive and are shared under Creative Commons licences, which allow free listening and downloading. Each album shows its licence.") }
                }
            }
            DiscoverTab.RADIO -> {
                val state by produceState<Loadable<List<OnlineTrack>>>(Loadable.Loading, query, radioFilter, reload) {
                    value = Loadable.Loading
                    value = load {
                        when {
                            query.isNotBlank() -> app.online.radioSearch(query)
                            radioFilter == "popular" -> app.online.radioTop()
                            radioFilter == "near" && country != null -> app.online.radioCountry(country)
                            else -> app.online.radioTag(radioFilter)
                        }
                    }
                }
                TrackList(
                    state = state,
                    header = {
                        if (query.isBlank()) {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item { FilterChip(selected = radioFilter == "popular", onClick = { radioFilter = "popular" }, label = { Text("Popular") }) }
                                if (country != null) item {
                                    FilterChip(selected = radioFilter == "near", onClick = { radioFilter = "near" }, label = { Text("Near you") })
                                }
                                items(radioTags) { t -> FilterChip(selected = radioFilter == t, onClick = { radioFilter = t }, label = { Text(t.replaceFirstChar { it.uppercase() }) }) }
                            }
                        }
                        ListHeading(
                            when {
                                query.isNotBlank() -> "Stations matching “$query”"
                                radioFilter == "popular" -> "Most played stations"
                                radioFilter == "near" -> "Stations in ${Locale("", country ?: "").displayCountry.ifBlank { "your country" }}"
                                else -> "${radioFilter.replaceFirstChar { it.uppercase() }} stations"
                            },
                        )
                    },
                    footer = "Stations are listed by Radio Browser, a free community directory. Streams come straight from each station.",
                    source = "Radio",
                    onRetry = { reload++ },
                )
            }
        }
    }
}

@Composable
private fun TrackList(
    state: Loadable<List<OnlineTrack>>,
    header: @Composable () -> Unit,
    footer: String,
    source: String,
    onRetry: () -> Unit,
) {
    val app = LocalContext.current.container
    val st by app.player.state.collectAsStateWithLifecycle()
    val downloading by app.online.downloading.collectAsStateWithLifecycle()
    val download = rememberDownloader()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomSpace(24.dp)) {
        item { header() }
        when (state) {
            Loadable.Loading -> item { LoadingRow() }
            is Loadable.Failed -> item { ErrorRow(state.message, onRetry) }
            is Loadable.Ready -> {
                if (state.value.isEmpty()) item { NothingRow("Nothing found. Try other words.") }
                itemsIndexed(state.value, key = { _, t -> t.key }) { i, t ->
                    OnlineRow(
                        t, playing = st.currentKey == t.key, downloading = t.key in downloading,
                        onClick = { app.player.playOnline(state.value, i, source) },
                        onDownload = { download(t) },
                    )
                }
            }
        }
        item { Footer(footer) }
    }
}

@Composable
fun OnlineRow(
    track: OnlineTrack,
    playing: Boolean,
    downloading: Boolean,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
) {
    val actions = LocalActions.current
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = { actions.onlineMenu = track })
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) leading() else Artwork(null, Modifier.size(50.dp), shape = RoundedCornerShape(10.dp), url = track.artworkUrl)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title, style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Medium,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (track.isLive) track.artist else "${track.artist} · ${Format.duration(track.durationMs)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (track.canDownload) {
            if (downloading) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
            else IconButton(onClick = onDownload) { Ic(Ion.download, "Download ${track.title}", size = 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        IconButton(onClick = { actions.onlineMenu = track }) {
            Ic(Ion.more, "More options", size = 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ArchiveRow(item: ArchiveItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(null, Modifier.size(56.dp), shape = RoundedCornerShape(10.dp), url = item.thumbUrl)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(item.creator, item.date?.take(4)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            OnlineLogic.licenseLabel(item.licenseUrl)?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        Ic(Ion.forward, null, size = 18.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One Internet Archive album: its tracks, its licence, play and download. */
@Composable
fun ArchiveAlbumScreen(id: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.container
    val st by app.player.state.collectAsStateWithLifecycle()
    val downloading by app.online.downloading.collectAsStateWithLifecycle()
    val download = rememberDownloader()
    var reload by remember { mutableIntStateOf(0) }
    val state by produceState<Loadable<List<OnlineTrack>>>(Loadable.Loading, id, reload) {
        value = Loadable.Loading
        value = load { app.online.archiveTracks(id) }
    }
    val tracks = (state as? Loadable.Ready)?.value.orEmpty()
    val first = tracks.firstOrNull()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomSpace(24.dp)) {
        item { ScreenTitle(first?.album ?: "Album", onBack = onBack) }
        item {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(null, Modifier.size(120.dp), shape = RoundedCornerShape(16.dp), url = "https://archive.org/services/img/$id")
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(first?.album ?: "", style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(first?.artist ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OnlineLogic.licenseLabel(first?.license)?.let { label ->
                        Text(
                            "Licence: $label", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable(enabled = first?.license?.startsWith("http") == true) { first?.license?.let { openWeb(ctx, it) } },
                        )
                    }
                    if (tracks.isNotEmpty()) Text(
                        "${Format.songs(tracks.size)} · ${Format.duration(tracks.sumOf { it.durationMs })}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (tracks.isNotEmpty()) item {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { app.player.playOnline(tracks, 0, first?.album ?: "Internet Archive") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                    Ic(Ion.play, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("Play")
                }
                OutlinedButton(
                    onClick = { tracks.forEach(download) }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Ic(Ion.download, null, size = 18.dp); Spacer(Modifier.width(6.dp))
                    Text("Download all", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        when (val s = state) {
            Loadable.Loading -> item { LoadingRow() }
            is Loadable.Failed -> item { ErrorRow(s.message) { reload++ } }
            is Loadable.Ready -> {
                if (s.value.isEmpty()) item { NothingRow("This item has no playable audio under a Creative Commons licence.") }
                itemsIndexed(s.value, key = { _, t -> t.key }) { i, t ->
                    OnlineRow(
                        t, playing = st.currentKey == t.key, downloading = t.key in downloading,
                        onClick = { app.player.playOnline(s.value, i, t.album) },
                        onDownload = { download(t) },
                        leading = {
                            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                                Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                    )
                }
            }
        }
        item {
            Footer("From the Internet Archive. Shared by the artist under the licence above; credit ${first?.artist ?: "the artist"} if you pass it on.")
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                androidx.compose.material3.TextButton(onClick = { openWeb(ctx, "https://archive.org/details/$id") }) {
                    Ic(Ion.openLink, null, size = 16.dp); Spacer(Modifier.width(6.dp)); Text("Open on archive.org")
                }
            }
        }
    }
}

@Composable
private fun ListHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp))
}

@Composable
private fun LoadingRow() {
    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
private fun ErrorRow(message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Ic(Ion.offline, null, size = 36.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(14.dp)) { Text("Try again") }
    }
}

@Composable
private fun NothingRow(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(32.dp))
}

@Composable
private fun Footer(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
}
