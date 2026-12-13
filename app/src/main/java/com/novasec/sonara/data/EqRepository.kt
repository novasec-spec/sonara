package com.novasec.sonara.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.novasec.sonara.util.EqLogic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private val Context.eqStore: DataStore<Preferences> by preferencesDataStore(name = "sonara_eq")

/** Sound settings. Strengths run 0..1000, as Android's audio effects expect. */
data class EqSettings(
    val enabled: Boolean = false,
    /** A built-in preset id, "custom:<name>", or "manual" after the sliders were moved. */
    val presetId: String = "flat",
    val gainsDb: List<Float> = List(EqLogic.REF_HZ.size) { 0f },
    val bassBoost: Int = 0,
    val virtualizer: Int = 0,
    val loudness: Int = 0,
    val customPresets: List<EqLogic.Preset> = emptyList(),
) {
    val allPresets: List<EqLogic.Preset> get() = EqLogic.BUILT_IN + customPresets
}

class EqRepository(private val context: Context, scope: CoroutineScope) {
    private object K {
        val enabled = booleanPreferencesKey("enabled")
        val preset = stringPreferencesKey("preset")
        val gains = stringPreferencesKey("gains")
        val bass = intPreferencesKey("bass")
        val virt = intPreferencesKey("virtualizer")
        val loud = intPreferencesKey("loudness")
        val custom = stringPreferencesKey("custom")
    }

    val eq: StateFlow<EqSettings> = context.eqStore.data.map { p ->
        EqSettings(
            enabled = p[K.enabled] ?: false,
            presetId = p[K.preset] ?: "flat",
            gainsDb = EqLogic.clampGains(p[K.gains]?.split(',')?.mapNotNull { it.toFloatOrNull() }.orEmpty()),
            bassBoost = (p[K.bass] ?: 0).coerceIn(0, 1000),
            virtualizer = (p[K.virt] ?: 0).coerceIn(0, 1000),
            loudness = (p[K.loud] ?: 0).coerceIn(0, 1000),
            customPresets = EqLogic.decodeCustom(p[K.custom]),
        )
    }.stateIn(scope, SharingStarted.Eagerly, EqSettings())

    suspend fun update(block: (EqSettings) -> EqSettings) {
        context.eqStore.edit { p ->
            val n = block(eq.value)
            p[K.enabled] = n.enabled
            p[K.preset] = n.presetId
            p[K.gains] = EqLogic.clampGains(n.gainsDb).joinToString(",")
            p[K.bass] = n.bassBoost.coerceIn(0, 1000)
            p[K.virt] = n.virtualizer.coerceIn(0, 1000)
            p[K.loud] = n.loudness.coerceIn(0, 1000)
            p[K.custom] = EqLogic.encodeCustom(n.customPresets)
        }
    }
}
