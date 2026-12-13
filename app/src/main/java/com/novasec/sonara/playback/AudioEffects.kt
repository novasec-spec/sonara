package com.novasec.sonara.playback

import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.util.Log
import com.novasec.sonara.data.EqSettings
import com.novasec.sonara.util.EqLogic

/** What the phone's audio system offers, so the equalizer screen only shows controls that work. */
data class EffectSupport(
    val attached: Boolean = false,
    val equalizer: Boolean = false,
    val bandCentersHz: List<Int> = emptyList(),
    val bassBoost: Boolean = false,
    val virtualizer: Boolean = false,
    val loudness: Boolean = false,
)

/**
 * Android's built-in audio effects attached to SONARA's own audio session. They only change
 * SONARA's sound, never other apps'. Each effect is optional: some phones lack some of them.
 */
class AudioEffects(sessionId: Int) {
    private val eq: Equalizer? = create("Equalizer") { Equalizer(0, sessionId) }
    private val bass: BassBoost? = create("BassBoost") { BassBoost(0, sessionId) }
    private val virt: Virtualizer? = create("Virtualizer") { Virtualizer(0, sessionId) }
    private val loud: LoudnessEnhancer? = create("LoudnessEnhancer") { LoudnessEnhancer(sessionId) }

    private val levelRange: ShortArray? = runCatching { eq?.bandLevelRange }.getOrNull()

    val support = EffectSupport(
        attached = true,
        equalizer = eq != null && levelRange != null,
        bandCentersHz = runCatching { eq?.let { e -> (0 until e.numberOfBands).map { e.getCenterFreq(it.toShort()) / 1000 } } }.getOrNull().orEmpty(),
        bassBoost = bass != null && runCatching { bass?.strengthSupported == true }.getOrDefault(false),
        virtualizer = virt != null && runCatching { virt?.strengthSupported == true }.getOrDefault(false),
        loudness = loud != null,
    )

    fun apply(s: EqSettings) {
        val on = s.enabled
        eq?.let { e ->
            runCatching {
                val range = levelRange ?: return@runCatching
                val gains = EqLogic.gainsForBands(s.gainsDb, support.bandCentersHz)
                gains.forEachIndexed { i, db -> e.setBandLevel(i.toShort(), EqLogic.toMillibels(db, range[0].toInt(), range[1].toInt())) }
                e.enabled = on
            }.onFailure { Log.w(TAG, "equalizer", it) }
        }
        bass?.let { b ->
            runCatching {
                if (support.bassBoost) b.setStrength(s.bassBoost.toShort())
                b.enabled = on && s.bassBoost > 0
            }.onFailure { Log.w(TAG, "bass boost", it) }
        }
        virt?.let { v ->
            runCatching {
                if (support.virtualizer) v.setStrength(s.virtualizer.toShort())
                v.enabled = on && s.virtualizer > 0
            }.onFailure { Log.w(TAG, "virtualizer", it) }
        }
        loud?.let { l ->
            runCatching {
                // Up to +8 dB, kept modest to avoid clipping.
                l.setTargetGain(s.loudness * 800 / 1000)
                l.enabled = on && s.loudness > 0
            }.onFailure { Log.w(TAG, "loudness", it) }
        }
    }

    fun release() {
        listOf<AudioEffect?>(eq, bass, virt, loud).forEach { runCatching { it?.release() } }
    }

    private fun <T> create(name: String, block: () -> T): T? =
        runCatching(block).onFailure { Log.w(TAG, "$name not available", it) }.getOrNull()

    companion object { private const val TAG = "SonaraEffects" }
}
