package com.novasec.sonara.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novasec.sonara.container
import com.novasec.sonara.data.LyricsSource
import com.novasec.sonara.data.LyricsState
import com.novasec.sonara.data.Song
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.util.LyricLine
import com.novasec.sonara.util.Lrc
import kotlinx.coroutines.launch

/** Lyrics for the current song, shown in place of the artwork on Now Playing. */
@Composable
fun LyricsPanel(song: Song?, isPlaying: Boolean, accent: Color, modifier: Modifier = Modifier) {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val settings by app.settings.settings.collectAsStateWithLifecycle()
    var reload by remember { mutableIntStateOf(0) }
    var searchNow by remember(song?.id) { mutableStateOf(false) }

    val state by produceState<LyricsState>(LyricsState.Loading, song?.id, settings.lyricsOnline, searchNow, reload) {
        if (song == null) { value = LyricsState.Missing(false); return@produceState }
        value = app.lyrics.cached(song) ?: LyricsState.Loading
        if (searchNow && (value as? LyricsState.Missing)?.searchedOnline == false) value = LyricsState.Loading
        value = app.lyrics.load(song, settings.lyricsOnline || searchNow)
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && song != null) app.scope.launch {
            if (app.lyrics.import(song, uri)) { reload++; actions.toast("Lyrics added") } else actions.toast("That file has no lyrics in it")
        }
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        when (val s = state) {
            LyricsState.Loading -> CircularProgressIndicator(color = accent, modifier = Modifier.size(32.dp))
            is LyricsState.Found -> Column(Modifier.fillMaxSize()) {
                if (s.lyrics.synced) SyncedLyrics(s.lyrics.lines, isPlaying, accent, Modifier.weight(1f))
                else PlainLyrics(s.lyrics.lines, Modifier.weight(1f))
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        s.source.label + if (!s.lyrics.synced) " · not synced" else "",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                    )
                    if (s.source == LyricsSource.SAVED || s.source == LyricsSource.LRCLIB) {
                        TextButton(onClick = { song?.let { sg -> app.scope.launch { app.lyrics.remove(sg); reload++; actions.toast("Lyrics removed") } } }) { Text("Remove") }
                    } else {
                        TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Replace") }
                    }
                }
            }
            LyricsState.Instrumental -> Message(
                title = "Instrumental",
                body = "LRCLIB lists this song as instrumental, so there are no words to show.",
            ) {
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Ic(Ion.document, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("Add .lrc file") }
            }
            is LyricsState.Missing -> Message(
                title = if (s.offline) "Couldn't reach LRCLIB" else "No lyrics for this song",
                body = when {
                    s.offline -> "Check your connection and try again. Lyrics in the song file or an .lrc file still work offline."
                    s.searchedOnline -> "They aren't in the song file or on LRCLIB. You can add an .lrc file you have."
                    settings.lyricsOnline -> "They aren't in the song file, and this song is missing a title or artist to look up."
                    else -> "They aren't in the song file. SONARA can look them up on LRCLIB, a free lyrics library, or you can add an .lrc file."
                },
            ) {
                if (!s.searchedOnline) {
                    FilledTonalButton(onClick = { searchNow = true; reload++ }) { Ic(Ion.cloudDownload, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("Search LRCLIB") }
                }
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Ic(Ion.document, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("Add .lrc file") }
                if (!settings.lyricsOnline) {
                    TextButton(onClick = { app.scope.launch { app.settings.update { it.copy(lyricsOnline = true) } } }) { Text("Always look up lyrics online") }
                }
            }
        }
    }
}

@Composable
private fun Message(title: String, body: String, buttons: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Ic(Ion.text, null, size = 34.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        buttons()
    }
}

@Composable
private fun SyncedLyrics(lines: List<LyricLine>, isPlaying: Boolean, accent: Color, modifier: Modifier) {
    val app = LocalContext.current.container
    val pos = rememberPosition(true)
    // A small lead so the line lights up as it starts, not after.
    val current = Lrc.indexAt(lines, pos + 200)
    val list = rememberLazyListState()
    var userScrolledAt by remember { mutableStateOf(0L) }
    var autoScrolling by remember { mutableStateOf(false) }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress && !autoScrolling) userScrolledAt = System.currentTimeMillis() }
    LaunchedEffect(current) {
        // Follow the song, unless the listener scrolled the lyrics in the last few seconds.
        if (System.currentTimeMillis() - userScrolledAt < 3000) return@LaunchedEffect
        val viewport = list.layoutInfo.viewportSize.height
        autoScrolling = true
        try { list.animateScrollToItem((current + 1).coerceAtLeast(0), scrollOffset = -(viewport / 3)) } finally { autoScrolling = false }
    }
    LazyColumn(modifier.fillMaxWidth(), state = list, contentPadding = PaddingValues(horizontal = 28.dp)) {
        item { Spacer(Modifier.height(160.dp)) }
        itemsIndexed(lines) { i, line ->
            val active = i == current
            Text(
                line.text.ifBlank { "• • •" },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                color = when {
                    active -> accent
                    i < current -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                },
                modifier = Modifier.fillMaxWidth().clickable { app.player.seekTo(line.timeMs) }.padding(vertical = 8.dp),
            )
        }
        item { Spacer(Modifier.height(240.dp)) }
    }
}

@Composable
private fun PlainLyrics(lines: List<LyricLine>, modifier: Modifier) {
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 16.dp)) {
        lines.forEach { Text(it.text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 3.dp)) }
        Spacer(Modifier.height(40.dp))
    }
}
