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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RadioButton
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
import com.novasec.sonara.auto.AutoLyricsEngine
import com.novasec.sonara.auto.SpeechModels
import com.novasec.sonara.container
import com.novasec.sonara.data.LyricsSource
import com.novasec.sonara.data.LyricsState
import com.novasec.sonara.data.Song
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.Routes
import com.novasec.sonara.util.LyricLine
import com.novasec.sonara.util.Lrc
import kotlinx.coroutines.launch

/** Lyrics for the current song, shown in place of the artwork on Now Playing. */
@Composable
fun LyricsPanel(song: Song?, isPlaying: Boolean, accent: Color, modifier: Modifier = Modifier) {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val settings by app.settings.settings.collectAsStateWithLifecycle()
    val auto by app.autoLyrics.state.collectAsStateWithLifecycle()
    var reload by remember { mutableIntStateOf(0) }
    var searchNow by remember(song?.id) { mutableStateOf(false) }
    var autoAsk by remember { mutableStateOf<AutoAsk?>(null) }  // not keyed to the song: the dialog stays if the next song starts
    var menuOpen by remember { mutableStateOf(false) }

    val state by produceState<LyricsState>(LyricsState.Loading, song?.id, settings.lyricsOnline, searchNow, reload) {
        if (song == null) { value = LyricsState.Missing(false); return@produceState }
        value = app.lyrics.cached(song) ?: LyricsState.Loading
        if (searchNow && (value as? LyricsState.Missing)?.searchedOnline == false) value = LyricsState.Loading
        value = app.lyrics.load(song, settings.lyricsOnline || searchNow)
    }

    // A finished auto lyrics job for this song: show the new lyrics (the engine itself says what happened).
    LaunchedEffect(auto, song?.id) {
        val a = auto
        if (a is AutoLyricsEngine.State.Finished && a.songId == song?.id) {
            if (a.ok) reload++
            app.autoLyrics.dismiss()
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && song != null) app.scope.launch {
            if (app.lyrics.import(song, uri)) { reload++; actions.toast("Lyrics added") } else actions.toast("That file has no lyrics in it")
        }
    }

    fun askAuto(mode: AutoLyricsEngine.Mode, lines: List<String> = emptyList()) {
        when {
            song == null -> Unit
            !app.autoLyrics.available -> actions.toast("Auto lyrics can't run on this phone")
            app.autoLyrics.busy() -> actions.toast("SONARA is already working on lyrics for another song")
            else -> autoAsk = AutoAsk(song, mode, lines)
        }
    }

    val working = auto.takeIf { (it is AutoLyricsEngine.State.Working && it.songId == song?.id) || (it is AutoLyricsEngine.State.Downloading && it.songId == song?.id) }

    Box(modifier, contentAlignment = Alignment.Center) {
        if (working != null) {
            AutoProgress(working, accent) { app.autoLyrics.cancel() }
        } else when (val s = state) {
            LyricsState.Loading -> CircularProgressIndicator(color = accent, modifier = Modifier.size(32.dp))
            is LyricsState.Found -> Column(Modifier.fillMaxSize()) {
                if (s.lyrics.synced) SyncedLyrics(s.lyrics.lines, isPlaying, accent, Modifier.weight(1f))
                else PlainLyrics(s.lyrics.lines, Modifier.weight(1f))
                if (!s.lyrics.synced && song != null) {
                    // Plain lyrics: offer to time them so they follow the song.
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalButton(onClick = { askAuto(AutoLyricsEngine.Mode.SYNC, s.lyrics.lines.map { it.text }) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                            Ic(Ion.sparkles, null, size = 16.dp); Spacer(Modifier.width(6.dp)); Text("Auto-sync")
                        }
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = { actions.open(Routes.lyricsEditor(song.id, tap = true)) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                            Ic(Ion.time, null, size = 16.dp); Spacer(Modifier.width(6.dp)); Text("Tap along")
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        s.source.label + if (!s.lyrics.synced) " · not synced" else "",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                    )
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Ic(Ion.more, "Lyrics options", size = 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (song != null) {
                                DropdownMenuItem(text = { Text("Edit lyrics") }, leadingIcon = { Ic(Ion.pencil, null, size = 18.dp) },
                                    onClick = { menuOpen = false; actions.open(Routes.lyricsEditor(song.id)) })
                                DropdownMenuItem(text = { Text(if (s.lyrics.synced) "Retime by tapping along" else "Time by tapping along") }, leadingIcon = { Ic(Ion.time, null, size = 18.dp) },
                                    onClick = { menuOpen = false; actions.open(Routes.lyricsEditor(song.id, tap = true)) })
                                DropdownMenuItem(text = { Text(if (s.lyrics.synced) "Retime automatically" else "Time automatically") }, leadingIcon = { Ic(Ion.sparkles, null, size = 18.dp) },
                                    onClick = { menuOpen = false; askAuto(AutoLyricsEngine.Mode.SYNC, s.lyrics.lines.map { it.text }.filter { it.isNotBlank() }) })
                                if (s.source == LyricsSource.AUTO) {
                                    DropdownMenuItem(text = { Text("Listen to the song again") }, leadingIcon = { Ic(Ion.mic, null, size = 18.dp) },
                                        onClick = { menuOpen = false; askAuto(AutoLyricsEngine.Mode.HEAR) })
                                }
                            }
                            DropdownMenuItem(text = { Text("Replace with a file") }, leadingIcon = { Ic(Ion.document, null, size = 18.dp) },
                                onClick = { menuOpen = false; picker.launch(arrayOf("*/*")) })
                            if (s.source != LyricsSource.FILE && s.source != LyricsSource.TAGS) {
                                DropdownMenuItem(text = { Text("Remove these lyrics") }, leadingIcon = { Ic(Ion.trash, null, size = 18.dp) },
                                    onClick = { menuOpen = false; song?.let { sg -> app.scope.launch { app.lyrics.remove(sg, s.source); reload++; actions.toast("Lyrics removed") } } })
                            }
                        }
                    }
                }
            }
            LyricsState.Instrumental -> Message(
                title = "Instrumental",
                body = "LRCLIB lists this song as instrumental, so there are no words to show.",
            ) {
                OutlinedButton(onClick = { song?.let { actions.open(Routes.lyricsEditor(it.id)) } }) { Ic(Ion.pencil, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("Write or paste lyrics") }
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Ic(Ion.document, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("Add .lrc file") }
            }
            is LyricsState.Missing -> Message(
                title = if (s.offline) "Couldn't reach the lyrics sites" else "No lyrics for this song",
                body = when {
                    s.offline -> "Check your connection and try again. SONARA can still make lyrics from the song itself, offline."
                    s.searchedOnline -> "They aren't in the song file or online. SONARA can listen to the song and write down the words, or you can add your own."
                    settings.lyricsOnline -> "They aren't in the song file, and this song is missing a title or artist to look up. SONARA can listen to the song and write down the words."
                    else -> "They aren't in the song file. SONARA can listen to the song and write down the words, look them up online, or you can add your own."
                },
            ) {
                if (app.autoLyrics.available) {
                    FilledTonalButton(onClick = { askAuto(AutoLyricsEngine.Mode.HEAR) }) { Ic(Ion.sparkles, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("Make lyrics from the song") }
                }
                if (!s.searchedOnline) {
                    OutlinedButton(onClick = { searchNow = true; reload++ }) { Ic(Ion.cloudDownload, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("Search online") }
                }
                OutlinedButton(onClick = { song?.let { actions.open(Routes.lyricsEditor(it.id)) } }) { Ic(Ion.pencil, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("Write or paste lyrics") }
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Ic(Ion.document, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("Add .lrc file") }
                if (!settings.lyricsOnline) {
                    TextButton(onClick = { app.scope.launch { app.settings.update { it.copy(lyricsOnline = true) } } }) { Text("Always look up lyrics online") }
                }
            }
        }
    }

    autoAsk?.let { ask ->
        AutoLyricsDialog(ask.mode, onDismiss = { autoAsk = null }) {
            autoAsk = null
            if (!app.autoLyrics.start(ask.song, ask.mode, ask.lines)) actions.toast("SONARA is already working on lyrics for another song")
        }
    }
}

private data class AutoAsk(val song: com.novasec.sonara.data.Song, val mode: AutoLyricsEngine.Mode, val lines: List<String>)

/** Progress while SONARA downloads the speech model or listens to the song. */
@Composable
private fun AutoProgress(state: AutoLyricsEngine.State, accent: Color, onStop: () -> Unit) {
    val (title, detail, fraction) = when (state) {
        is AutoLyricsEngine.State.Downloading -> Triple(
            "Downloading the speech model",
            "${state.done / 1_000_000} of ${state.model.sizeLabel}. This happens once.",
            state.done.toFloat() / state.model.bytes,
        )
        is AutoLyricsEngine.State.Working -> Triple(
            state.stage.label,
            when (state.stage) {
                AutoLyricsEngine.Stage.READING -> "Getting the audio ready on your phone"
                AutoLyricsEngine.Stage.LISTENING -> "${state.percent}%. A long song can take a few minutes. You can keep listening."
                AutoLyricsEngine.Stage.LINING_UP -> "Almost done"
            },
            state.percent / 100f,
        )
        else -> Triple("", "", 0f)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Ic(Ion.sparkles, null, size = 34.dp, tint = accent)
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, color = accent, modifier = Modifier.fillMaxWidth())
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        OutlinedButton(onClick = onStop) { Ic(Ion.stopCircle, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("Stop") }
    }
}

/** Asks before auto lyrics runs: which speech model (downloaded once) and which language. */
@Composable
fun AutoLyricsDialog(mode: AutoLyricsEngine.Mode, onDismiss: () -> Unit, onStart: () -> Unit) {
    val app = LocalContext.current.container
    val s by app.settings.settings.collectAsStateWithLifecycle()
    var model by remember { mutableStateOf(SpeechModels.byId(s.autoLyricsModel)) }
    var lang by remember { mutableStateOf(s.autoLyricsLang) }
    var langOpen by remember { mutableStateOf(false) }
    val need = !app.autoLyrics.isDownloaded(model)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Ic(Ion.sparkles, null, size = 26.dp) },
        title = { Text(if (mode == AutoLyricsEngine.Mode.HEAR) "Make lyrics from the song" else "Time these lyrics to the song") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (mode == AutoLyricsEngine.Mode.HEAR)
                        "SONARA listens to the song on your phone and writes down the words it hears, with their times. Singing over music is hard to hear, so expect some mistakes. You can fix them in the editor."
                    else "SONARA listens for the words in the song and lines each of your lyric lines up with when it is sung. It all happens on your phone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text("Speech model", style = MaterialTheme.typography.labelLarge)
                SpeechModels.all.forEach { m ->
                    Row(Modifier.fillMaxWidth().clickable { model = m }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = m.id == model.id, onClick = { model = m })
                        Column {
                            Text("${m.label}, ${m.sizeLabel}" + if (app.autoLyrics.isDownloaded(m)) " · downloaded" else "", style = MaterialTheme.typography.bodyMedium)
                            Text(m.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Text("Song language", style = MaterialTheme.typography.labelLarge)
                Box {
                    OutlinedButton(onClick = { langOpen = true }) { Text(SpeechModels.languageLabel(lang)); Spacer(Modifier.width(4.dp)); Ic(Ion.chevronDown, null, size = 16.dp) }
                    DropdownMenu(expanded = langOpen, onDismissRequest = { langOpen = false }) {
                        SpeechModels.languages.forEach { (code, label) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { lang = code; langOpen = false })
                        }
                    }
                }
                if (need) Text(
                    "The model is downloaded once from Hugging Face (OpenAI's Whisper, in the whisper.cpp format). It's ${model.sizeLabel}, so Wi-Fi is best. Your music never leaves your phone.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                app.scope.launch {
                    app.settings.update { it.copy(autoLyricsModel = model.id, autoLyricsLang = lang) }
                    onStart()
                }
            }) { Text(if (need) "Download and start" else "Start") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun Message(title: String, body: String, buttons: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
