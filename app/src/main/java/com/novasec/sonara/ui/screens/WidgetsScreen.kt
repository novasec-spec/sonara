package com.novasec.sonara.ui.screens

import com.novasec.sonara.ui.components.bottomSpace
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.os.Build
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.ScreenTitle
import com.novasec.sonara.widget.BarWidget
import com.novasec.sonara.widget.CompactWidget
import com.novasec.sonara.widget.FavoritesWidget
import com.novasec.sonara.widget.LargeWidget
import com.novasec.sonara.widget.MinimalWidget
import com.novasec.sonara.widget.RecentRow
import com.novasec.sonara.widget.RecentWidget
import com.novasec.sonara.widget.SonaraWidgets
import com.novasec.sonara.widget.SquareWidget

private data class WidgetEntry(
    val cls: Class<out AppWidgetProvider>,
    val name: String,
    val size: String,
    val description: String,
    val previewWidth: Dp,
    val previewHeight: Dp,
)

private val ENTRIES = listOf(
    WidgetEntry(BarWidget::class.java, "Player bar", "4 x 1", "Artwork, song, artist and controls in one row", 320.dp, 72.dp),
    WidgetEntry(SquareWidget::class.java, "Now playing", "2 x 2", "Album art with controls on top", 170.dp, 170.dp),
    WidgetEntry(LargeWidget::class.java, "Large artwork", "4 x 3", "Big album art, elapsed time and controls", 300.dp, 330.dp),
    WidgetEntry(CompactWidget::class.java, "Compact", "2 x 1", "Song name with play and next", 200.dp, 60.dp),
    WidgetEntry(MinimalWidget::class.java, "Buttons", "2 x 1", "Just previous, play and next", 200.dp, 60.dp),
    WidgetEntry(RecentWidget::class.java, "Recently played", "4 x 2", "Your last four songs, one tap to play", 300.dp, 230.dp),
    WidgetEntry(FavoritesWidget::class.java, "Favorites", "1 x 1", "One tap plays your favorites", 80.dp, 80.dp),
)

/** Settings > Widgets: a live preview of each widget and a button to add it to the home screen. */
@Composable
fun WidgetsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val actions = LocalActions.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    val mgr = remember { AppWidgetManager.getInstance(context) }
    val canPin = Build.VERSION.SDK_INT >= 26 && mgr?.isRequestPinAppWidgetSupported == true
    val info = remember(refresh) { SonaraWidgets.load(context) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomSpace(32.dp)) {
        item {
            ScreenTitle("Widgets", Modifier.statusBarsPadding(), onBack = onBack)
            Text(
                if (canPin) "Tap Add and your home screen asks where to put it. You can also long-press the home screen and pick Widgets."
                else "Long-press your home screen, pick Widgets, then find SONARA.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        items(ENTRIES, key = { it.cls.name }) { e ->
            val count = remember(refresh) { SonaraWidgets.count(context, e.cls) }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${e.name} · ${e.size}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            e.description + if (count > 0) " · On your home screen" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (canPin) {
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(onClick = {
                            val ok = runCatching { mgr!!.requestPinAppWidget(ComponentName(context, e.cls), null, null) }.getOrDefault(false)
                            if (!ok) actions.toast("Your home screen didn't accept the request")
                        }) { Text("Add") }
                    }
                }
                Spacer(Modifier.height(10.dp))
                // The real widget, drawn the same way the home screen draws it.
                AndroidView(
                    modifier = Modifier.widthIn(max = e.previewWidth).fillMaxWidth().height(e.previewHeight),
                    factory = { ctx -> FrameLayout(ctx) },
                    update = { frame ->
                        frame.removeAllViews()
                        val rv = when (e.cls) {
                            RecentWidget::class.java -> SonaraWidgets.recentViews(
                                frame.context,
                                listOf(RecentRow(-1, "Your songs", "Show up here"), RecentRow(-2, "As you play", "Newest first")),
                            )
                            FavoritesWidget::class.java -> SonaraWidgets.favoritesViews(frame.context)
                            else -> SonaraWidgets.views(frame.context, SonaraWidgets.layoutFor(e.cls), info)
                        }
                        runCatching { frame.addView(rv.apply(frame.context, frame)) }
                    },
                )
            }
        }
    }
}
