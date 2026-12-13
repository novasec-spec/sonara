package com.novasec.sonara.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import com.novasec.sonara.R
import com.novasec.sonara.ui.MainActivity

/** What a widget shows. Saved so the widget keeps the last song after the player service stops. */
data class WidgetInfo(
    val songId: Long = -1L,
    val title: String? = null,
    val artist: String? = null,
    val playing: Boolean = false,
    val hasQueue: Boolean = false,
)

/** Two home screen widgets: a 4x1 player bar and a 2x2 album art square. */
object SonaraWidgets {
    private const val PREFS = "sonara_widget"

    @Volatile private var art: Pair<Long, Bitmap?> = -1L to null

    fun save(context: Context, info: WidgetInfo) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("id", info.songId)
            .putString("title", info.title)
            .putString("artist", info.artist)
            .putBoolean("queue", info.hasQueue)
            .apply()
    }

    fun load(context: Context): WidgetInfo {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return WidgetInfo(
            songId = p.getLong("id", -1L),
            title = p.getString("title", null),
            artist = p.getString("artist", null),
            playing = false,
            hasQueue = p.getBoolean("queue", false),
        )
    }

    fun setArt(songId: Long, bitmap: Bitmap?) {
        art = songId to bitmap
    }

    fun artFor(songId: Long): Bitmap? = art.takeIf { it.first == songId && songId >= 0 }?.second

    fun hasWidgets(context: Context): Boolean {
        val mgr = AppWidgetManager.getInstance(context) ?: return false
        return PROVIDERS.any { mgr.getAppWidgetIds(ComponentName(context, it)).isNotEmpty() }
    }

    /** Redraws every SONARA widget on the home screen. */
    fun update(context: Context, info: WidgetInfo) {
        val mgr = AppWidgetManager.getInstance(context) ?: return
        for (cls in PROVIDERS) {
            val ids = mgr.getAppWidgetIds(ComponentName(context, cls))
            if (ids.isEmpty()) continue
            val layout = if (cls == SquareWidget::class.java) R.layout.widget_square else R.layout.widget_bar
            runCatching { mgr.updateAppWidget(ids, views(context, layout, info)) }
        }
    }

    fun views(context: Context, layout: Int, info: WidgetInfo): RemoteViews {
        val v = RemoteViews(context.packageName, layout)
        val title = info.title?.takeIf { it.isNotBlank() }
        v.setTextViewText(R.id.widget_title, title ?: context.getString(R.string.widget_idle_title))
        v.setTextViewText(
            R.id.widget_artist,
            when {
                title != null -> info.artist.orEmpty()
                else -> context.getString(R.string.widget_idle_subtitle)
            },
        )
        val bmp = artFor(info.songId)
        if (bmp != null) v.setImageViewBitmap(R.id.widget_art, bmp)
        else v.setImageViewResource(R.id.widget_art, R.drawable.ion_musical_notes)
        v.setImageViewResource(R.id.widget_play, if (info.playing) R.drawable.ion_pause else R.drawable.ion_play)
        v.setContentDescription(
            R.id.widget_play,
            context.getString(if (info.playing) R.string.widget_pause else R.string.widget_play),
        )
        val open = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_PLAYER, title != null)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val openApp = PendingIntent.getActivity(context, 40, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // With nothing to resume yet, play opens the app so the listener can pick something.
        v.setOnClickPendingIntent(
            R.id.widget_play,
            if (title == null && !info.hasQueue) openApp else WidgetActionReceiver.intent(context, WidgetActionReceiver.ACTION_TOGGLE),
        )
        v.setOnClickPendingIntent(R.id.widget_next, WidgetActionReceiver.intent(context, WidgetActionReceiver.ACTION_NEXT))
        v.setOnClickPendingIntent(R.id.widget_prev, WidgetActionReceiver.intent(context, WidgetActionReceiver.ACTION_PREVIOUS))
        v.setOnClickPendingIntent(R.id.widget_root, openApp)
        return v
    }

    private val PROVIDERS = listOf(BarWidget::class.java, SquareWidget::class.java)
}

abstract class BaseWidget(private val layout: Int) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val info = SonaraWidgets.load(context)
        runCatching { manager.updateAppWidget(ids, SonaraWidgets.views(context, layout, info)) }
    }
}

class BarWidget : BaseWidget(R.layout.widget_bar)

class SquareWidget : BaseWidget(R.layout.widget_square)
