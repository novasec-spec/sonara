@file:OptIn(ExperimentalMaterial3Api::class)

package com.novasec.sonara.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novasec.sonara.container
import com.novasec.sonara.data.Song
import com.novasec.sonara.online.OnlineLogic
import com.novasec.sonara.online.OnlineSource
import com.novasec.sonara.online.OnlineTrack
import com.novasec.sonara.playback.PlayerExtras
import com.novasec.sonara.util.Format
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

object Routes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val STATS = "stats"
    const val EXCLUDED = "settings/folders"
    const val DUPLICATES = "tools/duplicates"
    const val MISSING_ART = "tools/artwork"
    const val EQUALIZER = "sound/equalizer"
    const val WRAPPED = "stats/wrapped"
    const val DISCOVER = "discover"
    const val AUTOMATION = "settings/automation"
    const val WIDGETS = "settings/widgets"
    fun albumTags(albumId: Long) = "tags/album/$albumId"
    fun lyricsEditor(songId: Long, tap: Boolean = false) = "lyrics/edit/$songId?tap=$tap"
    fun archive(id: String) = "discover/archive/${Uri.encode(id)}"
    fun tags(ids: List<Long>) = "tags/${ids.joinToString(",")}"
    fun album(id: Long) = "album/$id"
    fun artist(name: String) = "artist/${Uri.encode(name)}"
    fun folder(path: String) = "folder/${Uri.encode(path)}"
    fun genre(name: String) = "genre/${Uri.encode(name)}"
    fun playlist(id: Long) = "playlist/$id"
    fun smart(kind: String) = "smart/$kind"
}

data class MenuExtra(val label: String, val icon: Int, val action: () -> Unit)
data class SongMenuRequest(val song: Song, val extra: MenuExtra?)

@Stable
class UiActions {
    var menu by mutableStateOf<SongMenuRequest?>(null)
    var onlineMenu by mutableStateOf<OnlineTrack?>(null)
    var playlistPick by mutableStateOf<List<Song>?>(null)
    var info by mutableStateOf<Song?>(null)
    var sleepOpen by mutableStateOf(false)
    var speedOpen by mutableStateOf(false)
    var queueOpen by mutableStateOf(false)
    var playerExpanded by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    /** A screen to open once navigation is ready (from a notification, alarm or shortcut). */
    var pendingRoute by mutableStateOf<String?>(null)
    var navigator: (String) -> Unit = {}

    fun songMenu(song: Song, extra: MenuExtra?) { menu = SongMenuRequest(song, extra) }
    fun addToPlaylist(songs: List<Song>) { if (songs.isNotEmpty()) playlistPick = songs }
    fun open(route: String) {
        playerExpanded = false
        navigator(route)
    }
    fun toast(text: String) { message = text }
}

val LocalActions = staticCompositionLocalOf { UiActions() }

fun shareSong(context: Context, song: Song) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = song.mimeType.ifBlank { "audio/*" }
        putExtra(Intent.EXTRA_STREAM, song.uri)
        putExtra(Intent.EXTRA_TITLE, "${song.title} · ${song.artist}")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share song").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Hosts every sheet and dialog that screens can open through [LocalActions]. */
@Composable
fun ActionHost(actions: UiActions) {
    actions.menu?.let { req -> SongMenuSheet(req, actions) { actions.menu = null } }
    actions.onlineMenu?.let { t -> OnlineMenuSheet(t, actions) { actions.onlineMenu = null } }
    actions.playlistPick?.let { songs -> AddToPlaylistDialog(songs, actions) { actions.playlistPick = null } }
    actions.info?.let { song -> SongInfoDialog(song) { actions.info = null } }
    if (actions.sleepOpen) SleepTimerSheet { actions.sleepOpen = false }
    if (actions.speedOpen) SpeedDialog { actions.speedOpen = false }
}

@Composable
private fun MenuItem(icon: Int, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ic(icon, null, size = 22.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(18.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SongMenuSheet(req: SongMenuRequest, actions: UiActions, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.container
    val favs by app.userData.favoriteSet.collectAsStateWithLifecycle()
    val song = req.song
    val fav = song.id in favs
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(song, Modifier.size(56.dp), shape = RoundedCornerShape(12.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${song.artist} · ${song.album}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            MenuItem(Ion.playNext, "Play next") { app.player.playNext(listOf(song)); actions.toast("Plays next"); onDismiss() }
            MenuItem(Ion.list, "Add to queue") { app.player.addToQueue(listOf(song)); actions.toast("Added to queue"); onDismiss() }
            MenuItem(Ion.addCircle, "Add to playlist") { onDismiss(); actions.addToPlaylist(listOf(song)) }
            MenuItem(if (fav) Ion.heart else Ion.heartOutline, if (fav) "Remove from favorites" else "Add to favorites") {
                app.userData.setFavorite(song.id, !fav); onDismiss()
            }
            req.extra?.let { ex -> MenuItem(ex.icon, ex.label) { ex.action(); onDismiss() } }
            MenuItem(Ion.disc, "Go to album") { onDismiss(); actions.open(Routes.album(song.albumId)) }
            MenuItem(Ion.person, "Go to artist") { onDismiss(); actions.open(Routes.artist(com.novasec.sonara.util.LibraryLogic.splitArtists(song.artist).first())) }
            MenuItem(Ion.share, "Share") { onDismiss(); runCatching { shareSong(ctx, song) } }
            MenuItem(Ion.edit, "Edit tags") { onDismiss(); actions.open(Routes.tags(listOf(song.id))) }
            MenuItem(Ion.info, "Song info") { onDismiss(); actions.info = song }
        }
    }
}

/** Options for an online track or station. There is no favourite or playlist here: those hold songs on the phone. */
@Composable
private fun OnlineMenuSheet(track: OnlineTrack, actions: UiActions, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.container
    val download = com.novasec.sonara.ui.screens.rememberDownloader()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(null, Modifier.size(56.dp), shape = RoundedCornerShape(12.dp), url = track.artworkUrl)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${track.artist} · ${track.source.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    OnlineLogic.licenseLabel(track.license)?.takeIf { track.source == OnlineSource.ARCHIVE }?.let {
                        Text("Licence: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            MenuItem(Ion.playNext, "Play next") { app.player.playOnlineNext(listOf(track)); actions.toast("Plays next"); onDismiss() }
            MenuItem(Ion.list, "Add to queue") { app.player.addOnlineToQueue(listOf(track)); actions.toast("Added to queue"); onDismiss() }
            if (track.canDownload) {
                MenuItem(Ion.download, "Download to your library") {
                    onDismiss()
                    download(track)
                }
            }
            track.pageUrl?.let { url ->
                MenuItem(Ion.openLink, "Open on ${track.source.label}") {
                    onDismiss()
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
        }
    }
}

@Composable
private fun AddToPlaylistDialog(songs: List<Song>, actions: UiActions, onDismiss: () -> Unit) {
    val app = LocalContext.current.container
    val playlists by app.userData.playlists.collectAsStateWithLifecycle()
    var newName by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (songs.size == 1) "Add to playlist" else "Add ${songs.size} songs to playlist") },
        text = {
            Column {
                OutlinedTextField(
                    value = newName, onValueChange = { newName = it }, singleLine = true,
                    label = { Text("New playlist") }, modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        TextButton(enabled = newName.isNotBlank(), onClick = {
                            scope.launch {
                                app.userData.createPlaylist(newName, songIds = songs.map { it.id })
                                actions.toast("Created “${newName.trim()}”")
                                onDismiss()
                            }
                        }) { Text("Create") }
                    },
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(playlists, key = { it.id }) { p ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                app.userData.addToPlaylist(p.id, songs.map { it.id })
                                actions.toast("Added to ${p.name}")
                                onDismiss()
                            }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Ic(Ion.list, null, size = 20.dp, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(Format.songs(p.count), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun SongInfoDialog(song: Song, onDismiss: () -> Unit) {
    val app = LocalContext.current.container
    val stats by app.userData.songStats.collectAsStateWithLifecycle()
    val st = stats[song.id]
    val df = DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault())
    val rows = listOfNotNull(
        "Title" to song.title,
        "Artist" to song.artist,
        "Album" to song.album,
        song.albumArtist?.takeIf { it.isNotBlank() }?.let { "Album artist" to it },
        song.genre?.takeIf { it.isNotBlank() }?.let { "Genre" to it },
        song.year.takeIf { it > 0 }?.let { "Year" to it.toString() },
        song.track.takeIf { it > 0 }?.let { "Track" to it.toString() },
        "Duration" to Format.duration(song.durationMs),
        "Format" to "${song.format} · ${song.mimeType}",
        song.bitrate?.let { "Bitrate" to "${it / 1000} kbps" },
        "Size" to Format.size(song.sizeBytes),
        "Added" to df.format(Date(song.dateAddedSec * 1000)),
        "Plays" to (st?.plays ?: 0).toString(),
        st?.let { "Last played" to df.format(Date(it.lastAt)) },
        "File" to song.path,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Song info") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                rows.forEach { (k, v) ->
                    Text(k, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(v, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(10.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SleepTimerSheet(onDismiss: () -> Unit) {
    val app = LocalContext.current.container
    val sleepAt by PlayerExtras.sleepAt.collectAsStateWithLifecycle()
    val afterCurrent by PlayerExtras.stopAfterCurrent.collectAsStateWithLifecycle()
    val afterQueue by PlayerExtras.stopAfterQueue.collectAsStateWithLifecycle()
    val actions = LocalActions.current
    val settings by app.settings.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(sleepAt) {
        while (sleepAt != null) { now = System.currentTimeMillis(); delay(1000) }
    }
    var custom by remember { mutableFloatStateOf(25f) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 20.dp)) {
            Text("Sleep timer", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            val status = when {
                sleepAt != null -> "Music stops in ${Format.duration((sleepAt!! - now).coerceAtLeast(0))}"
                afterCurrent -> "Music stops when this song ends"
                afterQueue -> "Music stops when the queue ends"
                else -> "Off"
            }
            Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 30, 45, 60, 90).forEach { m ->
                    FilterChip(selected = false, onClick = { app.player.setSleepTimer(m); onDismiss() }, label = { Text("$m min") })
                }
                FilterChip(selected = afterCurrent, onClick = { app.player.setStopAfterCurrent(!afterCurrent); onDismiss() }, label = { Text("End of song") })
                FilterChip(selected = afterQueue, onClick = { app.player.setStopAfterQueue(!afterQueue); onDismiss() }, label = { Text("End of queue") })
            }
            Spacer(Modifier.height(16.dp))
            Text("Custom: ${custom.toInt()} min", style = MaterialTheme.typography.labelLarge)
            Slider(value = custom, onValueChange = { custom = it }, valueRange = 1f..180f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Fade out over the last 30 seconds", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = settings.sleepFadeOut, onCheckedChange = { v -> scope.launch { app.settings.update { it.copy(sleepFadeOut = v) } } })
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = { app.player.setSleepTimer(custom.toInt()); onDismiss() }) { Text("Start ${custom.toInt()} min") }
                if (sleepAt != null || afterCurrent || afterQueue) {
                    TextButton(onClick = {
                        app.player.setSleepTimer(null)
                        app.player.setStopAfterCurrent(false)
                        app.player.setStopAfterQueue(false)
                        onDismiss()
                    }) { Text("Turn off") }
                }
            }
            TextButton(onClick = { onDismiss(); actions.open(Routes.AUTOMATION) }) { Text("Wake-up music and more automation") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeedDialog(onDismiss: () -> Unit) {
    val app = LocalContext.current.container
    val state by app.player.state.collectAsStateWithLifecycle()
    var speed by remember { mutableFloatStateOf(state.speed) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Playback speed") },
        text = {
            Column {
                Text(String.format(Locale.US, "%.2fx", speed), style = MaterialTheme.typography.headlineSmall)
                Slider(value = speed, onValueChange = { speed = (it * 20).toInt() / 20f }, onValueChangeFinished = { app.player.setSpeed(speed) }, valueRange = 0.5f..2f)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { s ->
                        FilterChip(selected = speed == s, onClick = { speed = s; app.player.setSpeed(s) }, label = { Text("${s}x") })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
