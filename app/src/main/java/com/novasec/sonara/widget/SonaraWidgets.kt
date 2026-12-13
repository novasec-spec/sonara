package com.novasec.sonara.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.novasec.sonara.R
import com.novasec.sonara.container
import com.novasec.sonara.hasAudioPermission
import com.novasec.sonara.ui.MainActivity
import com.novasec.sonara.util.Format
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What a widget shows. Saved so the widget keeps the last song after the player service stops. */
data class WidgetInfo(
    val songId: Long = -1L,
    val title: String? = null,
    val artist: String? = null,
    val playing: Boolean = false,
    val hasQueue: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
)

/** One row of the recently played widget. */
data class RecentRow(val songId: Long, val title: String, val artist: String)

/**
 * SONARA's home screen widgets: player bar (4x1), now playing square (2x2), compact (2x1),
 * buttons only, large artwork (4x3), recently played (4x2) and a favorites button (1x1).
 */
object SonaraWidgets {
    private const val PREFS = "sonara_widget"

    @Volatile private var art: Pair<Long, Bitmap?> = -1L to null
    @Volatile private var artLarge: Pair<Long, Bitmap?> = -1L to null

    /** Player widgets and the layout each one uses. */
    private val PLAYER = listOf(
        BarWidget::class.java to R.layout.widget_bar,
        SquareWidget::class.java to R.layout.widget_square,
        CompactWidget::class.java to R.layout.widget_compact,
        MinimalWidget::class.java to R.layout.widget_minimal,
        LargeWidget::class.java to R.layout.widget_large,
    )

    /** Every widget, for the Widgets screen and "are any on the home screen". */
    val ALL: List<Class<out AppWidgetProvider>> = PLAYER.map { it.first } + listOf(RecentWidget::class.java, FavoritesWidget::class.java)

    /**
     * Whether music is playing right now, kept in memory only: if the app's process has gone, nothing is playing,
     * so a widget that's placed or redrawn then shows Play, and one placed while music plays shows Pause.
     */
    @Volatile private var livePlaying = false

    fun save(context: Context, info: WidgetInfo) {
        livePlaying = info.playing
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("id", info.songId)
            .putString("title", info.title)
            .putString("artist", info.artist)
            .putBoolean("queue", info.hasQueue)
            .putLong("pos", info.positionMs)
            .putLong("dur", info.durationMs)
            .apply()
    }

    fun load(context: Context): WidgetInfo {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return WidgetInfo(
            songId = p.getLong("id", -1L),
            title = p.getString("title", null),
            artist = p.getString("artist", null),
            playing = livePlaying,
            hasQueue = p.getBoolean("queue", false),
            positionMs = p.getLong("pos", 0L),
            durationMs = p.getLong("dur", 0L),
        )
    }

    /** Called when the player service shuts down. */
    fun markStopped() { livePlaying = false }

    fun setArt(songId: Long, bitmap: Bitmap?) { art = songId to bitmap }
    fun setLargeArt(songId: Long, bitmap: Bitmap?) { artLarge = songId to bitmap }
    fun artFor(songId: Long): Bitmap? = art.takeIf { it.first == songId && songId >= 0 }?.second
    private fun largeArtFor(songId: Long): Bitmap? = artLarge.takeIf { it.first == songId && songId >= 0 }?.second ?: artFor(songId)

    private fun ids(context: Context, cls: Class<*>): IntArray =
        AppWidgetManager.getInstance(context)?.getAppWidgetIds(ComponentName(context, cls)) ?: IntArray(0)

    fun count(context: Context, cls: Class<*>): Int = runCatching { ids(context, cls).size }.getOrDefault(0)

    fun hasWidgets(context: Context): Boolean = ALL.any { count(context, it) > 0 }
    fun hasLarge(context: Context): Boolean = count(context, LargeWidget::class.java) > 0

    /** Redraws every SONARA player widget on the home screen. */
    fun update(context: Context, info: WidgetInfo) {
        val mgr = AppWidgetManager.getInstance(context) ?: return
        for ((cls, layout) in PLAYER) {
            val ids = ids(context, cls)
            if (ids.isEmpty()) continue
            runCatching { mgr.updateAppWidget(ids, views(context, layout, info)) }
        }
    }

    fun layoutFor(cls: Class<*>): Int = PLAYER.firstOrNull { it.first == cls }?.second ?: R.layout.widget_bar

    fun views(context: Context, layout: Int, info: WidgetInfo): RemoteViews {
        val v = RemoteViews(context.packageName, layout)
        val title = info.title?.takeIf { it.isNotBlank() }
        val open = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_PLAYER, title != null)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val openApp = PendingIntent.getActivity(context, 40, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        if (layout != R.layout.widget_minimal) {
            v.setTextViewText(R.id.widget_title, title ?: context.getString(R.string.widget_idle_title))
            v.setTextViewText(
                R.id.widget_artist,
                when {
                    title != null -> info.artist.orEmpty()
                    layout == R.layout.widget_compact -> context.getString(R.string.widget_compact_idle)
                    else -> context.getString(R.string.widget_idle_subtitle)
                },
            )
        }
        if (layout == R.layout.widget_bar || layout == R.layout.widget_square || layout == R.layout.widget_large) {
            val bmp = if (layout == R.layout.widget_large) largeArtFor(info.songId) else artFor(info.songId)
            if (bmp != null) v.setImageViewBitmap(R.id.widget_art, bmp)
            else v.setImageViewResource(R.id.widget_art, R.drawable.ion_musical_notes)
        }
        if (layout == R.layout.widget_large) {
            val dur = info.durationMs.coerceAtLeast(0)
            val pos = info.positionMs.coerceIn(0, if (dur > 0) dur else Long.MAX_VALUE)
            // The chronometer counts by itself while playing, so the time moves between updates.
            v.setChronometer(R.id.widget_elapsed, SystemClock.elapsedRealtime() - pos, null, info.playing && title != null)
            v.setViewVisibility(R.id.widget_elapsed, if (title != null) View.VISIBLE else View.INVISIBLE)
            v.setTextViewText(R.id.widget_total, if (dur > 0 && title != null) Format.duration(dur) else "")
            v.setProgressBar(R.id.widget_progress, 1000, if (dur > 0) (pos * 1000 / dur).toInt() else 0, false)
        }
        v.setImageViewResource(R.id.widget_play, if (info.playing) R.drawable.ion_pause else R.drawable.ion_play)
        v.setContentDescription(
            R.id.widget_play,
            context.getString(if (info.playing) R.string.widget_pause else R.string.widget_play),
        )
        // With nothing to resume yet, play opens the app so the listener can pick something.
        v.setOnClickPendingIntent(
            R.id.widget_play,
            if (title == null && !info.hasQueue) openApp else WidgetActionReceiver.intent(context, WidgetActionReceiver.ACTION_TOGGLE),
        )
        v.setOnClickPendingIntent(R.id.widget_next, WidgetActionReceiver.intent(context, WidgetActionReceiver.ACTION_NEXT))
        if (layout != R.layout.widget_compact) {
            v.setOnClickPendingIntent(R.id.widget_prev, WidgetActionReceiver.intent(context, WidgetActionReceiver.ACTION_PREVIOUS))
        }
        v.setOnClickPendingIntent(R.id.widget_root, openApp)
        return v
    }

    // ---- Recently played ----

    private val ROW_IDS = listOf(
        Triple(R.id.recent_row_0, R.id.recent_title_0, R.id.recent_artist_0),
        Triple(R.id.recent_row_1, R.id.recent_title_1, R.id.recent_artist_1),
        Triple(R.id.recent_row_2, R.id.recent_title_2, R.id.recent_artist_2),
        Triple(R.id.recent_row_3, R.id.recent_title_3, R.id.recent_artist_3),
    )

    fun recentViews(context: Context, rows: List<RecentRow>): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_recent)
        v.setViewVisibility(R.id.recent_empty, if (rows.isEmpty()) View.VISIBLE else View.GONE)
        ROW_IDS.forEachIndexed { i, (row, title, artist) ->
            val r = rows.getOrNull(i)
            if (r == null) {
                v.setViewVisibility(row, if (rows.isEmpty()) View.GONE else View.INVISIBLE)
            } else {
                v.setViewVisibility(row, View.VISIBLE)
                v.setTextViewText(title, r.title)
                v.setTextViewText(artist, r.artist)
                v.setContentDescription(row, "Play ${r.title}")
                v.setOnClickPendingIntent(row, WidgetActionReceiver.songIntent(context, r.songId, i))
            }
        }
        val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        v.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, 44, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        return v
    }

    /** Reads the last four songs played and redraws the recently played widgets. */
    suspend fun updateRecent(context: Context) {
        val ids = ids(context, RecentWidget::class.java)
        if (ids.isEmpty()) return
        val rows = loadRecent(context)
        runCatching { AppWidgetManager.getInstance(context).updateAppWidget(ids, recentViews(context, rows)) }
    }

    private suspend fun loadRecent(context: Context): List<RecentRow> {
        if (!hasAudioPermission(context)) return emptyList()
        val c = context.applicationContext.container
        val lib = withTimeoutOrNull(8_000) { c.library.ensureLoaded() } ?: return emptyList()
        return c.db.stats().recent(12).first()
            .mapNotNull { r -> lib.song(r.songId)?.let { RecentRow(it.id, it.title, it.artist) } }
            .distinctBy { it.songId }
            .take(4)
    }

    fun favoritesViews(context: Context): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget_favorites)
        v.setOnClickPendingIntent(R.id.widget_root, WidgetActionReceiver.intent(context, WidgetActionReceiver.ACTION_PLAY_FAVORITES))
        return v
    }
}

abstract class BaseWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val info = SonaraWidgets.load(context)
        runCatching { manager.updateAppWidget(ids, SonaraWidgets.views(context, SonaraWidgets.layoutFor(javaClass), info)) }
    }
}

class BarWidget : BaseWidget()
class SquareWidget : BaseWidget()
class CompactWidget : BaseWidget()
class MinimalWidget : BaseWidget()
class LargeWidget : BaseWidget()

class RecentWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                SonaraWidgets.updateRecent(context)
            } finally {
                pending.finish()
            }
        }
    }
}

class FavoritesWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        runCatching { manager.updateAppWidget(ids, SonaraWidgets.favoritesViews(context)) }
    }
}
