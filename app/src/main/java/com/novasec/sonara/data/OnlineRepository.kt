package com.novasec.sonara.data

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.core.content.ContextCompat
import com.novasec.sonara.BuildConfig
import com.novasec.sonara.online.ArchiveItem
import com.novasec.sonara.online.OnlineLogic
import com.novasec.sonara.online.OnlineSource
import com.novasec.sonara.online.OnlineTrack
import com.novasec.sonara.online.RadioTag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/** Why an online request didn't give results, in words the listener can act on. */
class OnlineException(message: String) : IOException(message)

/**
 * Talks to Audius, the Internet Archive and Radio Browser. Every call checks first that the
 * listener turned Discover on, so SONARA makes no network requests for music while it is off.
 * Nothing about the listener or their library is sent: only the search words and the page asked for.
 */
class OnlineRepository(
    private val context: Context,
    private val settings: SettingsRepository,
    private val library: LibraryRepository,
    private val scope: CoroutineScope,
) {
    private val userAgent = "SONARA/${BuildConfig.VERSION_NAME} (Android music player)"
    private val cache = ConcurrentHashMap<String, Pair<Long, String>>()
    private val cacheMs = 10 * 60_000L

    /** Tracks remembered by key, so the player can show details and offer downloads for what is playing. */
    private val known = ConcurrentHashMap<String, OnlineTrack>()

    fun remember(tracks: List<OnlineTrack>) = tracks.forEach { known[it.key] = it }
    fun track(key: String?): OnlineTrack? = key?.let { known[it] }

    /** Download ids SONARA started, and where each file will land. */
    private val pending = ConcurrentHashMap<Long, String>()
    private val _downloading = MutableStateFlow<Set<String>>(emptySet())
    val downloading: StateFlow<Set<String>> = _downloading.asStateFlow()
    private val pendingKeys = ConcurrentHashMap<Long, String>()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
            val path = pending.remove(id) ?: return
            pendingKeys.remove(id)?.let { k -> _downloading.value = _downloading.value - k }
            scope.launch { finishDownload(id, path) }
        }
    }

    init {
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), ContextCompat.RECEIVER_EXPORTED,
        )
    }

    fun isConnected(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private suspend fun get(url: String, source: OnlineSource, useCache: Boolean = true): String {
        if (!settings.current().onlineEnabled) throw OnlineException("Discover is off. Turn it on to browse online music.")
        if (useCache) cache[url]?.let { (at, body) -> if (System.currentTimeMillis() - at < cacheMs) return body }
        if (!isConnected()) throw OnlineException("You're offline. Your own music still plays.")
        return withContext(Dispatchers.IO) {
            var lastError: Exception? = null
            repeat(2) { attempt ->
                val c = URL(url).openConnection() as HttpURLConnection
                try {
                    c.connectTimeout = 10_000
                    c.readTimeout = 15_000
                    c.instanceFollowRedirects = true
                    c.setRequestProperty("User-Agent", userAgent)
                    c.setRequestProperty("Accept", "application/json")
                    val code = c.responseCode
                    if (code == 200) {
                        val body = c.inputStream.bufferedReader().use { it.readText() }
                        cache[url] = System.currentTimeMillis() to body
                        return@withContext body
                    }
                    lastError = OnlineException("${source.label} answered with an error ($code). Try again in a moment.")
                    if (code in 400..499 && code != 429) throw lastError!!
                } catch (e: OnlineException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "${source.label} request failed", e)
                    lastError = OnlineException("Couldn't reach ${source.label}. Check your connection and try again.")
                } finally {
                    c.disconnect()
                }
                if (attempt == 0) delay(700)
            }
            throw lastError ?: OnlineException("Couldn't reach ${source.label}.")
        }
    }

    private suspend fun <T> parse(source: OnlineSource, block: () -> T): T = withContext(Dispatchers.Default) {
        try {
            block()
        } catch (e: Exception) {
            Log.w(TAG, "Unexpected answer from ${source.label}", e)
            throw OnlineException("${source.label} sent an answer SONARA couldn't read.")
        }
    }

    private suspend fun tracks(url: String, source: OnlineSource, parser: (String) -> List<OnlineTrack>): List<OnlineTrack> {
        val body = get(url, source)
        return parse(source) { parser(body) }.also { remember(it) }
    }

    suspend fun audiusTrending(genre: String?) =
        tracks(OnlineLogic.audiusTrendingUrl(genre), OnlineSource.AUDIUS, OnlineLogic::parseAudiusTracks)

    suspend fun audiusSearch(query: String) =
        tracks(OnlineLogic.audiusSearchUrl(query), OnlineSource.AUDIUS, OnlineLogic::parseAudiusTracks)

    suspend fun archiveSearch(query: String?): List<ArchiveItem> {
        val body = get(OnlineLogic.archiveSearchUrl(query), OnlineSource.ARCHIVE)
        return parse(OnlineSource.ARCHIVE) { OnlineLogic.parseArchiveSearch(body) }
    }

    suspend fun archiveTracks(id: String) =
        tracks(OnlineLogic.archiveMetadataUrl(id), OnlineSource.ARCHIVE) { OnlineLogic.parseArchiveTracks(id, it) }

    suspend fun radioTop() = tracks(OnlineLogic.radioTopUrl(), OnlineSource.RADIO, OnlineLogic::parseRadioStations)
    suspend fun radioCountry(code: String) = tracks(OnlineLogic.radioByCountryUrl(code), OnlineSource.RADIO, OnlineLogic::parseRadioStations)
    suspend fun radioTag(tag: String) = tracks(OnlineLogic.radioByTagUrl(tag), OnlineSource.RADIO, OnlineLogic::parseRadioStations)
    suspend fun radioSearch(name: String) = tracks(OnlineLogic.radioSearchUrl(name), OnlineSource.RADIO, OnlineLogic::parseRadioStations)

    suspend fun radioTags(): List<RadioTag> {
        val body = get(OnlineLogic.radioTagsUrl(), OnlineSource.RADIO)
        return parse(OnlineSource.RADIO) { OnlineLogic.parseRadioTags(body) }
    }

    /** Radio Browser asks apps to report each play, which keeps its popularity lists honest. */
    fun reportRadioPlay(track: OnlineTrack) {
        if (track.source != OnlineSource.RADIO) return
        scope.launch {
            runCatching { get(OnlineLogic.radioClickUrl(track.id), OnlineSource.RADIO, useCache = false) }
        }
    }

    /** Where a finished download lands: Music/SONARA, which the library scans like any other folder. */
    fun downloadTarget(track: OnlineTrack): File {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "SONARA")
        return File(dir, track.downloadName ?: OnlineLogic.safeFileName("${track.artist} - ${track.title}") + ".mp3")
    }

    /**
     * Saves a track into Music/SONARA with Android's download manager. Only tracks whose source
     * allows downloading have a [OnlineTrack.downloadUrl]; anything else is refused here too.
     */
    suspend fun download(track: OnlineTrack): String {
        val url = track.downloadUrl ?: throw OnlineException("${track.source.label} doesn't allow downloading this track.")
        if (!settings.current().onlineEnabled) throw OnlineException("Discover is off.")
        if (!isConnected()) throw OnlineException("You're offline. Try the download again when you're connected.")
        val target = downloadTarget(track)
        if (target.exists()) return "Already in your library: ${target.name}"
        return withContext(Dispatchers.IO) {
            val dm = context.getSystemService(DownloadManager::class.java) ?: throw OnlineException("Downloads aren't available on this phone.")
            val req = DownloadManager.Request(Uri.parse(url))
                .setTitle(track.title)
                .setDescription("${track.artist} · ${track.source.label}")
                .addRequestHeader("User-Agent", userAgent)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_MUSIC, "SONARA/${target.name}")
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) req.allowScanningByMediaScanner()
            val id = dm.enqueue(req)
            pending[id] = target.absolutePath
            pendingKeys[id] = track.key
            _downloading.value = _downloading.value + track.key
            "Downloading “${track.title}” to Music/SONARA"
        }
    }

    private suspend fun finishDownload(id: Long, path: String) {
        val dm = context.getSystemService(DownloadManager::class.java) ?: return
        val ok = withContext(Dispatchers.IO) {
            dm.query(DownloadManager.Query().setFilterById(id))?.use { c ->
                c.moveToFirst() && c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_SUCCESSFUL
            } ?: false
        }
        Log.i(TAG, "Download $id finished: ok=$ok")
        if (!ok) return
        MediaScannerConnection.scanFile(context, arrayOf(path), null) { _, _ ->
            scope.launch { library.refresh() }
        }
    }

    companion object {
        const val TAG = "SonaraOnline"
    }
}
