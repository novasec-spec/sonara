package com.novasec.sonara.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novasec.sonara.container
import com.novasec.sonara.ui.components.UiActions
import com.novasec.sonara.ui.theme.SonaraTheme

class MainActivity : ComponentActivity() {

    private val actions = UiActions()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) == true) actions.playerExpanded = true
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
        if (intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)) actions.playerExpanded = true
    }

    companion object {
        const val EXTRA_OPEN_PLAYER = "com.novasec.sonara.OPEN_PLAYER"
    }
}
