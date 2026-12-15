@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.novasec.sonara.ui.screens

import com.novasec.sonara.ui.components.bottomSpace
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimeInput
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import com.novasec.sonara.ui.components.Ic
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novasec.sonara.R
import com.novasec.sonara.container
import com.novasec.sonara.data.Settings
import com.novasec.sonara.playback.PlaySchedule
import com.novasec.sonara.playback.PlayerExtras
import com.novasec.sonara.ui.MainActivity
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.ScreenTitle
import com.novasec.sonara.util.AutomationLogic
import com.novasec.sonara.util.ScheduleSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Settings > Automation: scheduled playback, stopping, headphones and Bluetooth, shortcuts. */
@Composable
fun AutomationScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.container
    val actions = LocalActions.current
    val s by app.settings.settings.collectAsStateWithLifecycle()
    val playlists by app.userData.playlists.collectAsStateWithLifecycle()
    val afterSong by PlayerExtras.stopAfterCurrent.collectAsStateWithLifecycle()
    val afterQueue by PlayerExtras.stopAfterQueue.collectAsStateWithLifecycle()
    var canAlarm by remember { mutableStateOf(PlaySchedule.canSchedule(context)) }
    var pickTime by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    // Coming back from the system's "Alarms & reminders" page
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val allowed = PlaySchedule.canSchedule(context)
        if (allowed != canAlarm) {
            canAlarm = allowed
            PlaySchedule.sync(context, app.settings.settings.value)
        }
        now = System.currentTimeMillis()
    }

    fun set(block: (Settings) -> Settings) {
        app.scope.launch {
            app.settings.update(block)
            PlaySchedule.sync(context, app.settings.current())
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomSpace(32.dp)) {
        item { ScreenTitle("Automation", Modifier.statusBarsPadding(), onBack = onBack) }

        item { Group("Wake up to music") }
        item {
            val next = PlaySchedule.next(s, now)
            val sub = when {
                !s.scheduleEnabled -> "Start music at a set time, like an alarm"
                !canAlarm -> "Waiting for permission to set alarms"
                next != null -> "Next: " + SimpleDateFormat("EEE d MMM, HH:mm", Locale.getDefault()).format(Date(next)) +
                    " · " + AutomationLogic.describeWait(now, next)
                else -> "On"
            }
            Toggle(Ion.alarm, "Scheduled playback", sub, s.scheduleEnabled) { v -> set { it.copy(scheduleEnabled = v) } }
        }
        if (Build.VERSION.SDK_INT >= 31 && !canAlarm) {
            item {
                Line(Ion.shield, "Allow SONARA to set alarms", "Android asks for this before an app can start something at an exact time") {
                    val i = Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                    runCatching { context.startActivity(i) }.onFailure { actions.toast("Open Settings > Apps > SONARA > Alarms & reminders") }
                }
            }
        }
        item {
            Line(Ion.time, "Time", AutomationLogic.formatTime(s.scheduleMinute)) { pickTime = true }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                Text("Days", style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (s.scheduleDays == 0) "Once, then it turns itself off" else AutomationLogic.describeDays(s.scheduleDays),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AutomationLogic.DAY_LABELS.forEachIndexed { i, label ->
                        val on = (s.scheduleDays shr i and 1) == 1
                        FilterChip(on, { set { it.copy(scheduleDays = it.scheduleDays xor (1 shl i)) } }, label = { Text(label) }, shape = RoundedCornerShape(12.dp))
                    }
                }
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { set { it.copy(scheduleDays = AutomationLogic.WEEKDAYS) } }) { Text("Weekdays") }
                    TextButton(onClick = { set { it.copy(scheduleDays = AutomationLogic.EVERY_DAY) } }) { Text("Every day") }
                    TextButton(onClick = { set { it.copy(scheduleDays = 0) } }) { Text("Once") }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                Text("Play", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ScheduleSource.entries.forEach { src ->
                        if (src == ScheduleSource.PLAYLIST && playlists.isEmpty()) return@forEach
                        FilterChip(s.scheduleSource == src, {
                            set {
                                val pl = if (src == ScheduleSource.PLAYLIST && playlists.none { p -> p.id == it.schedulePlaylistId }) playlists.first().id else it.schedulePlaylistId
                                it.copy(scheduleSource = src, schedulePlaylistId = pl)
                            }
                        }, label = { Text(src.label) }, shape = RoundedCornerShape(12.dp))
                    }
                }
                if (s.scheduleSource == ScheduleSource.PLAYLIST && playlists.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("Which playlist", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        playlists.forEach { p ->
                            FilterChip(s.schedulePlaylistId == p.id, { set { it.copy(schedulePlaylistId = p.id) } }, label = { Text(p.name) }, shape = RoundedCornerShape(12.dp))
                        }
                    }
                }
            }
        }
        item { Toggle(Ion.volume, "Gentle start", "Start quietly and rise to full volume over 30 seconds", s.scheduleGentle) { v -> set { it.copy(scheduleGentle = v) } } }

        item { Group("Stop playback") }
        item { Line(Ion.moon, "Sleep timer", "Stop after a set time, with a gentle fade out") { actions.sleepOpen = true } }
        item {
            Toggle(Ion.stopCircle, "Stop after this song", "Pause when the current song ends", afterSong) { v -> app.player.setStopAfterCurrent(v) }
        }
        item {
            Toggle(Ion.list, "Stop after the queue", "Pause when the last song in the queue ends", afterQueue) { v -> app.player.setStopAfterQueue(v) }
        }

        item { Group("Headphones and Bluetooth") }
        item {
            Toggle(Ion.headset, "Pause when disconnected", "Pause when headphones are unplugged or Bluetooth audio drops", s.pauseOnDisconnect) { v -> set { it.copy(pauseOnDisconnect = v) } }
        }
        item {
            Toggle(Ion.bluetooth, "Play when connected",
                "Start playing when headphones or Bluetooth audio connect. Works while SONARA is open or its notification is showing.",
                s.resumeOnConnect) { v -> set { it.copy(resumeOnConnect = v) } }
        }

        item { Group("Shortcuts") }
        item {
            Text(
                "Long-press the SONARA icon on your home screen for Shuffle all, Favorites, Resume and Search. You can also put one on the home screen by itself.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }
        val shortcuts = listOf(
            Triple("shuffle_all", "Shuffle all", MainActivity.ACTION_SHUFFLE_ALL) to R.drawable.shortcut_shuffle,
            Triple("favorites", "Favorites", MainActivity.ACTION_FAVORITES) to R.drawable.shortcut_favorites,
            Triple("resume", "Resume", MainActivity.ACTION_RESUME) to R.drawable.shortcut_resume,
        )
        shortcuts.forEach { (t, icon) ->
            item {
                Line(Ion.phone, "Add \"${t.second}\" to home screen", "A one-tap button that starts it") {
                    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
                        actions.toast("Your home screen app doesn't support this")
                        return@Line
                    }
                    val info = ShortcutInfoCompat.Builder(context, "pin_${t.first}")
                        .setShortLabel(t.second)
                        .setIcon(IconCompat.createWithResource(context, icon))
                        .setIntent(Intent(context, MainActivity::class.java).setAction(t.third))
                        .build()
                    runCatching { ShortcutManagerCompat.requestPinShortcut(context, info, null) }
                        .onFailure { actions.toast("Couldn't add the shortcut") }
                }
            }
        }
    }

    if (pickTime) {
        var typing by remember { mutableStateOf(false) }
        val state = rememberTimePickerState(s.scheduleMinute / 60, s.scheduleMinute % 60, is24Hour = android.text.format.DateFormat.is24HourFormat(context))
        AlertDialog(
            onDismissRequest = { pickTime = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Start time", Modifier.weight(1f))
                    IconButton(onClick = { typing = !typing }) {
                        Ic(if (typing) Ion.time else Ion.pencil, if (typing) "Use the clock" else "Type the time")
                    }
                }
            },
            text = { if (typing) TimeInput(state) else TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    val m = state.hour * 60 + state.minute
                    set { it.copy(scheduleMinute = m, scheduleEnabled = true) }
                    pickTime = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { pickTime = false }) { Text("Cancel") } },
        )
    }
}
