package com.novasec.sonara.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novasec.sonara.container
import com.novasec.sonara.ui.components.ArtSize
import com.novasec.sonara.ui.components.Artwork
import com.novasec.sonara.ui.components.EmptyState
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.ScreenTitle
import com.novasec.sonara.util.WrapEvent
import com.novasec.sonara.util.WrapRank
import com.novasec.sonara.util.WrappedLogic
import com.novasec.sonara.util.WrappedSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** SONARA Wrapped: a year of listening, built on the phone from SONARA's own play history. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WrappedScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.container
    val actions = LocalActions.current
    val zone = remember { ZoneId.systemDefault() }
    val thisYear = remember { LocalDate.now(zone).year }
    val years by produceState(listOf(thisYear)) {
        value = WrappedLogic.years(app.db.stats().firstEventAt(), thisYear, zone)
    }
    var year by rememberSaveable { mutableStateOf(thisYear) }
    val summary by produceState<WrappedSummary?>(null, year) {
        value = null
        value = withContext(Dispatchers.IO) {
            val (start, end) = WrappedLogic.yearBounds(year, zone)
            val events = app.db.stats().eventsBetween(start, end).map {
                WrapEvent(it.songId, it.title, it.artist, it.album, it.albumId, it.genre, it.startedAt, it.listenedMs, it.counted)
            }
            WrappedLogic.build(year, events, zone)
        }
    }
    val scope = rememberCoroutineScope()
    val accent = MaterialTheme.colorScheme.primary
    val accent2 = MaterialTheme.colorScheme.tertiary

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("SONARA Wrapped", Modifier.statusBarsPadding(), onBack = onBack)
        if (years.size > 1) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(years) { y -> FilterChip(year == y, { year = y }, label = { Text("$y") }, shape = RoundedCornerShape(12.dp)) }
            }
        }
        val s = summary
        when {
            s == null -> Box(Modifier.fillMaxSize())
            s.isEmpty -> EmptyState(
                Ion.gift, "Nothing to wrap yet",
                if (year == thisYear) "Your Wrapped fills in as you listen. Songs count once you've heard 30 seconds or half of them."
                else "SONARA has no listening recorded for $year.",
            )
            else -> {
                val pages = remember(s) { wrappedPages(s) }
                val pager = rememberPagerState { pages.size }
                LaunchedEffect(year) { pager.scrollToPage(0) }
                HorizontalPager(pager, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 20.dp), pageSpacing = 12.dp) { i ->
                    StoryCard(accent, accent2, i) { PageContent(pages[i], s) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.Center) {
                    repeat(pages.size) { i ->
                        Box(
                            Modifier.padding(3.dp).size(if (i == pager.currentPage) 9.dp else 7.dp).clip(CircleShape)
                                .background(if (i == pager.currentPage) accent else MaterialTheme.colorScheme.outlineVariant),
                        )
                    }
                }
                Button(
                    onClick = {
                        scope.launch {
                            val ok = runCatching { shareWrapped(ctx, s, accent.toArgb(), accent2.toArgb()) }.isSuccess
                            if (!ok) actions.toast("Couldn't make the picture to share")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    Ic(Ion.share, null, size = 18.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Share my Wrapped")
                }
            }
        }
    }
}

private enum class WrapPage { INTRO, SONGS, ARTISTS, ALBUMS, RHYTHM, SUMMARY }

private fun wrappedPages(s: WrappedSummary): List<WrapPage> = buildList {
    add(WrapPage.INTRO)
    if (s.topSongs.isNotEmpty()) add(WrapPage.SONGS)
    if (s.topArtists.isNotEmpty()) add(WrapPage.ARTISTS)
    if (s.topAlbums.isNotEmpty() || s.topGenres.isNotEmpty()) add(WrapPage.ALBUMS)
    add(WrapPage.RHYTHM)
    add(WrapPage.SUMMARY)
}

@Composable
private fun PageContent(page: WrapPage, s: WrappedSummary) = when (page) {
    WrapPage.INTRO -> IntroPage(s)
    WrapPage.SONGS -> TopSongsPage(s)
    WrapPage.ARTISTS -> RankPage("Your top artists", s.topArtists, "plays")
    WrapPage.ALBUMS -> AlbumsGenresPage(s)
    WrapPage.RHYTHM -> RhythmPage(s)
    WrapPage.SUMMARY -> SummaryPage(s)
}

@Composable
private fun StoryCard(a: Color, b: Color, index: Int, content: @Composable () -> Unit) {
    val brush = if (index % 2 == 0) Brush.linearGradient(listOf(a, b)) else Brush.linearGradient(listOf(Color(0xFF15131F), a))
    Box(
        Modifier.fillMaxSize().padding(vertical = 8.dp).clip(RoundedCornerShape(28.dp)).background(brush).padding(24.dp),
    ) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) { content() }
    }
}

@Composable
private fun Kicker(text: String) = Text(text.uppercase(), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge, letterSpacing = 2.sp)

@Composable
private fun Big(text: String) = Text(text, color = Color.White, fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.Black)

@Composable
private fun Body(text: String) = Text(text, color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.titleMedium)

private fun num(n: Long) = NumberFormat.getIntegerInstance().format(n)

@Composable
private fun IntroPage(s: WrappedSummary) {
    Kicker("Your ${s.year} in SONARA")
    Spacer(Modifier.height(16.dp))
    Big(num(s.minutes))
    Body("minutes of music")
    Spacer(Modifier.height(24.dp))
    Body("${num(s.plays.toLong())} plays · ${num(s.songs.toLong())} songs · ${num(s.artists.toLong())} artists")
    s.firstSong?.let {
        Spacer(Modifier.height(24.dp))
        Text("It all started with “${it.name}” by ${it.detail}.", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun TopSongsPage(s: WrappedSummary) {
    val lib by LocalContext.current.container.library.library.collectAsStateWithLifecycle()
    val top = s.topSongs.first()
    Kicker("Your top song")
    Spacer(Modifier.height(16.dp))
    Artwork(lib.song(top.songId), Modifier.size(140.dp), size = ArtSize.Large, shape = RoundedCornerShape(20.dp))
    Spacer(Modifier.height(16.dp))
    Text(top.name, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Body("${top.detail} · ${top.plays} plays")
    Spacer(Modifier.height(20.dp))
    s.topSongs.drop(1).forEachIndexed { i, r -> RankRow(i + 2, r, "plays") }
}

@Composable
private fun RankPage(title: String, ranks: List<WrapRank>, unit: String) {
    Kicker(title)
    Spacer(Modifier.height(12.dp))
    Text(ranks.first().name, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Body("${ranks.first().plays} $unit · ${num(ranks.first().minutes)} minutes")
    Spacer(Modifier.height(20.dp))
    ranks.drop(1).forEachIndexed { i, r -> RankRow(i + 2, r, unit) }
}

@Composable
private fun RankRow(rank: Int, r: WrapRank, unit: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$rank", color = Color.White.copy(alpha = 0.7f), fontWeight = FontWeight.Bold, modifier = Modifier.width(28.dp))
        Column(Modifier.weight(1f)) {
            Text(r.name, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (r.detail.isNotBlank()) Text(r.detail, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("${r.plays} $unit", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun AlbumsGenresPage(s: WrappedSummary) {
    s.topAlbums.firstOrNull()?.let { album ->
        val lib by LocalContext.current.container.library.library.collectAsStateWithLifecycle()
        Kicker("Your album of the year")
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Artwork(lib.song(album.songId), Modifier.size(88.dp), shape = RoundedCornerShape(16.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                Text(album.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Body(album.detail)
                Text("${album.plays} plays", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(28.dp))
    }
    if (s.topGenres.isNotEmpty()) {
        Kicker("Your top genres")
        Spacer(Modifier.height(10.dp))
        s.topGenres.forEachIndexed { i, g -> RankRow(i + 1, g, "plays") }
    }
}

@Composable
private fun RhythmPage(s: WrappedSummary) {
    Kicker("Your listening rhythm")
    Spacer(Modifier.height(14.dp))
    s.listeningTime?.let {
        Text(it.title, color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black)
        Body(it.blurb)
        Spacer(Modifier.height(22.dp))
    }
    s.topMonth?.let {
        Fact("Biggest month", "${it.getDisplayName(TextStyle.FULL, Locale.getDefault())}, ${num(s.topMonthMinutes)} minutes")
    }
    s.busiestDay?.let {
        Fact("Busiest day", "${it.format(DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault()))}, ${num(s.busiestDayMinutes)} minutes")
    }
    Fact("Longest streak", if (s.longestStreak == 1) "1 day" else "${s.longestStreak} days in a row")
}

@Composable
private fun Fact(label: String, value: String) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(label, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
        Text(value, color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SummaryPage(s: WrappedSummary) {
    Kicker("That was your ${s.year}")
    Spacer(Modifier.height(14.dp))
    Big("${num(s.minutes)} min")
    Spacer(Modifier.height(18.dp))
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text("Top songs", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
            s.topSongs.take(5).forEachIndexed { i, r -> Text("${i + 1}. ${r.name}", color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Top artists", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
            s.topArtists.take(5).forEachIndexed { i, r -> Text("${i + 1}. ${r.name}", color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
    Spacer(Modifier.height(18.dp))
    s.listeningTime?.let { Body(it.title) }
    Spacer(Modifier.height(24.dp))
    Text("Made by SONARA on this phone. Nothing left the device.", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Start)
}

/** Draws a 1080x1920 picture of the summary and opens the share sheet. */
private suspend fun shareWrapped(context: Context, s: WrappedSummary, a: Int, b: Int) {
    val file = withContext(Dispatchers.Default) {
        val w = 1080
        val h = 1920
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), a, b, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
        val white = 0xFFFFFFFF.toInt()
        val soft = 0xCCFFFFFF.toInt()
        fun paint(size: Float, color: Int = white, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
        }
        fun fit(text: String, p: Paint, max: Float): String {
            if (p.measureText(text) <= max) return text
            var t = text
            while (t.isNotEmpty() && p.measureText("$t…") > max) t = t.dropLast(1)
            return "$t…"
        }
        val x = 96f
        val maxW = w - 2 * x
        var y = 220f
        c.drawText("SONARA WRAPPED ${s.year}", x, y, paint(44f, soft, bold = true)); y += 200f
        c.drawText(num(s.minutes), x, y, paint(190f, bold = true)); y += 90f
        c.drawText("minutes of music", x, y, paint(56f, soft)); y += 150f
        c.drawText("Top songs", x, y, paint(46f, soft, bold = true)); y += 80f
        s.topSongs.take(5).forEachIndexed { i, r ->
            val p = paint(54f, bold = i == 0)
            c.drawText(fit("${i + 1}. ${r.name}", p, maxW), x, y, p); y += 74f
        }
        y += 60f
        c.drawText("Top artists", x, y, paint(46f, soft, bold = true)); y += 80f
        s.topArtists.take(5).forEachIndexed { i, r ->
            val p = paint(54f, bold = i == 0)
            c.drawText(fit("${i + 1}. ${r.name}", p, maxW), x, y, p); y += 74f
        }
        y += 60f
        s.listeningTime?.let { c.drawText(it.title, x, y, paint(64f, bold = true)); y += 80f }
        c.drawText("${num(s.plays.toLong())} plays · ${s.longestStreak}-day streak", x, y, paint(46f, soft))
        c.drawText("Your music. Your world. Your sound.", x, h - 140f, paint(40f, soft))
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        File(dir, "sonara-wrapped-${s.year}.png").also { f -> f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            .also { bmp.recycle() }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, "My ${s.year} on SONARA: ${num(s.minutes)} minutes of music.")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share your Wrapped").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
