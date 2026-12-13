package com.novasec.sonara.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.novasec.sonara.playback.QuickPlay
import com.novasec.sonara.ui.components.Routes
import kotlinx.coroutines.launch
import com.novasec.sonara.container
import com.novasec.sonara.ui.components.UiActions
import com.novasec.sonara.ui.theme.SonaraTheme

class MainActivity : ComponentActivity() {

    private val actions = UiActions()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handle(intent)
        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle()
            SonaraTheme(settings) { SonaraRoot(actions) }
        }
    }

    override fun onStart() {
        super.onStart()
        container.player.connect()
    }

    override fun onStop() {
        container.player.disconnect()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    /** Opens the player, a screen, or runs a home screen shortcut. */
    private fun handle(intent: Intent?) {
        intent ?: return
        if (intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)) actions.playerExpanded = true
        intent.getStringExtra(EXTRA_ROUTE)?.let { actions.pendingRoute = it }
        val what = when (intent.action) {
            ACTION_SHUFFLE_ALL -> QuickPlay.What.SHUFFLE_ALL
            ACTION_FAVORITES -> QuickPlay.What.FAVORITES
            ACTION_RESUME -> QuickPlay.What.RESUME
            ACTION_SEARCH -> { actions.pendingRoute = Routes.SEARCH; null }
            else -> null
        } ?: return
        // A shortcut runs once; clear the action so rotating the screen doesn't start it again.
        intent.action = Intent.ACTION_MAIN
        lifecycleScope.launch {
            val ok = QuickPlay.run(this@MainActivity, what)
            if (ok) actions.playerExpanded = true
            else actions.toast("Nothing to play yet")
        }
    }

    companion object {
        const val EXTRA_OPEN_PLAYER = "com.novasec.sonara.OPEN_PLAYER"
        const val EXTRA_ROUTE = "com.novasec.sonara.ROUTE"
        const val ACTION_SHUFFLE_ALL = "com.novasec.sonara.SHUFFLE_ALL"
        const val ACTION_FAVORITES = "com.novasec.sonara.PLAY_FAVORITES"
        const val ACTION_RESUME = "com.novasec.sonara.RESUME"
        const val ACTION_SEARCH = "com.novasec.sonara.SEARCH"
    }
}
