package com.novasec.sonara.util

import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Equalizer curves are stored on five fixed reference bands, so presets and saved curves work
 * the same on every phone. [gainsForBands] maps them onto whatever bands the phone's
 * equalizer actually has (usually five, sometimes more), interpolating on a log-frequency scale.
 */
object EqLogic {
    /** Reference band centres in Hz. */
    val REF_HZ = listOf(60, 230, 910, 3600, 14000)
    const val MAX_DB = 12f

    data class Preset(val id: String, val name: String, val gainsDb: List<Float>, val custom: Boolean = false)

    val BUILT_IN: List<Preset> = listOf(
        Preset("flat", "Flat", listOf(0f, 0f, 0f, 0f, 0f)),
        Preset("bass", "Bass boost", listOf(6f, 4f, 0f, 0f, 0f)),
        Preset("treble", "Treble boost", listOf(0f, 0f, 0f, 3f, 6f)),
        Preset("vocal", "Vocal", listOf(-2f, 0f, 4f, 3f, 0f)),
        Preset("rock", "Rock", listOf(5f, 3f, -1f, 3f, 5f)),
        Preset("pop", "Pop", listOf(-1f, 2f, 4f, 2f, -1f)),
        Preset("jazz", "Jazz", listOf(3f, 1f, -1f, 2f, 4f)),
        Preset("classical", "Classical", listOf(4f, 2f, -1f, 2f, 4f)),
        Preset("hiphop", "Hip hop", listOf(5f, 3f, 0f, 1f, 2f)),
        Preset("electronic", "Electronic", listOf(5f, 2f, 0f, 2f, 5f)),
        Preset("acoustic", "Acoustic", listOf(3f, 1f, 1f, 2f, 3f)),
        Preset("night", "Late night", listOf(2f, 1f, 1f, -2f, -4f)),
    )

    fun builtIn(id: String): Preset? = BUILT_IN.firstOrNull { it.id == id }

    /** Gains (dB) for the phone's own band centres, interpolated from the five reference gains. */
    fun gainsForBands(refGainsDb: List<Float>, bandCentersHz: List<Int>): List<Float> {
        require(refGainsDb.size == REF_HZ.size)
        val xs = REF_HZ.map { ln(it.toDouble()) }
        return bandCentersHz.map { hz ->
            val x = ln(hz.coerceAtLeast(1).toDouble())
            when {
                x <= xs.first() -> refGainsDb.first()
                x >= xs.last() -> refGainsDb.last()
                else -> {
                    val i = xs.indexOfLast { it <= x }
                    val t = ((x - xs[i]) / (xs[i + 1] - xs[i])).toFloat()
                    refGainsDb[i] + (refGainsDb[i + 1] - refGainsDb[i]) * t
                }
            }
        }
    }

    /** Converts dB to the equalizer's millibel range, clamped to what the phone allows. */
    fun toMillibels(db: Float, minMb: Int, maxMb: Int): Short =
        (db * 100f).roundToInt().coerceIn(minMb, maxMb).toShort()

    fun clampGains(gains: List<Float>): List<Float> =
        REF_HZ.indices.map { i -> (gains.getOrNull(i) ?: 0f).coerceIn(-MAX_DB, MAX_DB) }

    fun formatHz(hz: Int): String = if (hz >= 1000) {
        val k = hz / 1000f
        if (k >= 10 || k == k.toInt().toFloat()) "${k.roundToInt()}k" else "${(k * 10).roundToInt() / 10f}k"
    } else "$hz"

    // Saved curves are kept as text: "name|g1,g2,g3,g4,g5" joined by newlines.
    fun encodeCustom(presets: List<Preset>): String = presets.joinToString("\n") { p ->
        cleanName(p.name) + "|" + clampGains(p.gainsDb).joinToString(",") { ((it * 10).roundToInt() / 10f).toString() }
    }

    fun decodeCustom(text: String?): List<Preset> = text.orEmpty().lines().mapNotNull { line ->
        val cut = line.lastIndexOf('|')
        if (cut <= 0) return@mapNotNull null
        val name = line.substring(0, cut).trim()
        val gains = line.substring(cut + 1).split(',').mapNotNull { it.trim().toFloatOrNull() }
        if (name.isEmpty() || gains.size != REF_HZ.size) null
        else Preset("custom:$name", name, clampGains(gains), custom = true)
    }

    fun cleanName(name: String): String = name.replace("|", " ").replace("\n", " ").trim().take(30)
}
