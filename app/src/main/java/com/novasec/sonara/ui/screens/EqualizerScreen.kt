@file:OptIn(ExperimentalLayoutApi::class)

package com.novasec.sonara.ui.screens

import com.novasec.sonara.ui.components.bottomSpace
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novasec.sonara.container
import com.novasec.sonara.data.EqSettings
import com.novasec.sonara.playback.PlayerExtras
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.ScreenTitle
import com.novasec.sonara.util.EqLogic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun EqualizerScreen(onBack: () -> Unit) {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val stored by app.eq.eq.collectAsStateWithLifecycle()
    val support by PlayerExtras.effects.collectAsStateWithLifecycle()

    // Edited locally for smooth dragging, saved shortly after the finger stops.
    var draft by remember { mutableStateOf<EqSettings?>(null) }
    val s = draft ?: stored
    LaunchedEffect(draft) {
        val d = draft ?: return@LaunchedEffect
        delay(150)
        app.eq.update { d.copy(customPresets = it.customPresets) }
    }
    fun edit(block: (EqSettings) -> EqSettings) { draft = block(s) }
    fun save(block: (EqSettings) -> EqSettings) { draft = null; app.scope.launch { app.eq.update(block) } }

    var naming by remember { mutableStateOf(false) }
    val selected = s.allPresets.firstOrNull { it.id == s.presetId }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomSpace(40.dp)) {
        item { ScreenTitle("Equalizer", Modifier.statusBarsPadding(), onBack = onBack) }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { edit { it.copy(enabled = !it.enabled) } }
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ic(Ion.options, null, size = 22.dp, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (s.enabled) "Equalizer on" else "Equalizer off", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (s.enabled) "Shaping SONARA's sound with ${selected?.name ?: "your own curve"}" else "Turn on to shape SONARA's sound",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(s.enabled, { v -> edit { it.copy(enabled = v) } })
            }
        }
        if (support.attached && !support.equalizer) item {
            Note("This phone doesn't let apps use its equalizer, so the band sliders have no effect here.")
        }

        item {
            CurvePreview(s.gainsDb, s.enabled, Modifier.fillMaxWidth().height(120.dp).padding(horizontal = 20.dp, vertical = 12.dp))
        }

        item {
            Text("Presets", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 20.dp, top = 4.dp, bottom = 8.dp))
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                s.allPresets.forEach { p ->
                    FilterChip(
                        selected = p.id == s.presetId,
                        onClick = { edit { it.copy(presetId = p.id, gainsDb = p.gainsDb, enabled = true) } },
                        label = { Text(p.name) },
                        shape = RoundedCornerShape(12.dp),
                    )
                }
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { naming = true }) { Ic(Ion.save, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("Save curve") }
                if (selected?.custom == true) {
                    OutlinedButton(onClick = {
                        val gone = selected
                        save { it.copy(customPresets = it.customPresets.filterNot { c -> c.id == gone.id }, presetId = "manual") }
                        actions.toast("Deleted ${gone.name}")
                    }) { Ic(Ion.trash, null, size = 18.dp); Spacer(Modifier.width(6.dp)); Text("Delete") }
                }
                TextButton(onClick = { edit { it.copy(presetId = "flat", gainsDb = EqLogic.BUILT_IN.first().gainsDb, bassBoost = 0, virtualizer = 0, loudness = 0) } }) { Text("Reset") }
            }
        }

        item { Text("Bands", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 20.dp, top = 12.dp)) }
        EqLogic.REF_HZ.forEachIndexed { i, hz ->
            item(key = "band$hz") {
                val db = s.gainsDb[i]
                LabeledSlider(
                    label = "${EqLogic.formatHz(hz)}Hz",
                    value = db,
                    valueText = (if (db > 0) "+" else "") + "${(db * 2).roundToInt() / 2f} dB",
                    range = -EqLogic.MAX_DB..EqLogic.MAX_DB,
                    description = "${EqLogic.formatHz(hz)} hertz band",
                ) { v -> edit { it.copy(gainsDb = it.gainsDb.toMutableList().also { g -> g[i] = (v * 2).roundToInt() / 2f }, presetId = "manual") } }
            }
        }

        item { Text("Effects", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 20.dp, top = 16.dp)) }
        item {
            EffectSlider("Bass boost", s.bassBoost, available = !support.attached || support.bassBoost) { v -> edit { it.copy(bassBoost = v) } }
            EffectSlider("Surround", s.virtualizer, available = !support.attached || support.virtualizer, hint = "Works best with headphones") { v -> edit { it.copy(virtualizer = v) } }
            EffectSlider("Loudness", s.loudness, available = !support.attached || support.loudness, hint = "Lifts quiet songs, up to +8 dB") { v -> edit { it.copy(loudness = v) } }
        }
        item { Note("Effects change SONARA's sound only, never other apps. If your phone has its own sound settings (like Dolby), they still apply on top.") }
    }

    if (naming) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Save this curve") },
            text = { OutlinedTextField(name, { name = it.take(30) }, singleLine = true, placeholder = { Text("Name, e.g. Car") }) },
            confirmButton = {
                TextButton(enabled = EqLogic.cleanName(name).isNotEmpty(), onClick = {
                    naming = false
                    val clean = EqLogic.cleanName(name)
                    val gains = s.gainsDb
                    save { cur ->
                        val p = EqLogic.Preset("custom:$clean", clean, gains, custom = true)
                        cur.copy(
                            gainsDb = gains, enabled = s.enabled, bassBoost = s.bassBoost, virtualizer = s.virtualizer, loudness = s.loudness,
                            customPresets = cur.customPresets.filterNot { it.id == p.id } + p, presetId = p.id,
                        )
                    }
                    actions.toast("Saved $clean")
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
}

@Composable
private fun LabeledSlider(label: String, value: Float, valueText: String, range: ClosedFloatingPointRange<Float>, description: String, onChange: (Float) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 2.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value, onChange, valueRange = range, modifier = Modifier.semantics { contentDescription = description })
    }
}

@Composable
private fun EffectSlider(label: String, value: Int, available: Boolean, hint: String? = null, onChange: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(if (available) "${value / 10}%" else "Not on this phone", style = MaterialTheme.typography.bodyMedium,
                color = if (available) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(value.toFloat(), { onChange(it.roundToInt()) }, valueRange = 0f..1000f, enabled = available,
            modifier = Modifier.semantics { contentDescription = label })
    }
}

@Composable
private fun CurvePreview(gains: List<Float>, enabled: Boolean, modifier: Modifier) {
    val line = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val mid = size.height / 2
        drawLine(grid, Offset(0f, mid), Offset(size.width, mid), strokeWidth = 2f)
        // Sample the interpolated curve across the audible range for a smooth line.
        val hz = (0..48).map { (20.0 * Math.pow(1000.0, it / 48.0)).toInt() }
        val ys = EqLogic.gainsForBands(gains, hz)
        val path = Path()
        ys.forEachIndexed { i, db ->
            val x = size.width * i / (ys.size - 1)
            val y = mid - (db / EqLogic.MAX_DB) * (size.height / 2 - 6f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, line, style = Stroke(width = 6f))
    }
}
