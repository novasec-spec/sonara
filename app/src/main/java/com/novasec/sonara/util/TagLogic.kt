package com.novasec.sonara.util

/** The fields SONARA can write into a song file. */
enum class TagField(val label: String, val perSong: Boolean) {
    TITLE("Title", perSong = true),
    ARTIST("Artist", perSong = false),
    ALBUM("Album", perSong = false),
    ALBUM_ARTIST("Album artist", perSong = false),
    GENRE("Genre", perSong = false),
    YEAR("Year", perSong = false),
    TRACK("Track number", perSong = true),
}

/** Pure helpers for the tag editor, kept apart from Android so they can be unit tested. */
object TagLogic {

    /** The shared value of a field across songs, or null when the songs differ. */
    fun common(values: List<String>): String? {
        val cleaned = values.map { it.trim() }
        return cleaned.distinct().singleOrNull()
    }

    /** Problems with what was typed, keyed by field. Empty means it can be saved. */
    fun validate(values: Map<TagField, String>): Map<TagField, String> {
        val problems = mutableMapOf<TagField, String>()
        values[TagField.YEAR]?.trim()?.takeIf { it.isNotEmpty() }?.let { y ->
            val n = y.toIntOrNull()
            if (n == null || y.length != 4 || n < 1000 || n > 2999) problems[TagField.YEAR] = "Use a four-digit year"
        }
        values[TagField.TRACK]?.trim()?.takeIf { it.isNotEmpty() }?.let { t ->
            val n = t.toIntOrNull()
            if (n == null || n < 1 || n > 999) problems[TagField.TRACK] = "Use a number from 1 to 999"
        }
        values[TagField.TITLE]?.let { if (it.isBlank()) problems[TagField.TITLE] = "A song needs a title" }
        values.forEach { (f, v) -> if (v.length > 250) problems[f] = "Keep it under 250 characters" }
        return problems
    }

    /**
     * What to write. A field is written only when it was edited, so values that differ between
     * songs (and were left alone) stay as they are in each file. A blank edited field is cleared.
     */
    fun changes(original: Map<TagField, String?>, edited: Map<TagField, String>): Map<TagField, String> =
        edited.mapValues { it.value.trim() }.filter { (f, v) ->
            val orig = original[f]
            if (orig == null) v.isNotEmpty() // songs differ: only write when something was typed
            else v != orig.trim()
        }
}
