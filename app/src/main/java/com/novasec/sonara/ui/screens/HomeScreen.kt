@file:OptIn(ExperimentalMaterial3Api::class)

package com.novasec.sonara.ui.screens

import androidx.compose.ui.graphics.Color
import com.novasec.sonara.ui.components.glassEdge
import com.novasec.sonara.ui.components.glassCard
import com.novasec.sonara.ui.components.glassOn
import com.novasec.sonara.ui.components.GlassIcon
import com.novasec.sonara.ui.components.bottomSpace
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novasec.sonara.container
import com.novasec.sonara.data.Song
import com.novasec.sonara.ui.components.AlbumCard
import com.novasec.sonara.ui.components.ArtSize
import com.novasec.sonara.ui.components.ArtistBubble
import com.novasec.sonara.ui.components.Artwork
import com.novasec.sonara.ui.components.EmptyState
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.Routes
import com.novasec.sonara.ui.components.SectionHeader
import com.novasec.sonara.ui.components.SongCard
import com.novasec.sonara.ui.theme.Wordmark
import com.novasec.sonara.util.Format
import com.novasec.sonara.util.StatsLogic
import com.novasec.sonara.util.TimedListen
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random
import kotlinx.coroutines.launch

@Composable
fun HomeScreen() {
    val app = LocalContext.current.container
    val actions = LocalActions.current
    val lib by app.library.library.collectAsStateWithLifecycle()
    val settings by app.settings.settings.collectAsStateWithLifecycle()
    val st by app.player.state.collectAsStateWithLifecycle()
    val recent by app.userData.recentPlays.collectAsStateWithLifecycle()
    val stats by app.userData.songStats.collectAsStateWithLifecycle()
    val favIds by app.userData.favoriteIds.collectAsStateWithLifecycle()
    val playlists by app.userData.playlists.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    val since = remember { today.minusDays(60).atStartOfDay(zone).toInstant().toEpochMilli() }
    val slices by remember { app.db.stats().slices(since) }.collectAsStateWithLifecycle(emptyList())

    val recentSongs = remember(recent, lib) { recent.mapNotNull { lib.song(it.songId) }.take(15) }
    val mostPlayed = remember(stats, lib) {
        stats.values.sortedByDescending { it.plays }.mapNotNull { lib.song(it.songId) }.take(15)
    }
    val recentlyAdded = remember(lib) { lib.songs.sortedByDescending { it.dateAddedSec }.take(15) }
    val favorites = remember(favIds, lib) { favIds.mapNotNull { lib.song(it) } }
    val daySeed = today.toEpochDay()
    val albumsForYou = remember(lib, daySeed) { lib.albums.shuffled(Random(daySeed)).take(10) }
    val rediscover = remember(stats, lib) {
        val cutoff = System.currentTimeMillis() - 21L * 24 * 3600 * 1000
        stats.values.filter { it.plays >= 3 && it.lastAt < cutoff }.sortedByDescending { it.plays }.mapNotNull { lib.song(it.songId) }.take(15)
    }
    val dailyMix = remember(lib, stats, favIds, daySeed) { buildDailyMix(lib.songs, stats.keys, favIds.toSet(), daySeed) }
    val todayMs = remember(slices) { slices.filter { StatsLogic.day(it.startedAt, zone) == today }.sumOf { it.listenedMs } }
    val streak = remember(slices) { StatsLogic.currentStreak(slices.map { StatsLogic.day(it.startedAt, zone) }.toSet(), today) }
    val weekMs = remember(slices) {
        StatsLogic.dailyTotals(slices.map { TimedListen(it.startedAt, it.listenedMs) }, today, 7, zone).sumOf { it.second }
    }

    LazyColumn(Modifier.fillMaxWidth(), contentPadding = bottomSpace(24.dp)) {
        item {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("SONARA", style = Wordmark, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                IconButton(onClick = { actions.open(Routes.STATS) }) { Ic(Ion.stats, "Listening stats") }
                IconButton(onClick = { actions.open(Routes.SETTINGS) }) { Ic(Ion.settings, "Settings") }
            }
            val greet = Format.greeting(LocalTime.now().hour)
            Text(
                if (settings.userName.isBlank()) greet else "$greet, ${settings.userName}",
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
            Text(
                if (lib.songs.isEmpty()) "Your music. Your world. Your sound." else "${Format.songs(lib.songs.size)} · ${lib.albums.size} albums · ${lib.artists.size} artists",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { QuickChip(Ion.shuffle, "Shuffle all") { app.player.shuffleAll(lib.songs, "All songs") } }
                item { QuickChip(Ion.heart, "Favorites") { actions.open(Routes.smart("favorites")) } }
                item { QuickChip(Ion.sparkles, "Recently added") { actions.open(Routes.smart("added")) } }
                item { QuickChip(Ion.time, "History") { actions.open(Routes.smart("recent")) } }
                item { QuickChip(Ion.library, "Library") { actions.open(Routes.LIBRARY) } }
            }
        }
        if (lib.loaded && lib.songs.isEmpty()) {
            item {
                EmptyState(Ion.notesOutline, "No music found yet",
                    "Copy songs to your phone (MP3, FLAC, M4A, OGG, OPUS, WAV), then rescan. Very short clips are skipped; you can change that in Settings.",
                    action = "Rescan library", onAction = { actions.toast("Scanning your music"); app.scope.launch { app.library.refresh() } })
            }
        }
        val current = st.currentId?.let { lib.song(it) }
        if (current != null && !st.isPlaying) {
            item {
                SectionHeader("Continue listening")
                ContinueCard(current) { app.player.toggle() }
            }
        }
        if (settings.showStatsOnHome && slices.isNotEmpty()) {
            item {
                SectionHeader("Your listening", action = "See all", onAction = { actions.open(Routes.STATS) })
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Today", Format.listening(todayMs), Ion.time, Modifier.weight(1f))
                    StatTile("This week", Format.listening(weekMs), Ion.calendar, Modifier.weight(1f))
                    StatTile("Streak", if (streak == 1) "1 day" else "$streak days", Ion.flame, Modifier.weight(1f))
                }
            }
        }
        if (recentSongs.isNotEmpty()) item { SongShelf("Recently played", recentSongs, "Recently played", onMore = { actions.open(Routes.smart("recent")) }) }
        if (dailyMix.isNotEmpty()) {
            item {
                SectionHeader("Daily mix")
                MixCard(dailyMix) { app.player.play(dailyMix, 0, "Daily mix") }
            }
        }
        if (mostPlayed.isNotEmpty()) item { SongShelf("Most played", mostPlayed, "Most played", onMore = { actions.open(Routes.smart("most")) }) }
        if (recentlyAdded.isNotEmpty()) item { SongShelf("Recently added", recentlyAdded, "Recently added", onMore = { actions.open(Routes.smart("added")) }) }
        if (favorites.isNotEmpty()) item { SongShelf("Favorites", favorites.take(15), "Favorites", onMore = { actions.open(Routes.smart("favorites")) }) }
        if (albumsForYou.isNotEmpty()) {
            item {
                SectionHeader("Albums for today", action = "All albums", onAction = { actions.open(Routes.LIBRARY) })
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(albumsForYou, key = { it.id }) { a -> AlbumCard(a, onClick = { actions.open(Routes.album(a.id)) }) }
                }
            }
        }
        if (rediscover.isNotEmpty()) item { SongShelf("Forgotten favorites", rediscover, "Forgotten favorites") }
        if (lib.artists.isNotEmpty()) {
            item {
                val artists = remember(lib, stats) {
                    val playsByArtist = HashMap<String, Int>()
                    stats.values.forEach { s -> lib.song(s.songId)?.let { song -> playsByArtist[song.artist] = (playsByArtist[song.artist] ?: 0) + s.plays } }
                    lib.artists.sortedWith(compareByDescending<com.novasec.sonara.data.Artist> { a -> playsByArtist[a.name] ?: 0 }.thenByDescending { it.songs.size }).take(14)
                }
                SectionHeader("Artists")
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(artists, key = { it.name }) { a -> ArtistBubble(a, onClick = { actions.open(Routes.artist(a.name)) }) }
                }
            }
        }
        if (lib.genres.isNotEmpty()) {
            item {
                SectionHeader("Browse by genre")
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(lib.genres.take(16), key = { it.name }) { g ->
                        Box(
                            Modifier.width(150.dp).height(76.dp).clip(RoundedCornerShape(16.dp))
                                .background(com.novasec.sonara.ui.components.placeholderBrush(g.name.hashCode().toLong()))
                                .clickable { actions.open(Routes.genre(g.name)) }.padding(12.dp),
                        ) {
                            Text(g.name, style = MaterialTheme.typography.titleMedium, color = androidx.compose.ui.graphics.Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(Format.songs(g.songs.size), style = MaterialTheme.typography.labelSmall, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f), modifier = Modifier.align(Alignment.BottomStart))
                        }
                    }
                }
            }
        }
        if (playlists.isNotEmpty()) {
            item {
                SectionHeader("Your playlists")
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(playlists, key = { it.id }) { p ->
                        val cover = p.firstSongId?.let { lib.song(it) }
                        Column(Modifier.width(140.dp).clip(RoundedCornerShape(14.dp)).clickable { actions.open(Routes.playlist(p.id)) }.padding(4.dp)) {
                            Artwork(cover, Modifier.size(132.dp), size = ArtSize.Medium, shape = RoundedCornerShape(14.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(Format.songs(p.count), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/** Songs you haven't played yet, mixed with a few favorites; a new mix each day. */
fun buildDailyMix(songs: List<Song>, played: Set<Long>, favorites: Set<Long>, daySeed: Long): List<Song> {
    if (songs.size < 8) return emptyList()
    val r = Random(daySeed)
    val fresh = songs.filter { it.id !in played }.shuffled(r).take(18)
    val favs = songs.filter { it.id in favorites }.shuffled(r).take(7)
    val mix = (fresh + favs).distinctBy { it.id }.shuffled(r)
    return if (mix.size >= 8) mix else songs.shuffled(r).take(25)
}

@Composable
private fun QuickChip(icon: Int, label: String, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = { Ic(icon, null, size = 16.dp, tint = MaterialTheme.colorScheme.primary) },
        shape = RoundedCornerShape(14.dp),
        modifier = if (glassOn) Modifier.glassCard(RoundedCornerShape(14.dp)) else Modifier,
        colors = AssistChipDefaults.assistChipColors(containerColor = if (glassOn) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer),
        border = null,
    )
}

@Composable
private fun SongShelf(title: String, songs: List<Song>, source: String, onMore: (() -> Unit)? = null) {
    val app = LocalContext.current.container
    SectionHeader(title, action = if (onMore != null) "See all" else null, onAction = onMore)
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(songs.size) { i ->
            val s = songs[i]
            SongCard(s, onClick = { app.player.play(songs, i, source) })
        }
    }
}

@Composable
private fun ContinueCard(song: Song, onPlay: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .then(
                if (glassOn) Modifier.glassCard(RoundedCornerShape(20.dp), accent = MaterialTheme.colorScheme.primary, accentAmount = 0.22f)
                else Modifier.background(Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f), MaterialTheme.colorScheme.surfaceContainer))),
            )
            .clickable(onClick = onPlay).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(song, Modifier.size(64.dp), size = ArtSize.Medium, shape = RoundedCornerShape(14.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
            Ic(Ion.play, "Resume", size = 22.dp, tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

@Composable
private fun MixCard(songs: List<Song>, onPlay: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f))))
            .then(if (glassOn) Modifier.glassEdge(RoundedCornerShape(22.dp)) else Modifier)
            .clickable(onClick = onPlay).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(84.dp)) {
            songs.take(3).forEachIndexed { i, s ->
                Artwork(s, Modifier.padding(start = (i * 14).dp, top = (i * 6).dp).size(56.dp), shape = RoundedCornerShape(12.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Made from your library today", style = MaterialTheme.typography.titleMedium)
            Text("${Format.songs(songs.size)}: tracks you haven't played yet, plus favorites", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Ic(Ion.playCircle, "Play daily mix", size = 40.dp)
    }
}

@Composable
fun StatTile(label: String, value: String, icon: Int, modifier: Modifier = Modifier) {
    Column(modifier.glassCard(RoundedCornerShape(18.dp)).padding(14.dp)) {
        GlassIcon(icon, null, size = 17.dp, bubble = 32.dp, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
