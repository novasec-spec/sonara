@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.novasec.sonara.ui.screens

import com.novasec.sonara.ui.components.glassOn
import com.novasec.sonara.ui.components.GlassIcon
import com.novasec.sonara.ui.components.bottomSpace
import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novasec.sonara.BuildConfig
import com.novasec.sonara.container
import com.novasec.sonara.data.Settings
import com.novasec.sonara.data.Song
import com.novasec.sonara.data.ThemeMode
import com.novasec.sonara.ui.components.ArtSize
import com.novasec.sonara.ui.components.Artwork
import com.novasec.sonara.ui.components.EmptyState
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.Routes
import com.novasec.sonara.ui.components.ScreenTitle
import com.novasec.sonara.ui.theme.Accents
import com.novasec.sonara.util.Format
import com.novasec.sonara.util.LibraryLogic
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onBack: (() -> Unit)?) {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val s by app.settings.settings.collectAsStateWithLifecycle()
    val lib by app.library.library.collectAsStateWithLifecycle()
    fun set(block: (Settings) -> Settings) { app.scope.launch { app.settings.update(block) } }
    var naming by remember { mutableStateOf(false) }
    var autoOpen by remember { mutableStateOf(false) }
    var minDurOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomSpace(32.dp)) {
        item { ScreenTitle("Settings", Modifier.statusBarsPadding(), onBack = onBack) }

        item { Group("Appearance") }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                Text("Theme", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { m -> FilterChip(s.themeMode == m, { set { it.copy(themeMode = m) } }, label = { Text(m.label) }, shape = RoundedCornerShape(12.dp)) }
                }
                Spacer(Modifier.height(14.dp))
                Text("Accent colour", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Accents.forEachIndexed { i, a ->
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(a.color)
                                .then(if (s.accent == i) Modifier.border(3.dp, MaterialTheme.colorScheme.onBackground, CircleShape) else Modifier)
                                .clickable { set { it.copy(accent = i) } },
                            contentAlignment = Alignment.Center,
                        ) { if (s.accent == i) Ic(Ion.check, a.name, size = 18.dp, tint = androidx.compose.ui.graphics.Color.White) }
                    }
                }
            }
        }
        item { Toggle(Ion.palette, "Colours from artwork", "Now Playing takes its colours from the album cover", s.artworkColors) { v -> set { it.copy(artworkColors = v) } } }
        item { Toggle(Ion.image, "Blurred artwork background", if (Build.VERSION.SDK_INT >= 31) "Soft blur behind Now Playing" else "Needs Android 12 or newer", s.blurBackground, enabled = Build.VERSION.SDK_INT >= 31) { v -> set { it.copy(blurBackground = v) } } }
        item { Toggle(Ion.sparkles, "Glass look", "Frosted floating bottom bar, glass cards and icon bubbles", s.glassLook) { v -> set { it.copy(glassLook = v) } } }
        item { Toggle(Ion.pulse, "Reduce motion", "Fewer animations", s.reducedMotion) { v -> set { it.copy(reducedMotion = v) } } }
        item { Toggle(Ion.list, "Compact lists", "Fit more songs on screen", s.compactLists) { v -> set { it.copy(compactLists = v) } } }
        item { Toggle(Ion.stats, "Listening stats on Home", "Today, this week and your streak", s.showStatsOnHome) { v -> set { it.copy(showStatsOnHome = v) } } }
        item { Line(Ion.person, "Your name", s.userName.ifBlank { "Used in the Home greeting" }) { naming = true } }

        item { Group("Playback") }
        item { Line(Ion.options, "Equalizer", "Presets, bands, bass boost, surround and loudness") { actions.open(Routes.EQUALIZER) } }
        item { CrossfadePicker(s.crossfadeSec) { v -> set { it.copy(crossfadeSec = v) } } }
        if (s.crossfadeSec > 0) {
            item { Toggle(Ion.albums, "Keep albums seamless", "No crossfade between songs of the same album played in order", s.crossfadeSkipAlbums) { v -> set { it.copy(crossfadeSkipAlbums = v) } } }
        }
        item { BalanceSlider(s.balance) { v -> set { it.copy(balance = v) } } }
        item { Toggle(Ion.ear, "Mono audio", "Play both channels in each ear, handy with one earbud", s.monoAudio) { v -> set { it.copy(monoAudio = v) } } }
        item { Toggle(Ion.redo, "Resume where you left off", "Restore the queue and position when SONARA opens", s.resumeLastSession) { v -> set { it.copy(resumeLastSession = v) } } }
        item { Toggle(Ion.volume, "Skip silence", "Jump over silent parts of tracks", s.skipSilence) { v -> set { it.copy(skipSilence = v) } } }
        item { Toggle(Ion.moon, "Fade out on sleep timer", "Lower the volume over the last 30 seconds", s.sleepFadeOut) { v -> set { it.copy(sleepFadeOut = v) } } }
        item { Line(Ion.flash, "Automation", "Wake up to music, stop after the queue, headphones and Bluetooth, shortcuts") { actions.open(Routes.AUTOMATION) } }
        item { Line(Ion.apps, "Widgets", "Add SONARA widgets to your home screen") { actions.open(Routes.WIDGETS) } }
        item { Line(Ion.timer, "Sleep timer", "Stop playback after a set time") { actions.sleepOpen = true } }
        item { Line(Ion.speed, "Playback speed", "Change the speed for the current queue") { actions.speedOpen = true } }

        item { Group("Online") }
        item {
            Toggle(Ion.compass, "Discover online music",
                "Browse and stream free music from Audius, Creative Commons albums from the Internet Archive, and internet radio. Off means SONARA stays fully offline.",
                s.onlineEnabled) { v -> set { it.copy(onlineEnabled = v) } }
        }

        item { Group("Lyrics") }
        item { Toggle(Ion.globe, "Look up lyrics online", "When a song has no lyrics of its own, ask LRCLIB and lyrics.ovh, two free lyrics sites. Sends the title, artist, album and length.", s.lyricsOnline) { v -> set { it.copy(lyricsOnline = v) } } }
        item {
            val model = com.novasec.sonara.auto.SpeechModels.byId(s.autoLyricsModel)
            val have = app.autoLyrics.isDownloaded(model)
            Line(Ion.sparkles, "Auto lyrics",
                if (!app.autoLyrics.available) "Can't run on this phone"
                else "Makes lyrics from a song's own audio, on your phone. Model: ${model.label}, ${model.sizeLabel}" +
                    (if (have) ", downloaded" else ", not downloaded yet") + ". Language: ${com.novasec.sonara.auto.SpeechModels.languageLabel(s.autoLyricsLang)}.") {
                if (app.autoLyrics.available) autoOpen = true
            }
        }
        item { Line(Ion.refresh, "Clear downloaded lyrics", "Look songs up online again. Lyrics you added or SONARA made stay.") { app.scope.launch { app.lyrics.clearDownloaded(); actions.toast("Downloaded lyrics cleared") } } }

        item { Group("Library") }
        item {
            Line(Ion.refresh, "Rescan library",
                if (lib.scanning) "Scanning..." else "${Format.songs(lib.songs.size)} found" + if (lib.scannedAt > 0) " · last scan ${java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(lib.scannedAt))}" else "") {
                actions.toast("Scanning your music"); app.scope.launch { app.library.refresh() }
            }
        }
        item { Line(Ion.hourglass, "Skip short files", if (s.minDurationSec == 0) "Show every file" else "Hide files shorter than ${s.minDurationSec} seconds") { minDurOpen = true } }
        item { Toggle(Ion.radio, "Include non-music audio", "Show recordings, ringtones and other audio too", s.includeNonMusic) { v -> set { it.copy(includeNonMusic = v) } } }
        item { Line(Ion.eyeOff, "Hidden folders", if (s.excludedFolders.isEmpty()) "None hidden" else "${s.excludedFolders.size} hidden") { actions.open(Routes.EXCLUDED) } }
        item { Line(Ion.copy, "Find duplicates", "Songs with the same title, artist and length") { actions.open(Routes.DUPLICATES) } }
        item { Line(Ion.image, "Missing artwork", "Albums without a cover") { actions.open(Routes.MISSING_ART) } }

        item { Group("Privacy") }
        item { Toggle(Ion.time, "Keep listening history", "Powers stats, Recently played and Most played. Stored only on this phone.", s.recordHistory) { v -> set { it.copy(recordHistory = v) } } }
        item { Line(Ion.trash, "Clear listening history", "Removes all plays and stats") { confirmClear = true } }
        item { Line(Ion.search, "Clear search history", "Removes recent searches") { app.userData.clearSearches(); actions.toast("Search history cleared") } }
        item {
            val sent = listOfNotNull(
                "what you search for in Discover goes to Audius, the Internet Archive or Radio Browser".takeIf { s.onlineEnabled },
                "song titles go to LRCLIB and lyrics.ovh, for lyrics".takeIf { s.lyricsOnline },
            )
            Line(Ion.shield, "Your data",
                if (sent.isEmpty()) "No account, and nothing is sent anywhere. Library, playlists and stats stay on this phone."
                else "No account. Library, playlists and stats stay on this phone. Only " + sent.joinToString(", and ") + ".") {}
        }

        item { Group("About") }
        item {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("SONARA", style = com.novasec.sonara.ui.theme.Wordmark, color = MaterialTheme.colorScheme.primary)
                Text("Your music. Your world. Your sound.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (autoOpen) AutoLyricsSettingsDialog { autoOpen = false }

    if (naming) {
        var name by remember { mutableStateOf(s.userName) }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("What should SONARA call you?") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, placeholder = { Text("Your name") }) },
            confirmButton = { TextButton(onClick = { naming = false; set { it.copy(userName = name.trim()) } }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } },
        )
    }
    if (minDurOpen) {
        var v by remember { mutableFloatStateOf(s.minDurationSec.toFloat()) }
        AlertDialog(
            onDismissRequest = { minDurOpen = false },
            title = { Text("Skip short files") },
            text = {
                Column {
                    Text(if (v.toInt() == 0) "Show every audio file" else "Hide files shorter than ${v.toInt()} seconds")
                    Slider(v, { v = it }, valueRange = 0f..120f, steps = 23)
                    Text("Helps keep voice notes and notification sounds out of your library.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { minDurOpen = false; set { it.copy(minDurationSec = v.toInt()) } }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { minDurOpen = false }) { Text("Cancel") } },
        )
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear listening history?") },
        text = { Text("Your stats, Recently played and Most played start over. Songs, playlists and favorites stay.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; app.userData.clearHistory(); actions.toast("Listening history cleared") }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}

@Composable
private fun CrossfadePicker(value: Int, onChange: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ic(Ion.crossfade, null, size = 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text("Crossfade", style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (value == 0) "Off: songs change with no overlap" else "The end of each song blends into the next over $value seconds",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(Modifier.padding(start = 38.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 2, 4, 6, 8, 10, 12).forEach { sec ->
                FilterChip(
                    selected = value == sec,
                    onClick = { onChange(sec) },
                    label = { Text(if (sec == 0) "Off" else "$sec s") },
                    shape = RoundedCornerShape(12.dp),
                )
            }
        }
    }
}

@Composable
private fun BalanceSlider(value: Float, onChange: (Float) -> Unit) {
    var draft by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ic(Ion.balance, null, size = 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text("Balance", style = MaterialTheme.typography.bodyLarge)
                val pct = kotlin.math.abs(draft * 100).toInt()
                Text(
                    when {
                        pct == 0 -> "Centred"
                        draft < 0 -> "$pct% towards the left"
                        else -> "$pct% towards the right"
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (draft != 0f) TextButton(onClick = { draft = 0f; onChange(0f) }) { Text("Centre") }
        }
        Row(Modifier.padding(start = 38.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("L", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(
                value = draft,
                onValueChange = { v -> draft = if (kotlin.math.abs(v) < 0.04f) 0f else v },
                onValueChangeFinished = { onChange(draft) },
                valueRange = -1f..1f,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            Text("R", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun Group(title: String) {
    Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, top = 24.dp, bottom = 6.dp))
}

@Composable
internal fun Toggle(icon: Int, title: String, subtitle: String, value: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!value) }.padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassIcon(icon, null, size = 19.dp, bubble = 36.dp)
        Spacer(Modifier.width(if (glassOn) 14.dp else 18.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(value && enabled, onChange, enabled = enabled)
    }
}

@Composable
internal fun Line(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassIcon(icon, null, size = 19.dp, bubble = 36.dp)
        Spacer(Modifier.width(if (glassOn) 14.dp else 18.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ExcludedFoldersScreen(onBack: () -> Unit) {
    val app = LocalContext.current.container
    val s by app.settings.settings.collectAsStateWithLifecycle()
    val lib by app.library.library.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomSpace(24.dp)) {
        item {
            ScreenTitle("Hidden folders", Modifier.statusBarsPadding(), onBack = onBack)
            Text("Songs in hidden folders don't show anywhere in SONARA. Nothing is deleted.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
        items(lib.allFolders, key = { it.path }) { f ->
            val hidden = LibraryLogic.isExcluded(f.path, s.excludedFolders)
            Toggle(if (hidden) Ion.eyeOff else Ion.folder, f.name, "${Format.songs(f.songs.size)} · ${f.path}", !hidden) { show ->
                app.scope.launch {
                    app.settings.update { c ->
                        if (show) c.copy(excludedFolders = c.excludedFolders.filterNot { e -> f.path == e || f.path.startsWith(e.trimEnd('/') + "/") }.toSet())
                        else c.copy(excludedFolders = c.excludedFolders + f.path)
                    }
                }
            }
        }
        if (lib.allFolders.isEmpty()) item { EmptyState(Ion.folder, "No folders yet", "Folders with audio files show up here after a scan.") }
    }
}

@Composable
fun DuplicatesScreen(onBack: () -> Unit) {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    val groups = remember(lib) { LibraryLogic.duplicates(lib.songs) }
    val deleter = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) { actions.toast("Deleted"); app.scope.launch { app.library.refresh() } }
    }
    val context = LocalContext.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomSpace(24.dp)) {
        item {
            ScreenTitle("Duplicates", Modifier.statusBarsPadding(), onBack = onBack)
            Text(
                if (groups.isEmpty()) "" else "${groups.size} sets of songs look like copies of each other. Tap one to play it and compare.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
        if (groups.isEmpty()) item { EmptyState(Ion.checkCircle, "No duplicates found", "No two songs share the same title, artist and length.") }
        groups.forEachIndexed { gi, group ->
            item(key = "g$gi") {
                Text("${group.first().title} · ${group.first().artist}", style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            items(group, key = { "d${gi}-${it.id}" }) { song ->
                ListLine(
                    song.path.substringAfterLast('/'),
                    "${song.format} · ${Format.size(song.sizeBytes)}${song.bitrate?.let { " · ${it / 1000} kbps" } ?: ""} · ${song.folder}",
                    art = { Artwork(song, Modifier.size(46.dp), shape = RoundedCornerShape(10.dp)) },
                    onClick = { app.player.play(group, group.indexOf(song), "Duplicates") },
                    trailing = {
                        if (Build.VERSION.SDK_INT >= 30) IconButton(onClick = {
                            val pi = MediaStore.createDeleteRequest(context.contentResolver, listOf(song.uri))
                            deleter.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                        }) { Ic(Ion.trash, "Delete this copy", size = 20.dp, tint = MaterialTheme.colorScheme.error) }
                    },
                )
            }
        }
    }
}

@Composable
fun MissingArtworkScreen(onBack: () -> Unit) {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    val missing = remember { mutableStateListOf<com.novasec.sonara.data.Album>() }
    var checked by remember { mutableStateOf(0) }
    LaunchedEffect(lib.albums) {
        missing.clear(); checked = 0
        for (a in lib.albums) {
            if (app.artwork.load(a.cover, ArtSize.Small) == null) missing.add(a)
            checked++
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomSpace(24.dp)) {
        item {
            ScreenTitle("Missing artwork", Modifier.statusBarsPadding(), onBack = onBack)
            Text(
                if (checked < lib.albums.size) "Checking $checked of ${lib.albums.size} albums..." else "${missing.size} of ${lib.albums.size} albums have no cover in their files. Tap one to add a cover.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }
        if (checked >= lib.albums.size && missing.isEmpty()) item { EmptyState(Ion.checkCircle, "Every album has a cover", "Nice and tidy.") }
        items(missing, key = { it.id }) { a ->
            ListLine(a.title, "${a.artist} · ${Format.songs(a.songs.size)}",
                art = { Artwork(a.cover, Modifier.size(46.dp), shape = RoundedCornerShape(10.dp)) },
                onClick = { actions.open(Routes.albumTags(a.id)) })
        }
    }
}

/** Auto lyrics settings: which speech model, the songs' language, and removing downloaded models. */
@Composable
private fun AutoLyricsSettingsDialog(onDismiss: () -> Unit) {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val s by app.settings.settings.collectAsStateWithLifecycle()
    var langOpen by remember { mutableStateOf(false) }
    var downloaded by remember { mutableStateOf(app.autoLyrics.downloaded()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Auto lyrics") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("SONARA can listen to a song and write down its words, or time lyrics you already have. It runs on your phone with a speech model (OpenAI's Whisper, via whisper.cpp) that is downloaded once from Hugging Face when you first use it.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                Text("Speech model", style = MaterialTheme.typography.labelLarge)
                com.novasec.sonara.auto.SpeechModels.all.forEach { m ->
                    Row(Modifier.fillMaxWidth().clickable { app.scope.launch { app.settings.update { it.copy(autoLyricsModel = m.id) } } }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = s.autoLyricsModel == m.id, onClick = { app.scope.launch { app.settings.update { it.copy(autoLyricsModel = m.id) } } })
                        Column {
                            Text("${m.label}, ${m.sizeLabel}" + if (m in downloaded) " · downloaded" else "", style = MaterialTheme.typography.bodyMedium)
                            Text(m.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Song language", style = MaterialTheme.typography.labelLarge)
                Box {
                    TextButton(onClick = { langOpen = true }) { Text(com.novasec.sonara.auto.SpeechModels.languageLabel(s.autoLyricsLang)) }
                    DropdownMenu(expanded = langOpen, onDismissRequest = { langOpen = false }) {
                        com.novasec.sonara.auto.SpeechModels.languages.forEach { (code, label) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { langOpen = false; app.scope.launch { app.settings.update { it.copy(autoLyricsLang = code) } } })
                        }
                    }
                }
                if (downloaded.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = {
                        if (app.autoLyrics.busy()) actions.toast("Wait until SONARA finishes the lyrics it's making")
                        else { app.autoLyrics.deleteModels(); downloaded = app.autoLyrics.downloaded(); actions.toast("Speech models removed") }
                    }) { Text("Remove downloaded models (${downloaded.sumOf { it.bytes } / 1_000_000} MB)") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
