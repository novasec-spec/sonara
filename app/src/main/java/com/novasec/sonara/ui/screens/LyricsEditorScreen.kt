package com.novasec.sonara.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novasec.sonara.container
import com.novasec.sonara.data.LyricsState
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.ScreenTitle
import com.novasec.sonara.util.Lrc
import com.novasec.sonara.util.LyricsEdit
import com.novasec.sonara.util.LyricsEdit.DraftLine
import kotlinx.coroutines.launch

/**
 * Write, paste or fix a song's lyrics, then time them by tapping along while the song plays.
 * Saved lyrics are kept by SONARA and come first whenever the song plays.
 */
@Composable
fun LyricsEditorScreen(songId: Long, startTapping: Boolean, onBack: () -> Unit) {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    val player by app.player.state.collectAsStateWithLifecycle()
    val song = lib.song(songId)

    var lines by remember { mutableStateOf<List<DraftLine>?>(null) }
    var text by remember { mutableStateOf("") }
    var tab by remember { mutableIntStateOf(0) }
    var selected by remember { mutableIntStateOf(0) }
    var dirty by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }

    LaunchedEffect(songId, song != null) {
        if (song == null || lines != null) return@LaunchedEffect
        val found = app.lyrics.load(song, online = false) as? LyricsState.Found
        val start = LyricsEdit.fromLyrics(found?.lyrics)
        lines = start
        text = LyricsEdit.toText(start)
        selected = LyricsEdit.nextToTap(start)
        if (startTapping && start.isNotEmpty()) tab = 1
    }

    fun syncFromText() {
        val l = LyricsEdit.fromText(text, lines.orEmpty())
        lines = l
        selected = selected.coerceIn(0, (l.size - 1).coerceAtLeast(0))
    }

    fun save() {
        val s = song ?: return
        if (tab == 0) syncFromText()
        val l = lines.orEmpty()
        if (l.none { it.text.isNotBlank() }) { actions.toast("There are no lyrics to save yet"); return }
        val built = LyricsEdit.build(l, s.durationMs)
        app.scope.launch {
            app.lyrics.saveUser(s, built)
            actions.toast(if (built.synced) "Lyrics saved with times" else "Lyrics saved")
            dirty = false
            onBack()
        }
    }

    BackHandler(enabled = dirty) { confirmLeave = true }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        ScreenTitle("Lyrics", onBack = { if (dirty) confirmLeave = true else onBack() }) {
            TextButton(onClick = { save() }) { Text("Save") }
        }
        if (song == null) {
            Text("This song isn't in your library any more.", Modifier.padding(24.dp))
            return@Column
        }
        Text(
            "${song.title} · ${song.artist}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp),
        )
        TabRow(selectedTabIndex = tab, modifier = Modifier.padding(top = 8.dp)) {
            Tab(selected = tab == 0, onClick = { tab = 0; text = LyricsEdit.toText(lines.orEmpty()) }, text = { Text("Words") })
            Tab(selected = tab == 1, onClick = { if (tab == 0) syncFromText(); tab = 1 }, text = { Text("Timing") })
        }
        val current = lines
        when {
            current == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            tab == 0 -> Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; dirty = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 260.dp),
                    placeholder = { Text("Type or paste the lyrics here, one sung line per line") },
                    label = { Text("Lyrics") },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Lines you change lose their times; the rest keep them. Use Timing to time lines by tapping along with the song.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            current.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                Text("Type or paste the lyrics in Words first, then come back here to time them.", style = MaterialTheme.typography.bodyMedium)
            }
            else -> TimingPane(
                lines = current,
                selected = selected,
                playingThis = player.currentId == songId,
                isPlaying = player.isPlaying,
                onSelect = { i ->
                    selected = i
                    current[i].timeMs?.let { t -> if (player.currentId == songId) app.player.seekTo((t - 2000).coerceAtLeast(0)) }
                },
                onTap = {
                    val t = (app.player.position - 150).coerceAtLeast(0)
                    lines = current.mapIndexed { i, l ->
                        when {
                            i == selected -> l.copy(timeMs = t)
                            i > selected && (l.timeMs ?: Long.MAX_VALUE) < t -> l.copy(timeMs = null) // later lines can't be earlier
                            else -> l
                        }
                    }
                    selected = (selected + 1).coerceAtMost(current.size - 1)
                    dirty = true
                },
                onNudge = { delta ->
                    val l = current[selected]
                    val t = l.timeMs ?: return@TimingPane
                    lines = current.toMutableList().also { it[selected] = l.copy(timeMs = (t + delta).coerceAtLeast(0)) }
                    dirty = true
                },
                onUndo = {
                    val last = current.indexOfLast { it.timeMs != null }
                    if (last >= 0) {
                        lines = current.toMutableList().also { it[last] = it[last].copy(timeMs = null) }
                        selected = last
                        dirty = true
                    }
                },
                onClear = { lines = current.map { it.copy(timeMs = null) }; selected = 0; dirty = true },
                onPlaySong = { app.player.play(listOf(song), 0, source = "Lyrics editor") },
                onToggle = { app.player.toggle() },
                onBack5 = { app.player.seekTo((app.player.position - 5000).coerceAtLeast(0)) },
            )
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Leave without saving?") },
            text = { Text("Your changes to these lyrics will be lost.") },
            confirmButton = { TextButton(onClick = { confirmLeave = false; dirty = false; onBack() }) { Text("Leave") } },
            dismissButton = { TextButton(onClick = { confirmLeave = false; save() }) { Text("Save") } },
        )
    }
}

@Composable
private fun TimingPane(
    lines: List<DraftLine>,
    selected: Int,
    playingThis: Boolean,
    isPlaying: Boolean,
    onSelect: (Int) -> Unit,
    onTap: () -> Unit,
    onNudge: (Long) -> Unit,
    onUndo: () -> Unit,
    onClear: () -> Unit,
    onPlaySong: () -> Unit,
    onToggle: () -> Unit,
    onBack5: () -> Unit,
) {
    val list = rememberLazyListState()
    LaunchedEffect(selected) { list.animateScrollToItem((selected - 2).coerceAtLeast(0)) }
    val timed = lines.count { it.timeMs != null }
    Column(Modifier.fillMaxSize()) {
        Text(
            "Play the song and press Time this line as each line starts. Tap a line to pick it. $timed of ${lines.size} lines timed.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
            itemsIndexed(lines) { i, line ->
                val sel = i == selected
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp))
                        .clickable { onSelect(i) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        line.timeMs?.let { Lrc.stamp(it) } ?: "--:--.--",
                        fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium,
                        color = if (line.timeMs != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        line.text.ifBlank { "• • • (break)" }, style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (sel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!playingThis) {
                FilledTonalButton(onClick = onPlaySong, modifier = Modifier.fillMaxWidth()) {
                    Ic(Ion.play, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("Play this song")
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack5, enabled = playingThis) { Ic(Ion.back, "Back 5 seconds", size = 20.dp) }
                IconButton(onClick = onToggle, enabled = playingThis) { Ic(if (isPlaying) Ion.pause else Ion.play, if (isPlaying) "Pause" else "Play", size = 22.dp) }
                TextButton(onClick = { onNudge(-200) }, enabled = lines.getOrNull(selected)?.timeMs != null, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("-0.2s") }
                TextButton(onClick = { onNudge(200) }, enabled = lines.getOrNull(selected)?.timeMs != null, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("+0.2s") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onUndo, enabled = timed > 0, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Undo") }
            }
            Button(onClick = onTap, enabled = playingThis, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Ic(Ion.time, null, size = 20.dp); Spacer(Modifier.width(8.dp)); Text("Time this line")
            }
            if (timed > 0) TextButton(onClick = onClear, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Clear all times") }
        }
    }
}
