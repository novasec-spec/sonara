package com.novasec.sonara.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.palette.graphics.Palette
import com.novasec.sonara.container
import com.novasec.sonara.data.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Collections

enum class ArtSize(val px: Int) { Small(160), Medium(420), Large(1000) }

/**
 * Loads album art from the files themselves (no network), caches it in memory, and remembers
 * which albums have none so they are not decoded again.
 */
class ArtworkLoader(private val context: Context) {
    private val maxKb = (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()
    private val cache = object : LruCache<String, Bitmap>(maxKb) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }
    private val missing = Collections.synchronizedSet(HashSet<Long>())
    private val gate = Semaphore(3)

    private fun key(song: Song, size: ArtSize) = "${song.albumId}:${song.id.takeIf { size == ArtSize.Large } ?: 0}:${size.name}"

    fun cached(song: Song?, size: ArtSize): Bitmap? = song?.let { cache.get(key(it, size)) }

    fun knownMissing(song: Song) = song.albumId in missing

    /** Forgets pictures for these albums, after their covers were changed. */
    fun invalidate(albumIds: Collection<Long>) {
        val prefixes = albumIds.map { "$it:" }
        cache.snapshot().keys.filter { k -> prefixes.any { k.startsWith(it) } }.forEach { cache.remove(it) }
        missing.removeAll(albumIds.toSet())
    }

    suspend fun load(song: Song, size: ArtSize): Bitmap? {
        cache.get(key(song, size))?.let { return it }
        if (song.albumId in missing && size != ArtSize.Large) return null
        return withContext(Dispatchers.IO) {
            gate.withPermit {
                cache.get(key(song, size)) ?: decode(song, size.px)?.also { cache.put(key(song, size), it) }
                    ?: run { if (size != ArtSize.Large) missing.add(song.albumId); null }
            }
        }
    }

    private fun decode(song: Song, px: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                return context.contentResolver.loadThumbnail(song.uri, Size(px, px), null)
            } catch (_: Exception) { }
        } else {
            try {
                context.contentResolver.openInputStream(song.albumArtUri)?.use { input ->
                    val bytes = input.readBytes()
                    decodeSampled(bytes, px)?.let { return it }
                }
            } catch (_: Exception) { }
        }
        return embedded(song, px)
    }

    private fun embedded(song: Song, px: Int): Bitmap? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, song.uri)
            r.embeddedPicture?.let { decodeSampled(it, px) }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    private fun decodeSampled(bytes: ByteArray, px: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= px && bounds.outHeight / (sample * 2) >= px) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private val failedUrls = Collections.synchronizedSet(HashSet<String>())
    private val netDir by lazy { java.io.File(context.cacheDir, "netart").apply { mkdirs() } }

    fun cachedUrl(url: String?, size: ArtSize): Bitmap? = url?.let { cache.get("url:${size.name}:$it") }

    /**
     * Artwork for online tracks and stations. Downloaded once, kept in the app's cache folder
     * (which Android may clear), and only ever fetched for things the listener chose to browse.
     */
    suspend fun loadUrl(url: String, size: ArtSize): Bitmap? {
        val key = "url:${size.name}:$url"
        cache.get(key)?.let { return it }
        if (url in failedUrls || !url.startsWith("http")) return null
        return withContext(Dispatchers.IO) {
            gate.withPermit {
                cache.get(key)?.let { return@withPermit it }
                val file = java.io.File(netDir, Integer.toHexString(url.hashCode()) + "_" + url.length)
                val bytes = if (file.exists()) runCatching { file.readBytes() }.getOrNull() else null
                    ?: fetch(url)?.also { b -> runCatching { file.writeBytes(b) } }
                val bmp = bytes?.let { decodeSampled(it, size.px) }
                if (bmp == null) failedUrls.add(url) else cache.put(key, bmp)
                bmp
            }
        }
    }

    private fun fetch(url: String): ByteArray? {
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        return try {
            c.connectTimeout = 8000
            c.readTimeout = 10000
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "SONARA/${com.novasec.sonara.BuildConfig.VERSION_NAME} (Android music player)")
            if (c.responseCode != 200) return null
            if ((c.contentLengthLong) > 6_000_000) return null
            c.inputStream.use { it.readBytes() }.takeIf { it.size in 1..6_000_000 }
        } catch (_: Exception) {
            null
        } finally {
            c.disconnect()
        }
    }

    suspend fun paletteUrl(url: String): Palette? {
        val bmp = loadUrl(url, ArtSize.Medium) ?: return null
        return withContext(Dispatchers.Default) { Palette.from(bmp).maximumColorCount(16).generate() }
    }

    suspend fun palette(song: Song): Palette? {
        val bmp = load(song, ArtSize.Medium) ?: return null
        return withContext(Dispatchers.Default) { Palette.from(bmp).maximumColorCount(16).generate() }
    }

    fun clear() {
        cache.evictAll()
        missing.clear()
    }
}

/** A soft, per-album gradient used when a song has no artwork. */
fun placeholderBrush(seed: Long): Brush {
    val hue = ((seed * 47) % 360 + 360) % 360
    val a = Color.hsv(hue.toFloat(), 0.55f, 0.55f)
    val b = Color.hsv(((hue + 50) % 360).toFloat(), 0.6f, 0.32f)
    return Brush.linearGradient(listOf(a, b))
}

@Composable
fun Artwork(
    song: Song?,
    modifier: Modifier = Modifier,
    size: ArtSize = ArtSize.Small,
    shape: Shape = RoundedCornerShape(10.dp),
    /** Artwork address for online tracks and stations, used when there is no [song]. */
    url: String? = null,
) {
    val loader = LocalContext.current.container.artwork
    val netUrl = if (song == null) url else null
    val bitmap by produceState(initialValue = loader.cached(song, size) ?: loader.cachedUrl(netUrl, size), song?.albumId, song?.id, size, netUrl) {
        value = song?.let { loader.load(it, size) } ?: netUrl?.let { loader.loadUrl(it, size) }
    }
    val brush = remember(song?.albumId, netUrl) { placeholderBrush(song?.albumId ?: (netUrl?.hashCode()?.toLong() ?: 7L)) }
    Box(modifier.clip(shape).background(brush), contentAlignment = Alignment.Center) {
        Crossfade(targetState = bitmap, animationSpec = tween(220), label = "art") { bmp ->
            if (bmp != null) {
                Image(bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Ic(Ion.note, null, size = if (size == ArtSize.Small) 18.dp else 48.dp, tint = Color.White.copy(alpha = 0.75f))
                }
            }
        }
    }
}
