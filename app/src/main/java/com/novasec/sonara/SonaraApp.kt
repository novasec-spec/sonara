package com.novasec.sonara

import android.app.Application
import android.content.Context
import com.novasec.sonara.data.LibraryRepository
import com.novasec.sonara.data.SettingsRepository
import com.novasec.sonara.data.UserDataRepository
import com.novasec.sonara.data.db.SonaraDatabase
import com.novasec.sonara.playback.PlayerConnection
import com.novasec.sonara.ui.components.ArtworkLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class SonaraApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings = SettingsRepository(context, scope)
    val db = SonaraDatabase.create(context)
    val library = LibraryRepository(context, settings, scope)
    val userData = UserDataRepository(db, scope)
    val artwork = ArtworkLoader(context)
    val player = PlayerConnection(context, library, scope)
}

val Context.container: AppContainer get() = (applicationContext as SonaraApp).container
