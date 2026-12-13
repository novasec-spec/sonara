package com.novasec.sonara.online

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * The free, legal sources SONARA can browse when the listener turns Discover on.
 * Everything here is plain Kotlin and org.json, so it is unit tested on the JVM.
 */
enum class OnlineSource(val code: String, val label: String, val site: String) {
    AUDIUS("audius", "Audius", "https://audius.co"),
    ARCHIVE("archive", "Internet Archive", "https://archive.org"),
    RADIO("radio", "Radio Browser", "https://www.radio-browser.info"),
    ;

    companion object {
        fun of(code: String): OnlineSource? = entries.firstOrNull { it.code == code }
    }
}

/** One playable thing from an online source: a track or a live radio station. */
data class OnlineTrack(
    val source: OnlineSource,
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String? = null,
    val durationMs: Long = 0,
    val genre: String? = null,
    val streamUrl: String,
    /** Set only where the source itself allows a download of this track. */
    val downloadUrl: String? = null,
    val downloadName: String? = null,
    /** A licence link or name to show next to the track, when the source gives one. */
    val license: String? = null,
    val pageUrl: String? = null,
    val isLive: Boolean = false,
    val hls: Boolean = false,
) {
    val key: String get() = OnlineLogic.key(source, id)
    val canDownload: Boolean get() = downloadUrl != null
}

/** An Internet Archive item: usually one album or EP released under a Creative Commons licence. */
data class ArchiveItem(
    val id: String,
    val title: String,
    val creator: String,
    val licenseUrl: String?,
    val date: String?,
    val downloads: Long,
) {
    val thumbUrl: String get() = "https://archive.org/services/img/$id"
    val pageUrl: String get() = "https://archive.org/details/$id"
}

/** A tag Radio Browser knows, with how many stations use it. */
data class RadioTag(val name: String, val stations: Int)

object OnlineLogic {
    const val AUDIUS_HOST = "https://api.audius.co"
    const val APP_NAME = "SONARA"
    const val RADIO_HOST = "https://de1.api.radio-browser.info"
    const val KEY_PREFIX = "net:"

    /** Audius genre names exactly as its API spells them. */
    val audiusGenres = listOf(
        "Electronic", "Hip-Hop/Rap", "Pop", "R&B/Soul", "Alternative", "Rock", "Jazz", "Lo-Fi",
        "House", "Techno", "Dubstep", "Drum & Bass", "Ambient", "Afrobeat", "Reggae", "Latin",
        "Acoustic", "Soundtrack", "Classical", "Folk", "Country", "Funk", "Metal", "World",
    )

    fun key(source: OnlineSource, id: String) = "$KEY_PREFIX${source.code}:$id"

    fun isOnlineKey(mediaId: String?) = mediaId?.startsWith(KEY_PREFIX) == true

    /** Splits "net:audius:ZRRBr6" into its source and id. Ids may contain ':' and '/'. */
    fun parseKey(mediaId: String?): Pair<OnlineSource, String>? {
        if (!isOnlineKey(mediaId)) return null
        val rest = mediaId!!.removePrefix(KEY_PREFIX)
        val source = OnlineSource.of(rest.substringBefore(':')) ?: return null
        val id = rest.substringAfter(':', "")
        return if (id.isEmpty()) null else source to id
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    // ---- Audius ----

    fun audiusTrendingUrl(genre: String?, limit: Int = 40) =
        "$AUDIUS_HOST/v1/tracks/trending?app_name=$APP_NAME&time=week&limit=$limit" + (genre?.let { "&genre=${enc(it)}" } ?: "")

    fun audiusSearchUrl(query: String, limit: Int = 40) =
        "$AUDIUS_HOST/v1/tracks/search?app_name=$APP_NAME&limit=$limit&query=${enc(query)}"

    fun audiusStreamUrl(id: String) = "$AUDIUS_HOST/v1/tracks/${enc(id)}/stream?app_name=$APP_NAME"

    fun audiusDownloadUrl(id: String) = "$AUDIUS_HOST/v1/tracks/${enc(id)}/download?app_name=$APP_NAME"

    /**
     * Reads an Audius track list. Tracks the artist has locked (gated) or made unstreamable are
     * left out rather than shown as if they would play. Downloads are offered only where the
     * artist turned them on and didn't gate them.
     */
    fun parseAudiusTracks(json: String): List<OnlineTrack> {
        val data = JSONObject(json).optJSONArray("data") ?: return emptyList()
        val out = ArrayList<OnlineTrack>(data.length())
        for (i in 0 until data.length()) {
            val t = data.optJSONObject(i) ?: continue
            val id = t.optString("id").takeIf { it.isNotBlank() } ?: continue
            if (!t.optBoolean("is_streamable", true)) continue
            if (t.optBoolean("is_stream_gated", false)) continue
            if (t.optBoolean("is_delete", false)) continue
            val user = t.optJSONObject("user")
            val artist = user?.optString("name")?.takeIf { it.isNotBlank() } ?: user?.optString("handle").orEmpty()
            val art = t.optJSONObject("artwork")?.let { a ->
                a.optNonBlank("480x480") ?: a.optNonBlank("1000x1000") ?: a.optNonBlank("150x150")
            }
            val downloadable = t.optBoolean("is_downloadable", false) && !t.optBoolean("is_download_gated", false)
            val title = t.optString("title").ifBlank { "Untitled" }
            val ext = t.optNonBlank("orig_filename")?.substringAfterLast('.', "")?.lowercase()
                ?.takeIf { it in setOf("mp3", "flac", "wav", "m4a", "aac", "ogg", "opus", "aiff") } ?: "mp3"
            out += OnlineTrack(
                source = OnlineSource.AUDIUS,
                id = id,
                title = title,
                artist = artist.ifBlank { "Unknown artist" },
                album = "Audius",
                artworkUrl = art,
                durationMs = t.optLong("duration", 0) * 1000,
                genre = t.optNonBlank("genre"),
                streamUrl = audiusStreamUrl(id),
                downloadUrl = if (downloadable) audiusDownloadUrl(id) else null,
                downloadName = if (downloadable) safeFileName("$artist - $title") + ".$ext" else null,
                license = t.optNonBlank("license"),
                pageUrl = t.optNonBlank("permalink")?.let { "https://audius.co$it" },
            )
        }
        return out
    }

    // ---- Internet Archive ----

    private const val ARCHIVE_BASE_QUERY = "collection:netlabels AND mediatype:audio AND licenseurl:*creativecommons*"

    fun archiveSearchUrl(query: String?, rows: Int = 40): String {
        val q = if (query.isNullOrBlank()) ARCHIVE_BASE_QUERY
        else "$ARCHIVE_BASE_QUERY AND (${archiveTerms(query)})"
        val fields = listOf("identifier", "title", "creator", "licenseurl", "date", "downloads")
        return "https://archive.org/advancedsearch.php?q=${enc(q)}" +
            fields.joinToString("") { "&${enc("fl[]")}=$it" } +
            "&${enc("sort[]")}=${enc("downloads desc")}&rows=$rows&page=1&output=json"
    }

    /** Turns what the listener typed into a safe Archive query over titles, creators and subjects. */
    fun archiveTerms(query: String): String {
        val words = query.split(Regex("\\s+")).map { w -> w.filter { it.isLetterOrDigit() || it == '-' } }.filter { it.isNotEmpty() }.take(6)
        if (words.isEmpty()) return "*"
        val all = words.joinToString(" AND ")
        return "title:($all) OR creator:($all) OR subject:($all)"
    }

    fun parseArchiveSearch(json: String): List<ArchiveItem> {
        val docs = JSONObject(json).optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
        val out = ArrayList<ArchiveItem>(docs.length())
        for (i in 0 until docs.length()) {
            val d = docs.optJSONObject(i) ?: continue
            val id = d.optNonBlank("identifier") ?: continue
            val license = d.firstString("licenseurl")
            if (license == null || !license.contains("creativecommons", ignoreCase = true)) continue
            out += ArchiveItem(
                id = id,
                title = d.firstString("title") ?: id,
                creator = d.firstString("creator") ?: "Unknown artist",
                licenseUrl = license,
                date = d.firstString("date")?.take(10),
                downloads = d.optLong("downloads", 0),
            )
        }
        return out
    }

    fun archiveMetadataUrl(id: String) = "https://archive.org/metadata/${enc(id)}"

    fun archiveFileUrl(id: String, file: String) =
        "https://archive.org/download/${enc(id)}/" + file.split('/').joinToString("/") { enc(it) }

    /**
     * Reads the tracks of an Archive item. Items often hold the same song several times (FLAC,
     * VBR MP3, Ogg); SONARA picks one format per item, preferring MP3 because it plays everywhere
     * and is small enough for phones.
     */
    fun parseArchiveTracks(id: String, json: String): List<OnlineTrack> {
        val root = JSONObject(json)
        val meta = root.optJSONObject("metadata") ?: return emptyList()
        val license = meta.firstString("licenseurl")
        // Only Creative Commons items are offered: their licences allow free listening and copying.
        if (license == null || !license.contains("creativecommons", ignoreCase = true)) return emptyList()
        val files = root.optJSONArray("files") ?: return emptyList()
        val albumTitle = meta.firstString("title") ?: id
        val albumArtist = meta.firstString("creator") ?: "Unknown artist"
        val all = (0 until files.length()).mapNotNull { files.optJSONObject(it) }
        val formats = listOf("VBR MP3", "128Kbps MP3", "64Kbps MP3", "MP3", "Ogg Vorbis", "Flac")
        val format = formats.firstOrNull { f -> all.any { it.optString("format") == f } } ?: return emptyList()
        val chosen = all.filter { it.optString("format") == format }
        val tracks = chosen.mapNotNull { f ->
            val name = f.optNonBlank("name") ?: return@mapNotNull null
            val title = f.optNonBlank("title") ?: name.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ')
                .replace(Regex("^\\d{1,3}[\\s.-]+"), "").trim().ifBlank { name }
            OnlineTrack(
                source = OnlineSource.ARCHIVE,
                id = "$id/$name",
                title = title,
                artist = f.optNonBlank("creator") ?: f.optNonBlank("artist") ?: albumArtist,
                album = f.optNonBlank("album") ?: albumTitle,
                artworkUrl = "https://archive.org/services/img/$id",
                durationMs = parseLength(f.optString("length")),
                genre = meta.firstString("subject")?.split(';', ',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() },
                streamUrl = archiveFileUrl(id, name),
                downloadUrl = archiveFileUrl(id, name),
                downloadName = safeFileName(name.substringAfterLast('/')),
                license = license,
                pageUrl = "https://archive.org/details/$id",
            ) to trackNumber(f.optString("track"))
        }
        return tracks.sortedWith(compareBy<Pair<OnlineTrack, Int>> { if (it.second > 0) it.second else Int.MAX_VALUE }.thenBy { it.first.id })
            .map { it.first }
    }

    /** Archive lengths come as seconds ("245.32") or as clock time ("4:05", "1:02:03"). */
    fun parseLength(s: String?): Long {
        if (s.isNullOrBlank()) return 0
        if (':' in s) {
            val parts = s.split(':').map { it.trim().toDoubleOrNull() ?: return 0 }
            return (parts.fold(0.0) { acc, p -> acc * 60 + p } * 1000).toLong()
        }
        return ((s.trim().toDoubleOrNull() ?: 0.0) * 1000).toLong()
    }

    /** "3/12" or "03" → 3; anything else → 0. */
    fun trackNumber(s: String?): Int = s?.substringBefore('/')?.trim()?.toIntOrNull() ?: 0

    /** A short, readable name for a Creative Commons licence link. */
    fun licenseLabel(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val u = url.lowercase()
        if ("publicdomain/zero" in u) return "CC0"
        if ("publicdomain" in u) return "Public domain"
        val m = Regex("licenses/([a-z-]+)/([0-9.]+)").find(u) ?: return if ("creativecommons" in u) "Creative Commons" else url
        return "CC ${m.groupValues[1].uppercase()} ${m.groupValues[2]}"
    }

    // ---- Radio Browser ----

    private const val RADIO_COMMON = "hidebroken=true&order=clickcount&reverse=true"

    fun radioTopUrl(limit: Int = 50) = "$RADIO_HOST/json/stations/topclick/$limit?hidebroken=true"
    fun radioByCountryUrl(code: String, limit: Int = 50) = "$RADIO_HOST/json/stations/bycountrycodeexact/${enc(code.uppercase())}?limit=$limit&$RADIO_COMMON"
    fun radioByTagUrl(tag: String, limit: Int = 50) = "$RADIO_HOST/json/stations/search?tag=${enc(tag)}&tagExact=false&limit=$limit&$RADIO_COMMON"
    fun radioSearchUrl(name: String, limit: Int = 50) = "$RADIO_HOST/json/stations/search?name=${enc(name)}&limit=$limit&$RADIO_COMMON"
    fun radioClickUrl(uuid: String) = "$RADIO_HOST/json/url/${enc(uuid)}"
    fun radioTagsUrl(limit: Int = 30) = "$RADIO_HOST/json/tags?order=stationcount&reverse=true&limit=$limit&hidebroken=true"

    /** Reads Radio Browser stations, keeping only ones that passed its last check and have a stream. */
    fun parseRadioStations(json: String): List<OnlineTrack> {
        val arr = JSONArray(json)
        val seen = HashSet<String>()
        val out = ArrayList<OnlineTrack>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val uuid = s.optNonBlank("stationuuid") ?: continue
            if (s.has("lastcheckok") && s.optInt("lastcheckok", 1) != 1) continue
            val url = s.optNonBlank("url_resolved") ?: s.optNonBlank("url") ?: continue
            if (!url.startsWith("http")) continue
            val name = s.optString("name").trim().ifBlank { "Radio station" }
            if (!seen.add(name.lowercase() + "|" + url)) continue
            val country = s.optNonBlank("country")
            val codec = s.optNonBlank("codec")?.takeIf { it != "UNKNOWN" }
            val bitrate = s.optInt("bitrate", 0)
            val details = listOfNotNull(country, codec?.let { c -> if (bitrate > 0) "$c $bitrate kbps" else c }).joinToString(" · ")
            out += OnlineTrack(
                source = OnlineSource.RADIO,
                id = uuid,
                title = name,
                artist = details.ifBlank { "Internet radio" },
                album = "Live radio",
                artworkUrl = s.optNonBlank("favicon")?.takeIf { it.startsWith("http") },
                genre = s.optNonBlank("tags")?.split(',')?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() },
                streamUrl = url,
                pageUrl = s.optNonBlank("homepage")?.takeIf { it.startsWith("http") },
                isLive = true,
                hls = s.optInt("hls", 0) == 1 || url.substringBefore('?').endsWith(".m3u8", ignoreCase = true),
            )
        }
        return out
    }

    fun parseRadioTags(json: String): List<RadioTag> {
        val arr = JSONArray(json)
        return (0 until arr.length()).mapNotNull { i ->
            val t = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = t.optNonBlank("name") ?: return@mapNotNull null
            RadioTag(name, t.optInt("stationcount", 0))
        }
    }

    // ---- shared ----

    /** Makes a name safe for a file in the Music folder. */
    fun safeFileName(name: String): String {
        val cleaned = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").replace(Regex("\\s+"), " ").trim().trim('.')
        return cleaned.take(120).ifBlank { "track" }
    }

    private fun JSONObject.optNonBlank(name: String): String? =
        if (isNull(name)) null else optString(name, "").trim().takeIf { it.isNotEmpty() && it != "null" }

    /** Archive fields can be a string or a list of strings; this returns the first value either way. */
    private fun JSONObject.firstString(name: String): String? {
        if (isNull(name)) return null
        return when (val v = opt(name)) {
            is JSONArray -> (0 until v.length()).asSequence().map { v.optString(it).trim() }.firstOrNull { it.isNotEmpty() }
            null -> null
            else -> v.toString().trim().takeIf { it.isNotEmpty() }
        }
    }
}
