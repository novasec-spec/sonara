package com.novasec.sonara.util

import kotlin.random.Random

object ShuffleLogic {
    /**
     * Shuffles [items], then nudges apart neighbours that share a key (artist) where another
     * order is possible, so the same artist rarely plays twice in a row.
     */
    fun <T> smartShuffle(items: List<T>, key: (T) -> String, random: Random = Random.Default): List<T> {
        if (items.size < 3) return items.shuffled(random)
        val out = items.shuffled(random).toMutableList()
        for (i in 1 until out.size) {
            if (key(out[i]) != key(out[i - 1])) continue
            // find a later item with a different key that also fits next to out[i-1]
            var swapWith = -1
            for (j in i + 1 until out.size) {
                if (key(out[j]) != key(out[i - 1])) { swapWith = j; break }
            }
            if (swapWith >= 0) {
                val t = out[i]; out[i] = out[swapWith]; out[swapWith] = t
            }
        }
        return out
    }
}
