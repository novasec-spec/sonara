package com.novasec.sonara.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.novasec.sonara.ui.components.Ic
import com.novasec.sonara.ui.components.LocalBottomBarSpace
import com.novasec.sonara.ui.components.LocalHazeState
import com.novasec.sonara.ui.components.glassAmbient
import com.novasec.sonara.ui.components.glassBackdrop
import com.novasec.sonara.ui.components.glassCard
import com.novasec.sonara.ui.screens.MiniPlayer
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * The main screens with the glass look: content runs full height, and the mini player and a
 * floating glass tab bar sit on top of it, blurring whatever scrolls underneath.
 * Lists add [LocalBottomBarSpace] to their bottom padding so their last row still clears the bars.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun GlassShell(
    hasMedia: Boolean,
    snackbar: SnackbarHostState,
    isSelected: (Tab) -> Boolean,
    onTab: (Tab) -> Unit,
    onExpand: () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    val haze = rememberHazeState()
    val density = LocalDensity.current
    var barSpace by remember { mutableStateOf(0.dp) }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Everything drawn in here is what the glass blurs.
        Box(Modifier.fillMaxSize().hazeSource(haze).background(MaterialTheme.colorScheme.background).glassAmbient()) {
            CompositionLocalProvider(LocalBottomBarSpace provides barSpace) {
                content(Modifier.fillMaxSize())
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = barSpace))
        CompositionLocalProvider(LocalHazeState provides haze) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .semantics { testTagsAsResourceId = true }.testTag("glass_bars")
                    .onSizeChanged { barSpace = with(density) { it.height.toDp() } }
                    .navigationBarsPadding()
                    .padding(bottom = 10.dp),
            ) {
                AnimatedVisibility(hasMedia, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                    MiniPlayer(onExpand = onExpand)
                }
                Spacer(Modifier.height(2.dp))
                GlassTabBar(isSelected, onTab)
            }
        }
    }
}

@Composable
private fun GlassTabBar(isSelected: (Tab) -> Boolean, onTab: (Tab) -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.padding(horizontal = 14.dp).fillMaxWidth().height(68.dp)
            .glassBackdrop(shape)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BottomTabs.forEach { t ->
            val selected = isSelected(t)
            val tint by animateColorAsState(if (selected) scheme.primary else scheme.onSurfaceVariant, label = "tab")
            Column(
                Modifier.weight(1f).fillMaxHeight().padding(vertical = 5.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .selectable(selected = selected, role = Role.Tab, onClick = { onTab(t) }),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier.size(width = 50.dp, height = 30.dp)
                        .then(if (selected) Modifier.glassCard(RoundedCornerShape(15.dp), accent = scheme.primary, accentAmount = 0.30f) else Modifier),
                    contentAlignment = Alignment.Center,
                ) { Ic(if (selected) t.selectedIcon else t.icon, null, size = 21.dp, tint = tint) }
                Spacer(Modifier.height(2.dp))
                Text(
                    t.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
