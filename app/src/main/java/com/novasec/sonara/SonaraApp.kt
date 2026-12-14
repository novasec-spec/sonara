package com.novasec.sonara

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import android.content.Context
import com.novasec.sonara.data.EqRepository
import com.novasec.sonara.data.LibraryRepository
import com.novasec.sonara.data.LyricsRepository
import com.novasec.sonara.data.OnlineRepository
import com.novasec.sonara.data.SettingsRepository
import com.novasec.sonara.data.TagEditor
import com.novasec.sonara.data.UserDataRepository
import com.novasec.sonara.data.db.SonaraDatabase
import com.novasec.sonara.playback.PlayerConnection
import com.novasec.sonara.ui.components.ArtworkLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SonaraApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Keep the scheduled playback alarm in step with the settings (it's cleared on app updates).
        container.scope.launch {
            com.novasec.sonara.playback.PlaySchedule.sync(this@SonaraApp, container.settings.current())
        }
    }
}

class AppContainer(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings = SettingsRepository(context, scope)
    val eq = EqRepository(context, scope)
    val db = SonaraDatabase.create(context)
    val library = LibraryRepository(context, settings, scope)
    val userData = UserDataRepository(db, scope)
    val artwork = ArtworkLoader(context)
    val lyrics = LyricsRepository(context)
    val tagEditor = TagEditor(context)
    val online = OnlineRepository(context, settings, library, scope)
    val player = PlayerConnection(context, library, online, scope)
    val autoLyrics = com.novasec.sonara.auto.AutoLyricsEngine(context, lyrics, settings, scope)

    init {
        // Load the library at start when access is already granted; otherwise the permission
        // screen starts the first scan once the user allows it.
        if (hasAudioPermission(context)) scope.launch { library.ensureLoaded() }
    }
}

fun hasAudioPermission(context: Context): Boolean {
    val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
}

val Context.container: AppContainer get() = (applicationContext as SonaraApp).container
