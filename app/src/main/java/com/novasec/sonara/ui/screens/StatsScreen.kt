package com.novasec.sonara.ui.screens

import com.novasec.sonara.ui.components.glassCard
import com.novasec.sonara.ui.components.bottomSpace
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novasec.sonara.container
import com.novasec.sonara.ui.components.ArtSize
import com.novasec.sonara.ui.components.Artwork
import com.novasec.sonara.ui.components.EmptyState
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.Routes
import com.novasec.sonara.ui.components.ScreenTitle
import com.novasec.sonara.ui.components.SectionHeader
import com.novasec.sonara.util.Format
import com.novasec.sonara.util.StatsLogic
import com.novasec.sonara.util.TimedListen
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

private enum class Range(val label: String, val days: Int?) { WEEK("7 days", 7), MONTH("30 days", 30), YEAR("This year", 365), ALL("All time", null) }

@Composable
fun StatsScreen(onBack: () -> Unit) {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    var range by rememberSaveable { mutableStateOf(Range.WEEK) }
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    val from = remember(range) {
        when (range) {
            Range.ALL -> 0L
            Range.YEAR -> today.withDayOfYear(1).atStartOfDay(zone).toInstant().toEpochMilli()
            else -> today.minusDays((range.days!! - 1).toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
        }
    }
    val dao = app.db.stats()
    val slices by remember(from) { dao.slices(from) }.collectAsStateWithLifecycle(emptyList())
    val allSlices by remember { dao.slices(0) }.collectAsStateWithLifecycle(emptyList())
    val plays by remember(from) { dao.playCount(from) }.collectAsStateWithLifecycle(0)
    val topSongs by remember(from) { dao.topSongs(from, 10) }.collectAsStateWithLifecycle(emptyList())
    val topArtists by remember(from) { dao.topArtists(from, 10) }.collectAsStateWithLifecycle(emptyList())
    val topAlbums by remember(from) { dao.topAlbums(from, 10) }.collectAsStateWithLifecycle(emptyList())
    val topGenres by remember(from) { dao.topGenres(from, 6) }.collectAsStateWithLifecycle(emptyList())

    val totalMs = remember(slices) { slices.sumOf { it.listenedMs } }
    val days = remember(allSlices) { allSlices.map { StatsLogic.day(it.startedAt, zone) }.toSet() }
    val current = remember(days) { StatsLogic.currentStreak(days, today) }
    val longest = remember(days) { StatsLogic.longestStreak(days) }
    val chartDays = when (range) { Range.WEEK -> 7; Range.MONTH -> 30; else -> 30 }
    val daily = remember(slices, chartDays) { StatsLogic.dailyTotals(slices.map { TimedListen(it.startedAt, it.listenedMs) }, today, chartDays, zone) }
    val activeDays = remember(slices) { slices.map { StatsLogic.day(it.startedAt, zone) }.toSet().size }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = bottomSpace(24.dp)) {
        item {
            ScreenTitle("Your listening", Modifier.statusBarsPadding(), onBack = onBack) {
                TextButton(onClick = { actions.open(Routes.WRAPPED) }) {
                    Ic(Ion.gift, null, size = 18.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Wrapped")
                }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Range.entries) { r -> FilterChip(range == r, { range = r }, label = { Text(r.label) }, shape = RoundedCornerShape(12.dp)) }
            }
        }
        if (allSlices.isEmpty()) {
            item { EmptyState(Ion.stats, "No listening yet", "Play some music and your stats build up here. Everything stays on this phone.") }
            return@LazyColumn
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Listening time", Format.listening(totalMs), Ion.time, Modifier.weight(1f))
                StatTile("Plays", plays.toString(), Ion.playCircle, Modifier.weight(1f))
            }
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Current streak", if (current == 1) "1 day" else "$current days", Ion.flame, Modifier.weight(1f))
                StatTile("Longest streak", if (longest == 1) "1 day" else "$longest days", Ion.trophy, Modifier.weight(1f))
                StatTile("Days listened", activeDays.toString(), Ion.calendar, Modifier.weight(1f))
            }
        }
        item {
            SectionHeader(if (chartDays == 7) "Last 7 days" else "Last 30 days")
            DailyChart(daily, chartDays == 7)
        }
        if (topSongs.isNotEmpty()) {
            item { SectionHeader("Top songs") }
            itemsIndexed(topSongs, key = { _, s -> "ts-${s.songId}" }) { i, s ->
                val song = lib.song(s.songId)
                RankRow(i + 1, song?.title ?: "Song no longer on this phone", "${song?.artist ?: ""}${if (song != null) " · " else ""}${s.plays} plays · ${Format.listening(s.ms)}",
                    art = { Artwork(song, Modifier.size(46.dp), shape = RoundedCornerShape(10.dp)) },
                    onClick = { if (song != null) app.player.play(listOf(song), 0, "Top songs") })
            }
        }
        if (topArtists.isNotEmpty()) {
            item { SectionHeader("Top artists") }
            itemsIndexed(topArtists, key = { _, a -> "ta-${a.name}" }) { i, a ->
                val artist = lib.artists.firstOrNull { it.name == a.name }
                RankRow(i + 1, a.name, "${a.plays} plays · ${Format.listening(a.ms)}",
                    art = { Artwork(artist?.cover, Modifier.size(46.dp), shape = androidx.compose.foundation.shape.CircleShape) },
                    onClick = { if (artist != null) actions.open(Routes.artist(a.name)) })
            }
        }
        if (topAlbums.isNotEmpty()) {
            item { SectionHeader("Top albums") }
            itemsIndexed(topAlbums, key = { _, a -> "tal-${a.albumId}" }) { i, a ->
                val album = lib.albums.firstOrNull { it.id == a.albumId }
                RankRow(i + 1, a.album, "${a.artist} · ${a.plays} plays",
                    art = { Artwork(album?.cover, Modifier.size(46.dp), size = ArtSize.Small, shape = RoundedCornerShape(10.dp)) },
                    onClick = { if (album != null) actions.open(Routes.album(a.albumId)) })
            }
        }
        if (topGenres.isNotEmpty()) {
            item {
                SectionHeader("Top genres")
                val max = topGenres.maxOf { it.ms }.coerceAtLeast(1)
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    topGenres.forEach { g ->
                        Column {
                            Row {
                                Text(g.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Text(Format.listening(g.ms), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.height(4.dp))
                            Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                                Box(Modifier.fillMaxWidth(g.ms.toFloat() / max).height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.primary))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyChart(daily: List<Pair<LocalDate, Long>>, labels: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val max = (daily.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(60_000L)
    Column(Modifier.padding(horizontal = 16.dp).glassCard(RoundedCornerShape(20.dp)).padding(16.dp)) {
        Text("Most in a day: ${Format.listening(daily.maxOfOrNull { it.second } ?: 0)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val n = daily.size.coerceAtLeast(1)
            val gap = if (n > 10) 3.dp.toPx() else 10.dp.toPx()
            val w = (size.width - gap * (n - 1)) / n
            daily.forEachIndexed { i, (_, ms) ->
                val x = i * (w + gap)
                drawRoundRect(track, Offset(x, 0f), Size(w, size.height), CornerRadius(w / 3))
                val h = size.height * (ms.toFloat() / max)
                if (ms > 0) drawRoundRect(color, Offset(x, size.height - h), Size(w, h), CornerRadius(w / 3))
            }
        }
        if (labels) {
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                daily.forEach { (d, _) ->
                    Text(d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun RankRow(rank: Int, title: String, subtitle: String, art: @Composable () -> Unit, onClick: () -> Unit) {
    ListLine(
        title, subtitle,
        art = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$rank", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(28.dp))
                art()
            }
        },
        onClick = onClick, trailing = {},
    )
}
