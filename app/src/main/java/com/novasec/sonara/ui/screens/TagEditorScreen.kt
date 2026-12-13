package com.novasec.sonara.ui.screens

import android.Manifest
import android.app.Activity
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novasec.sonara.container
import com.novasec.sonara.data.Song
import com.novasec.sonara.data.TagEditor
import com.novasec.sonara.data.TagSaveResult
import com.novasec.sonara.ui.components.Artwork
import com.novasec.sonara.ui.components.EmptyState
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.ScreenTitle
import com.novasec.sonara.util.TagField
import com.novasec.sonara.util.TagLogic
import kotlinx.coroutines.launch

/** Edits tags for one song, or the shared tags (artist, album, genre, year) of several. */
@Composable
fun TagEditorScreen(songIds: List<Long>, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    val songs = remember(songIds, lib.loaded) { songIds.mapNotNull { lib.song(it) } }
    val scope = rememberCoroutineScope()

    if (songs.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            ScreenTitle("Edit tags", Modifier.statusBarsPadding(), onBack = onBack)
            EmptyState(Ion.edit, "Song not found", "It may have been moved or deleted.")
        }
        return
    }

    val single = songs.size == 1
    val fields = remember(single) { TagField.entries.filter { single || !it.perSong } }
    val original = remember(songs) { fields.associateWith { f -> TagLogic.common(songs.map { TagEditor.valueOf(it, f) }) } }
    val values = remember(songs) { mutableStateMapOf<TagField, String>().apply { fields.forEach { put(it, original[it] ?: "") } } }
    var saving by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val problems = TagLogic.validate(values.toMap())
    val changes = TagLogic.changes(original, values.toMap())

    // The save runs after Android grants write access; pending holds what to do then.
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val writeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val next = pending
        pending = null
        if (res.resultCode == Activity.RESULT_OK) next?.invoke() else { saving = false; error = "Nothing was changed because write access wasn't allowed." }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val next = pending
        pending = null
        if (granted) next?.invoke() else { saving = false; error = "SONARA needs storage access to change song files on this Android version." }
    }

    fun ask(sender: IntentSender, then: () -> Unit) {
        pending = then
        writeLauncher.launch(IntentSenderRequest.Builder(sender).build())
    }

    fun runSave(from: Int) {
        scope.launch {
            var saved = 0
            for (i in from until songs.size) {
                progress = i
                when (val r = app.tagEditor.save(songs[i], changes)) {
                    TagSaveResult.Saved -> saved++
                    is TagSaveResult.NeedsPermission -> { ask(r.sender) { runSave(i) }; return@launch }
                    is TagSaveResult.Failed -> {
                        saving = false
                        error = if (single) r.reason else "${songs[i].title}: ${r.reason}"
                        if (saved + from > 0) app.library.refresh()
                        return@launch
                    }
                }
            }
            app.library.refresh()
            saving = false
            actions.toast(if (single) "Tags saved" else "Tags saved to ${songs.size} songs")
            onBack()
        }
    }

    fun startSave() {
        error = null
        saving = true
        val go = { runSave(0) }
        when {
            Build.VERSION.SDK_INT >= 30 -> {
                val sender = app.tagEditor.writeRequest(songs)
                if (sender == null) go() else ask(sender, go)
            }
            Build.VERSION.SDK_INT <= 28 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED -> {
                pending = go
                permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
            else -> go()
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenTitle(if (single) "Edit tags" else "Edit ${songs.size} songs", Modifier.statusBarsPadding(), onBack = onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Artwork(songs.first(), Modifier.size(56.dp), shape = RoundedCornerShape(12.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (single) songs.first().title else songs.map { it.album }.distinct().joinToString(", "),
                        style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (single) "${songs.first().format} · ${songs.first().path.substringAfterLast('/')}" else "Title and track number stay as they are on each song",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            fields.forEach { f ->
                val numeric = f == TagField.YEAR || f == TagField.TRACK
                OutlinedTextField(
                    value = values[f] ?: "",
                    onValueChange = { v -> values[f] = if (numeric) v.filter { it.isDigit() }.take(4) else v.take(250) },
                    label = { Text(f.label) },
                    placeholder = { if (original[f] == null) Text("Different on each song") },
                    singleLine = true,
                    isError = problems[f] != null,
                    supportingText = problems[f]?.let { msg -> { Text(msg) } },
                    keyboardOptions = if (numeric) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(
                "SONARA writes these changes into the song files, so other apps see them too. Android will ask you to allow it first.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            if (saving) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(if (single) "Saving…" else "Saving ${progress + 1} of ${songs.size}…", Modifier.weight(1f))
            } else {
                Text(
                    if (changes.isEmpty()) "No changes yet" else "${changes.size} change${if (changes.size == 1) "" else "s"}",
                    Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(onClick = { startSave() }, enabled = !saving && changes.isNotEmpty() && problems.isEmpty()) {
                Ic(Ion.save, null, size = 18.dp)
                Spacer(Modifier.width(6.dp))
                Text("Save tags")
            }
        }
    }
}
