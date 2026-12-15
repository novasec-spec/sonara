@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.novasec.sonara.ui.screens

import com.novasec.sonara.online.OnlineLogic
import com.novasec.sonara.online.OnlineSource
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.novasec.sonara.container
import com.novasec.sonara.data.Song
import com.novasec.sonara.playback.PlayerExtras
import com.novasec.sonara.ui.components.ArtSize
import com.novasec.sonara.ui.components.Artwork
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.LocalHazeState
import com.novasec.sonara.ui.components.glassBackdrop
import com.novasec.sonara.ui.components.glassCard
import com.novasec.sonara.ui.components.GlassIcon
import com.novasec.sonara.ui.components.Routes
import com.novasec.sonara.ui.theme.LocalLook
import com.novasec.sonara.util.Format
import com.novasec.sonara.util.LibraryLogic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Polls the controller for the playback position while this composable is on screen. */
@Composable
fun rememberPosition(active: Boolean): Long {
    val app = LocalContext.current.container
    val pos by produceState(app.player.position, active) {
        value = app.player.position
        while (active) {
            delay(250)
            value = app.player.position
        }
    }
    return pos
}

@Composable
fun MiniPlayer(onExpand: () -> Unit, modifier: Modifier = Modifier) {
    val app = LocalContext.current.container
    val st by app.player.state.collectAsStateWithLifecycle()
    val lib by app.library.library.collectAsStateWithLifecycle()
    if (!st.hasMedia) return
    val song = st.currentId?.let { lib.song(it) }
    val pos = rememberPosition(st.isPlaying)
    val frac = if (st.durationMs > 0) (pos.toFloat() / st.durationMs).coerceIn(0f, 1f) else 0f
    var drag by remember { mutableFloatStateOf(0f) }
    // With the glass look, the mini player floats as frosted glass over the screen (see GlassShell).
    val glass = LocalLook.current.glass && LocalHazeState.current != null
    val shape = RoundedCornerShape(if (glass) 22.dp else 18.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (glass) 14.dp else 10.dp, vertical = 6.dp)
            .then(if (glass) Modifier.glassBackdrop(shape) else Modifier)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { if (drag < -40f) onExpand(); drag = 0f },
                    onVerticalDrag = { _, dy -> drag += dy },
                )
            }
            .clickable(onClick = onExpand),
        shape = shape,
        color = if (glass) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = if (glass) 0.dp else 2.dp,
        shadowElevation = if (glass) 0.dp else 6.dp,
    ) {
        Column {
            Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(song, Modifier.size(44.dp), shape = RoundedCornerShape(11.dp), url = st.artworkUrl)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(song?.title ?: st.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song?.artist ?: st.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { app.player.toggle() }) {
                    Ic(if (st.isPlaying) Ion.pause else Ion.play, if (st.isPlaying) "Pause" else "Play", size = 24.dp)
                }
                IconButton(onClick = { app.player.next() }) { Ic(Ion.next, "Next", size = 22.dp) }
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 6.dp).height(2.5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant)) {
                Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
            }
        }
    }
}

@Composable
fun NowPlayingScreen(onCollapse: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.container
    val actions = LocalActions.current
    val look = LocalLook.current
    val st by app.player.state.collectAsStateWithLifecycle()
    val lib by app.library.library.collectAsStateWithLifecycle()
    val favs by app.userData.favoriteSet.collectAsStateWithLifecycle()
    val shuffle by PlayerExtras.shuffle.collectAsStateWithLifecycle()
    val source by PlayerExtras.source.collectAsStateWithLifecycle()
    val sleepAt by PlayerExtras.sleepAt.collectAsStateWithLifecycle()
    val stopAfterSong by PlayerExtras.stopAfterCurrent.collectAsStateWithLifecycle()
    val stopAfterQueue by PlayerExtras.stopAfterQueue.collectAsStateWithLifecycle()
    val stopAfter = stopAfterSong || stopAfterQueue
    val eqOn = app.eq.eq.collectAsStateWithLifecycle().value.enabled
    val song: Song? = st.currentId?.let { lib.song(it) }
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current

    // Colors drawn from the artwork
    val onlineTrack = if (song == null) app.online.track(st.currentKey) else null
    val artUrl = if (song == null) st.artworkUrl else null
    val palette by produceState<androidx.palette.graphics.Palette?>(null, song?.albumId, artUrl, look.artworkColors) {
        value = when {
            !look.artworkColors -> null
            song != null -> app.artwork.palette(song)
            artUrl != null -> app.artwork.paletteUrl(artUrl)
            else -> null
        }
    }
    val tintTarget = palette?.let { p ->
        val sw = p.vibrantSwatch ?: p.dominantSwatch ?: p.mutedSwatch
        sw?.let { readableTint(Color(it.rgb), look.dark) }
    } ?: scheme.primary
    val tint by animateColorAsState(tintTarget, tween(600), label = "tint")
    val accent = if (look.artworkColors && palette != null) lerp(tint, Color.White, if (look.dark) 0.15f else 0f) else scheme.primary
    val bgTop = lerp(scheme.background, tint, if (look.dark) 0.42f else 0.28f)

    var dragY by remember { mutableFloatStateOf(0f) }
    val dragAnim by animateFloatAsState(dragY, spring(stiffness = 700f), label = "drag")

    Box(
        Modifier
            .fillMaxSize()
            .offset { IntOffset(0, dragAnim.roundToInt().coerceAtLeast(0)) }
            .background(scheme.background)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { if (dragY > with(density) { 140.dp.toPx() }) onCollapse(); dragY = 0f },
                    onDragCancel = { dragY = 0f },
                    onVerticalDrag = { _, dy -> dragY = (dragY + dy).coerceAtLeast(0f) },
                )
            },
    ) {
        // Background: optional blurred artwork plus an artwork-coloured gradient
        if (look.blur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (song != null || artUrl != null)) {
            Artwork(song, url = artUrl, modifier = Modifier.fillMaxSize().blur(70.dp).graphicsLayer { alpha = if (look.dark) 0.45f else 0.3f }, size = ArtSize.Medium, shape = RoundedCornerShape(0.dp))
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(bgTop.copy(alpha = 0.92f), scheme.background.copy(alpha = 0.96f), scheme.background))))

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCollapse) {
                    if (look.glass) GlassIcon(Ion.chevronDown, "Close player", size = 24.dp, bubble = 40.dp, tint = scheme.onSurface)
                    else Ic(Ion.chevronDown, "Close player", size = 26.dp)
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("PLAYING FROM", style = MaterialTheme.typography.labelSmall, letterSpacing = 2.sp, color = scheme.onSurfaceVariant)
                    Text(source.ifBlank { "Your library" }, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = {
                    if (song != null) actions.songMenu(song, null) else onlineTrack?.let { actions.onlineMenu = it }
                }) {
                    if (look.glass) GlassIcon(Ion.more, "More options", size = 20.dp, bubble = 40.dp, tint = scheme.onSurface)
                    else Ic(Ion.more, "More options")
                }
            }

            var expandedArt by remember { mutableStateOf(false) }
            var showLyrics by rememberSaveable { mutableStateOf(false) }
            val artPad by animateFloatAsState(if (expandedArt) 8f else 28f, label = "artpad")
            val scale by animateFloatAsState(if (st.isPlaying || look.reducedMotion) 1f else 0.9f, spring(dampingRatio = 0.7f), label = "scale")
            var swipe by remember { mutableFloatStateOf(0f) }
            var lastIndex by remember { mutableIntStateOf(st.currentIndex) }
            val forward = st.currentIndex >= lastIndex
            LaunchedEffect(st.currentIndex) { lastIndex = st.currentIndex }

            if (showLyrics) {
                LyricsPanel(song, st.isPlaying, accent, Modifier.weight(1f).fillMaxWidth())
            } else Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = NowArt(st.currentKey, song, artUrl),
                    transitionSpec = {
                        if (look.reducedMotion) fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                        else (slideInHorizontally(tween(320)) { w -> if (forward) w / 3 else -w / 3 } + fadeIn(tween(320)) + scaleIn(initialScale = 0.94f))
                            .togetherWith(slideOutHorizontally(tween(260)) { w -> if (forward) -w / 3 else w / 3 } + fadeOut(tween(200)))
                    },
                    contentKey = { it.key },
                    label = "artwork",
                ) { art ->
                    Artwork(
                        art.song,
                        url = art.url,
                        modifier =                         Modifier
                            .padding(horizontal = artPad.dp)
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .scale(scale)
                            .graphicsLayer { translationX = swipe; rotationZ = swipe / 90f }
                            .shadow(24.dp, RoundedCornerShape(26.dp), ambientColor = tint, spotColor = tint)
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures(
                                    onDragEnd = {
                                        val threshold = 90.dp.toPx()
                                        when {
                                            swipe < -threshold -> app.player.next()
                                            swipe > threshold -> app.player.previous()
                                        }
                                        swipe = 0f
                                    },
                                    onDragCancel = { swipe = 0f },
                                    onHorizontalDrag = { _, dx -> swipe += dx },
                                )
                            }
                            .clickable { expandedArt = !expandedArt },
                        size = ArtSize.Large,
                        shape = RoundedCornerShape(26.dp),
                    )
                }
            }

            Column(Modifier.padding(horizontal = 28.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            song?.title ?: st.title.ifBlank { "Nothing playing" },
                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                            maxLines = 1, modifier = Modifier.basicMarquee(),
                        )
                        Text(
                            song?.artist ?: st.artist,
                            style = MaterialTheme.typography.titleMedium, color = scheme.onSurfaceVariant, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(enabled = song != null) { song?.let { actions.open(Routes.artist(LibraryLogic.splitArtists(it.artist).first())) } },
                        )
                        if (song == null && st.isOnline) {
                            val ctx2 = LocalContext.current
                            val line = listOfNotNull(
                                (if (st.isLive) "Live from " else "Streaming from ") + (onlineTrack?.source?.label ?: "the internet"),
                                OnlineLogic.licenseLabel(onlineTrack?.license)?.takeIf { onlineTrack?.source == OnlineSource.ARCHIVE },
                            ).joinToString(" · ")
                            Text(
                                line, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant.copy(alpha = 0.8f), maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable(enabled = onlineTrack?.pageUrl != null) { onlineTrack?.pageUrl?.let { openWeb(ctx2, it) } },
                            )
                        }
                        if (song != null) {
                            Text(
                                song.album, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant.copy(alpha = 0.8f), maxLines = 1,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable { actions.open(Routes.album(song.albumId)) },
                            )
                        }
                    }
                    val fav = song != null && song.id in favs
                    if (song == null && onlineTrack?.canDownload == true) {
                        val download = rememberDownloader()
                        IconButton(onClick = { download(onlineTrack) }) {
                            Ic(Ion.download, "Download", size = 26.dp, tint = scheme.onSurface)
                        }
                    } else if (song != null) IconButton(onClick = { app.userData.toggleFavorite(song.id) }) {
                        Ic(if (fav) Ion.heart else Ion.heartOutline, if (fav) "Remove from favorites" else "Add to favorites", size = 26.dp, tint = if (fav) accent else scheme.onSurface)
                    }
                }

                Spacer(Modifier.height(14.dp))
                if (st.isLive) {
                    Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (st.isPlaying) Color(0xFFE5484D) else scheme.onSurfaceVariant))
                        Spacer(Modifier.width(8.dp))
                        Text(if (st.buffering) "Connecting…" else "LIVE", style = MaterialTheme.typography.labelLarge, letterSpacing = 1.5.sp, color = scheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(18.dp))
                } else {
                val pos = rememberPosition(st.isPlaying)
                var seeking by remember { mutableStateOf(false) }
                var seekValue by remember { mutableFloatStateOf(0f) }
                val dur = st.durationMs.coerceAtLeast(1)
                Slider(
                    value = if (seeking) seekValue else (pos.toFloat() / dur).coerceIn(0f, 1f),
                    onValueChange = { seeking = true; seekValue = it },
                    onValueChangeFinished = { app.player.seekTo((seekValue * dur).toLong()); seeking = false },
                    colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = scheme.onSurface.copy(alpha = 0.15f)),
                    modifier = Modifier.height(28.dp),
                )
                Row(Modifier.fillMaxWidth()) {
                    Text(Format.duration(if (seeking) (seekValue * dur).toLong() else pos), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    Text(Format.duration(st.durationMs), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                }
                }

                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    IconButton(onClick = { app.player.toggleShuffle() }) {
                        Ic(Ion.shuffle, if (shuffle) "Shuffle on" else "Shuffle off", size = 24.dp, tint = if (shuffle) accent else scheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { app.player.previous() }, modifier = Modifier.size(56.dp)) { Ic(Ion.prev, "Previous", size = 30.dp) }
                    Box(
                        Modifier.size(76.dp).clip(CircleShape).background(accent).clickable { app.player.toggle() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Ic(if (st.isPlaying) Ion.pause else Ion.play, if (st.isPlaying) "Pause" else "Play", size = 34.dp,
                            tint = if (accent.luminance() > 0.5f) Color(0xFF111114) else Color.White)
                    }
                    IconButton(onClick = { app.player.next() }, modifier = Modifier.size(56.dp)) { Ic(Ion.next, "Next", size = 30.dp) }
                    IconButton(onClick = { app.player.cycleRepeat() }) {
                        Box {
                            Ic(Ion.repeat, when (st.repeatMode) { Player.REPEAT_MODE_ONE -> "Repeat one"; Player.REPEAT_MODE_ALL -> "Repeat all"; else -> "Repeat off" },
                                size = 24.dp, tint = if (st.repeatMode != Player.REPEAT_MODE_OFF) accent else scheme.onSurfaceVariant)
                            if (st.repeatMode == Player.REPEAT_MODE_ONE) {
                                Text("1", fontSize = 9.sp, fontWeight = FontWeight.Black, color = accent, modifier = Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 12.dp)
                        .then(if (look.glass) Modifier.glassCard(RoundedCornerShape(26.dp)).padding(horizontal = 4.dp) else Modifier),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { actions.queueOpen = true }) { Ic(Ion.list, "Queue", tint = scheme.onSurfaceVariant) }
                    IconButton(onClick = { actions.sleepOpen = true }) {
                        Ic(Ion.moon, "Sleep timer", tint = if (sleepAt != null || stopAfter) accent else scheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { actions.speedOpen = true }) {
                        Text(String.format(Locale.US, "%sx", trimSpeed(st.speed)), color = if (st.speed != 1f) accent else scheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                    }
                    IconButton(onClick = { showLyrics = !showLyrics }) { Ic(Ion.text, if (showLyrics) "Hide lyrics" else "Lyrics", tint = if (showLyrics) accent else scheme.onSurfaceVariant) }
                    IconButton(onClick = { actions.open(Routes.EQUALIZER) }) { Ic(Ion.options, "Equalizer", tint = if (eqOn) accent else scheme.onSurfaceVariant) }
                    IconButton(onClick = { song?.let { actions.addToPlaylist(listOf(it)) } }) { Ic(Ion.addCircle, "Add to playlist", tint = scheme.onSurfaceVariant) }
                }
            }
        }
    }
}

private fun trimSpeed(s: Float): String {
    val t = String.format(Locale.US, "%.2f", s).trimEnd('0').trimEnd('.')
    return t
}

@Composable
fun QueueSheet(onDismiss: () -> Unit) {
    val app = LocalContext.current.container
    val st by app.player.state.collectAsStateWithLifecycle()
    val lib by app.library.library.collectAsStateWithLifecycle()
    val shuffle by PlayerExtras.shuffle.collectAsStateWithLifecycle()
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (st.currentIndex - 1).coerceAtLeast(0))
    val rowHeight = 64.dp
    val rowPx = with(LocalDensity.current) { rowHeight.toPx() }
    var dragging by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val remaining = (st.queue.size - st.currentIndex - 1).coerceAtLeast(0)
    val remainingMs = st.queue.drop(st.currentIndex + 1).sumOf { e -> e.songId?.let { lib.song(it)?.durationMs } ?: e.durationMs }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxHeight(0.85f)) {
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Queue", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${Format.songs(remaining)} up next · ${Format.duration(remainingMs)}" + if (shuffle) " · shuffled" else "",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { app.player.toggleShuffle() }) {
                    Ic(Ion.shuffle, "Shuffle", tint = if (shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { app.player.clearUpcoming() }, enabled = remaining > 0) { Text("Clear") }
            }
            Text(
                "Hold the handle and drag to reorder.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
                itemsIndexed(st.queue, key = { i, e -> "$i-${e.key}" }) { index, entry ->
                    val s = entry.songId?.let { lib.song(it) }
                    val isCurrent = index == st.currentIndex
                    val isDragging = index == dragging
                    Row(
                        Modifier
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer { translationY = if (isDragging) dragOffset else 0f; shadowElevation = if (isDragging) 12f else 0f }
                            .fillMaxWidth()
                            .height(rowHeight)
                            .background(
                                when {
                                    isDragging -> MaterialTheme.colorScheme.surfaceContainerHighest
                                    isCurrent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                    else -> Color.Transparent
                                },
                            )
                            .clickable { app.player.skipTo(index) }
                            .padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Artwork(s, Modifier.size(44.dp), shape = RoundedCornerShape(9.dp), url = entry.artworkUrl)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s?.title ?: entry.title.ifBlank { "Unavailable song" }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal)
                            Text(s?.artist ?: entry.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (!isCurrent) {
                            IconButton(onClick = { app.player.removeAt(index) }) { Ic(Ion.close, "Remove from queue", size = 18.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        Box(
                            Modifier.size(44.dp).pointerInput(index, st.queue.size) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { dragging = index; dragOffset = 0f },
                                    onDragEnd = {
                                        val target = (index + (dragOffset / rowPx).roundToInt()).coerceIn(0, st.queue.lastIndex)
                                        if (target != index) app.player.move(index, target)
                                        dragging = -1; dragOffset = 0f
                                    },
                                    onDragCancel = { dragging = -1; dragOffset = 0f },
                                    onDrag = { change, amount -> change.consume(); dragOffset += amount.y },
                                )
                            },
                            contentAlignment = Alignment.Center,
                        ) { Ic(Ion.drag, "Drag to reorder", size = 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    }
}

private data class NowArt(val key: String?, val song: Song?, val url: String?)

fun openWeb(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/**
 * Keeps a colour taken from artwork readable on the player's background: a near-white cover in the
 * light theme (or a near-black one in the dark theme) would otherwise make the play button and
 * seek bar disappear.
 */
private fun readableTint(c: Color, dark: Boolean): Color {
    var out = c
    if (!dark) repeat(8) { if (out.luminance() > 0.32f) out = lerp(out, Color.Black, 0.18f) }
    else repeat(8) { if (out.luminance() < 0.12f) out = lerp(out, Color.White, 0.18f) }
    return out
}
