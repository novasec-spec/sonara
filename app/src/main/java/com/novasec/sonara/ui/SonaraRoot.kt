package com.novasec.sonara.ui

import com.novasec.sonara.ui.components.glassOn
import com.novasec.sonara.ui.components.GlassIcon
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.novasec.sonara.container
import com.novasec.sonara.ui.components.AboveBars
import com.novasec.sonara.ui.components.ActionHost
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.Ion
import com.novasec.sonara.ui.components.LocalActions
import com.novasec.sonara.ui.components.Routes
import com.novasec.sonara.ui.components.UiActions
import com.novasec.sonara.ui.screens.AlbumScreen
import com.novasec.sonara.ui.screens.AutomationScreen
import com.novasec.sonara.ui.screens.WidgetsScreen
import com.novasec.sonara.ui.screens.ArtistScreen
import com.novasec.sonara.ui.screens.ArchiveAlbumScreen
import com.novasec.sonara.ui.screens.DiscoverScreen
import com.novasec.sonara.ui.screens.DuplicatesScreen
import com.novasec.sonara.ui.screens.EqualizerScreen
import com.novasec.sonara.ui.screens.TagEditorScreen
import com.novasec.sonara.ui.screens.WrappedScreen
import com.novasec.sonara.ui.screens.ExcludedFoldersScreen
import com.novasec.sonara.ui.screens.FolderScreen
import com.novasec.sonara.ui.screens.GenreScreen
import com.novasec.sonara.ui.screens.HomeScreen
import com.novasec.sonara.ui.screens.LibraryScreen
import com.novasec.sonara.ui.screens.LyricsEditorScreen
import com.novasec.sonara.ui.screens.MiniPlayer
import com.novasec.sonara.ui.screens.MissingArtworkScreen
import com.novasec.sonara.ui.screens.NowPlayingScreen
import com.novasec.sonara.ui.screens.PlaylistScreen
import com.novasec.sonara.ui.screens.QueueSheet
import com.novasec.sonara.ui.screens.SearchScreen
import com.novasec.sonara.ui.screens.SettingsScreen
import com.novasec.sonara.ui.screens.SmartScreen
import com.novasec.sonara.ui.screens.StatsScreen
import com.novasec.sonara.ui.theme.LocalLook
import com.novasec.sonara.ui.theme.Wordmark
import kotlinx.coroutines.launch

val AudioPermission: String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

internal data class Tab(val route: String, val label: String, val icon: Int, val selectedIcon: Int)

internal val BottomTabs = listOf(
    Tab(Routes.HOME, "Home", Ion.home, Ion.homeFilled),
    Tab(Routes.SEARCH, "Search", Ion.search, Ion.searchFilled),
    Tab(Routes.LIBRARY, "Library", Ion.library, Ion.libraryFilled),
    Tab(Routes.DISCOVER, "Discover", Ion.compass, Ion.compassFilled),
    Tab(Routes.SETTINGS, "Settings", Ion.settings, Ion.settings),
)

@Composable
fun SonaraRoot(actions: UiActions) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, AudioPermission) == PackageManager.PERMISSION_GRANTED) }
    // The user can grant access from system settings and come back, so check again on every resume.
    LifecycleResumeEffect(Unit) {
        val now = ContextCompat.checkSelfPermission(context, AudioPermission) == PackageManager.PERMISSION_GRANTED
        if (now && !granted) context.container.scope.launch { context.container.library.refresh() }
        granted = now
        onPauseOrDispose { }
    }
    CompositionLocalProvider(LocalActions provides actions) {
        if (!granted) PermissionScreen(onGranted = {
            granted = true
            context.container.scope.launch { context.container.library.refresh() }
        }) else MainShell(actions)
    }
}

@Composable
private fun MainShell(actions: UiActions) {
    val app = LocalContext.current.container
    val nav = rememberNavController()
    val st by app.player.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    actions.navigator = { route ->
        val tab = BottomTabs.firstOrNull { it.route == route }
        if (tab != null) {
            nav.navigate(route) {
                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        } else nav.navigate(route) { launchSingleTop = true }
    }

    LaunchedEffect(actions.pendingRoute) {
        val r = actions.pendingRoute ?: return@LaunchedEffect
        actions.pendingRoute = null
        actions.playerExpanded = false
        runCatching { actions.navigator(r) }
    }
    LaunchedEffect(actions.message) {
        val m = actions.message ?: return@LaunchedEffect
        actions.message = null
        snackbar.currentSnackbarData?.dismiss()
        snackbar.showSnackbar(m)
    }
    LaunchedEffect(st.error) {
        val e = st.error ?: return@LaunchedEffect
        snackbar.showSnackbar(e)
        app.player.clearError()
    }

    val routes: @Composable (Modifier) -> Unit = { modifier ->
        NavHost(
            nav, startDestination = Routes.HOME,
            modifier = modifier,
            enterTransition = { fadeIn(tween(180)) }, exitTransition = { fadeOut(tween(120)) },
            popEnterTransition = { fadeIn(tween(180)) }, popExitTransition = { fadeOut(tween(120)) },
        ) {
            val back: () -> Unit = { nav.popBackStack() }
            composable(Routes.HOME) { HomeScreen() }
            composable(Routes.SEARCH) { SearchScreen() }
            composable(Routes.LIBRARY) { LibraryScreen() }
            composable(Routes.SETTINGS) { SettingsScreen(onBack = null) }
            composable(Routes.DISCOVER) { DiscoverScreen() }
            composable("discover/archive/{id}") { e -> ArchiveAlbumScreen(Uri.decode(e.arguments?.getString("id") ?: ""), back) }
            composable(Routes.STATS) { StatsScreen(back) }
            composable(Routes.EXCLUDED) { ExcludedFoldersScreen(back) }
            composable(Routes.DUPLICATES) { DuplicatesScreen(back) }
            composable(Routes.MISSING_ART) { MissingArtworkScreen(back) }
            composable(Routes.EQUALIZER) { EqualizerScreen(back) }
            composable(Routes.WRAPPED) { AboveBars { WrappedScreen(back) } }
            composable(Routes.AUTOMATION) { AutomationScreen(back) }
            composable(Routes.WIDGETS) { WidgetsScreen(back) }
            composable("tags/album/{id}", listOf(navArgument("id") { type = NavType.LongType })) { e ->
                val albumId = e.arguments?.getLong("id") ?: 0L
                val lib by app.library.library.collectAsStateWithLifecycle()
                // The song list is fixed when the screen opens: saving a new album name changes the album's id.
                val ids = androidx.compose.runtime.saveable.rememberSaveable(albumId) {
                    lib.albums.firstOrNull { it.id == albumId }?.songs?.map { it.id }.orEmpty().joinToString(",")
                }
                AboveBars { TagEditorScreen(ids.split(',').mapNotNull { it.toLongOrNull() }, back, albumMode = true) }
            }
            composable(
                "lyrics/edit/{id}?tap={tap}",
                listOf(navArgument("id") { type = NavType.LongType }, navArgument("tap") { type = NavType.BoolType; defaultValue = false }),
            ) { e -> AboveBars { LyricsEditorScreen(e.arguments?.getLong("id") ?: 0L, e.arguments?.getBoolean("tap") ?: false, back) } }
            composable("tags/{ids}") { e ->
                val ids = e.arguments?.getString("ids").orEmpty().split(',').mapNotNull { it.toLongOrNull() }
                AboveBars { TagEditorScreen(ids, back) }
            }
            composable("album/{id}", listOf(navArgument("id") { type = NavType.LongType })) { e -> AlbumScreen(e.arguments?.getLong("id") ?: 0L, back) }
            composable("playlist/{id}", listOf(navArgument("id") { type = NavType.LongType })) { e -> PlaylistScreen(e.arguments?.getLong("id") ?: 0L, back) }
            composable("artist/{name}") { e -> ArtistScreen(Uri.decode(e.arguments?.getString("name") ?: ""), back) }
            composable("folder/{path}") { e -> FolderScreen(Uri.decode(e.arguments?.getString("path") ?: ""), back) }
            composable("genre/{name}") { e -> GenreScreen(Uri.decode(e.arguments?.getString("name") ?: ""), back) }
            composable("smart/{kind}") { e -> SmartScreen(e.arguments?.getString("kind") ?: "added", back) }
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (LocalLook.current.glass) {
            GlassShell(
                hasMedia = st.hasMedia,
                snackbar = snackbar,
                isSelected = { t -> backStack?.destination?.hierarchy?.any { it.route == t.route } == true },
                onTab = { actions.open(it.route) },
                onExpand = { actions.playerExpanded = true },
                content = routes,
            )
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    Column {
                        AnimatedVisibility(st.hasMedia, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                            MiniPlayer(onExpand = { actions.playerExpanded = true })
                        }
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp) {
                            BottomTabs.forEach { t ->
                                val selected = backStack?.destination?.hierarchy?.any { it.route == t.route } == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { actions.open(t.route) },
                                    icon = { Ic(if (selected) t.selectedIcon else t.icon, t.label, size = 22.dp) },
                                    label = { Text(t.label) },
                                    colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                                )
                            }
                        }
                    }
                },
            ) { padding ->
                routes(Modifier.padding(bottom = padding.calculateBottomPadding()))
            }
        }

        AnimatedVisibility(
            visible = actions.playerExpanded && st.hasMedia,
            enter = slideInVertically(tween(320)) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(280)) { it } + fadeOut(tween(200)),
        ) {
            BackHandler { actions.playerExpanded = false }
            NowPlayingScreen(onCollapse = { actions.playerExpanded = false })
        }
        if (actions.queueOpen) QueueSheet(onDismiss = { actions.queueOpen = false })
        ActionHost(actions)
    }
}

@Composable
private fun PermissionScreen(onGranted: () -> Unit) {
    val context = LocalContext.current
    var denied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) onGranted() else denied = true
    }
    val primary = MaterialTheme.colorScheme.primary
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(primary.copy(alpha = 0.35f), MaterialTheme.colorScheme.background))),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (glassOn) GlassIcon(Ion.headset, null, size = 44.dp, bubble = 96.dp, tint = primary, selected = true)
            else Box(Modifier.size(96.dp).clip(CircleShape).background(primary.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                Ic(Ion.headset, null, size = 44.dp, tint = primary)
            }
            Spacer(Modifier.height(24.dp))
            Text("SONARA", style = Wordmark, color = primary)
            Text("Your music. Your world. Your sound.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(28.dp))
            Text(
                "To play the songs on this phone, SONARA needs permission to read your audio files. Nothing leaves your device.",
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = { launcher.launch(AudioPermission) }, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Allow access to music")
            }
            if (denied) {
                Spacer(Modifier.height(12.dp))
                Text("If Android stopped asking, you can allow it in the app's settings under Permissions.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text("Open app settings") }
            }
        }
    }
}
