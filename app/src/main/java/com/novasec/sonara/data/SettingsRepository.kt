package com.novasec.sonara.data

import com.novasec.sonara.util.ScheduleSource
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sonara_settings")

data class Settings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accent: Int = 0,
    val artworkColors: Boolean = true,
    val blurBackground: Boolean = true,
    val glassLook: Boolean = true,
    val reducedMotion: Boolean = false,
    val compactLists: Boolean = false,
    val userName: String = "",
    val minDurationSec: Int = 30,
    val includeNonMusic: Boolean = false,
    val excludedFolders: Set<String> = emptySet(),
    val resumeLastSession: Boolean = true,
    val skipSilence: Boolean = false,
    val recordHistory: Boolean = true,
    val songSort: SongSort = SongSort.TITLE,
    val songSortDesc: Boolean = false,
    val showStatsOnHome: Boolean = true,
    val sleepFadeOut: Boolean = true,
    /** Off by default: SONARA only looks lyrics up on LRCLIB after the listener allows it. */
    val lyricsOnline: Boolean = false,
    /** Speech model for auto lyrics: "tiny", "base" or "small" (downloaded only when the listener asks). */
    val autoLyricsModel: String = "base",
    /** Language the songs are sung in, as a two-letter code, or "auto" to let the model tell. */
    val autoLyricsLang: String = "auto",
    /** Seconds the end of one song overlaps the start of the next; 0 turns crossfade off. */
    val crossfadeSec: Int = 0,
    /** Keeps albums played in order seamless (live albums, DJ mixes) even when crossfade is on. */
    val crossfadeSkipAlbums: Boolean = true,
    /** Left-right balance from -1 (left only) to 1 (right only). */
    val balance: Float = 0f,
    val monoAudio: Boolean = false,
    /** Off by default: SONARA makes no network requests for music until the listener turns Discover on. */
    val onlineEnabled: Boolean = false,
    /** Pause when headphones are unplugged or Bluetooth audio drops (Android's "becoming noisy"). */
    val pauseOnDisconnect: Boolean = true,
    /** Off by default: start playing when headphones or Bluetooth audio connect while SONARA is running. */
    val resumeOnConnect: Boolean = false,
    /** Scheduled playback ("wake up to music"). */
    val scheduleEnabled: Boolean = false,
    val scheduleMinute: Int = 7 * 60,
    /** Bit 0 = Monday ... bit 6 = Sunday; 0 = once. */
    val scheduleDays: Int = 0b0011111,
    val scheduleSource: ScheduleSource = ScheduleSource.RESUME,
    val schedulePlaylistId: Long = 0L,
    val scheduleGentle: Boolean = true,
    val loaded: Boolean = false,
)

/** Saved playback session, so SONARA can pick up where the listener left off. */
data class SavedQueue(val songIds: List<Long>, val index: Int, val positionMs: Long, val shuffle: Boolean, val repeatMode: Int, val speed: Float)

class SettingsRepository(private val context: Context, scope: CoroutineScope) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val accent = intPreferencesKey("accent")
        val artworkColors = booleanPreferencesKey("artwork_colors")
        val blur = booleanPreferencesKey("blur")
        val glass = booleanPreferencesKey("glass_look")
        val reducedMotion = booleanPreferencesKey("reduced_motion")
        val compact = booleanPreferencesKey("compact")
        val userName = stringPreferencesKey("user_name")
        val minDuration = intPreferencesKey("min_duration")
        val nonMusic = booleanPreferencesKey("non_music")
        val excluded = stringSetPreferencesKey("excluded")
        val resume = booleanPreferencesKey("resume")
        val skipSilence = booleanPreferencesKey("skip_silence")
        val history = booleanPreferencesKey("history")
        val sort = stringPreferencesKey("sort")
        val sortDesc = booleanPreferencesKey("sort_desc")
        val statsHome = booleanPreferencesKey("stats_home")
        val sleepFade = booleanPreferencesKey("sleep_fade")
        val lyricsOnline = booleanPreferencesKey("lyrics_online")
        val autoModel = stringPreferencesKey("auto_lyrics_model")
        val autoLang = stringPreferencesKey("auto_lyrics_lang")
        val crossfade = intPreferencesKey("crossfade_sec")
        val crossfadeAlbums = booleanPreferencesKey("crossfade_skip_albums")
        val balance = floatPreferencesKey("balance")
        val mono = booleanPreferencesKey("mono")
        val online = booleanPreferencesKey("online_enabled")
        val pauseDisconnect = booleanPreferencesKey("pause_on_disconnect")
        val resumeConnect = booleanPreferencesKey("resume_on_connect")
        val schedOn = booleanPreferencesKey("schedule_on")
        val schedMinute = intPreferencesKey("schedule_minute")
        val schedDays = intPreferencesKey("schedule_days")
        val schedSource = stringPreferencesKey("schedule_source")
        val schedPlaylist = longPreferencesKey("schedule_playlist")
        val schedGentle = booleanPreferencesKey("schedule_gentle")
        val qIds = stringPreferencesKey("q_ids")
        val qIndex = intPreferencesKey("q_index")
        val qPos = longPreferencesKey("q_pos")
        val qShuffle = booleanPreferencesKey("q_shuffle")
        val qRepeat = intPreferencesKey("q_repeat")
        val qSpeed = floatPreferencesKey("q_speed")
    }

    val settings: StateFlow<Settings> = context.dataStore.data.map { p ->
        Settings(
            themeMode = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            accent = p[K.accent] ?: 0,
            artworkColors = p[K.artworkColors] ?: true,
            blurBackground = p[K.blur] ?: true,
            glassLook = p[K.glass] ?: true,
            reducedMotion = p[K.reducedMotion] ?: false,
            compactLists = p[K.compact] ?: false,
            userName = p[K.userName] ?: "",
            minDurationSec = p[K.minDuration] ?: 30,
            includeNonMusic = p[K.nonMusic] ?: false,
            excludedFolders = p[K.excluded] ?: emptySet(),
            resumeLastSession = p[K.resume] ?: true,
            skipSilence = p[K.skipSilence] ?: false,
            recordHistory = p[K.history] ?: true,
            songSort = p[K.sort]?.let { runCatching { SongSort.valueOf(it) }.getOrNull() } ?: SongSort.TITLE,
            songSortDesc = p[K.sortDesc] ?: false,
            showStatsOnHome = p[K.statsHome] ?: true,
            sleepFadeOut = p[K.sleepFade] ?: true,
            lyricsOnline = p[K.lyricsOnline] ?: false,
            autoLyricsModel = p[K.autoModel] ?: "base",
            autoLyricsLang = p[K.autoLang] ?: "auto",
            crossfadeSec = (p[K.crossfade] ?: 0).coerceIn(0, 12),
            crossfadeSkipAlbums = p[K.crossfadeAlbums] ?: true,
            balance = (p[K.balance] ?: 0f).coerceIn(-1f, 1f),
            monoAudio = p[K.mono] ?: false,
            onlineEnabled = p[K.online] ?: false,
            pauseOnDisconnect = p[K.pauseDisconnect] ?: true,
            resumeOnConnect = p[K.resumeConnect] ?: false,
            scheduleEnabled = p[K.schedOn] ?: false,
            scheduleMinute = (p[K.schedMinute] ?: 7 * 60).coerceIn(0, 24 * 60 - 1),
            scheduleDays = (p[K.schedDays] ?: 0b0011111) and 0b1111111,
            scheduleSource = p[K.schedSource]?.let { runCatching { ScheduleSource.valueOf(it) }.getOrNull() } ?: ScheduleSource.RESUME,
            schedulePlaylistId = p[K.schedPlaylist] ?: 0L,
            scheduleGentle = p[K.schedGentle] ?: true,
            loaded = true,
        )
    }.stateIn(scope, SharingStarted.Eagerly, Settings())

    /** Waits for the stored settings to load, then returns them. */
    suspend fun current(): Settings = settings.first { it.loaded }

    suspend fun update(block: (Settings) -> Settings) {
        context.dataStore.edit { p ->
            val cur = settings.value
            val n = block(cur)
            p[K.theme] = n.themeMode.name
            p[K.accent] = n.accent
            p[K.artworkColors] = n.artworkColors
            p[K.blur] = n.blurBackground
            p[K.glass] = n.glassLook
            p[K.reducedMotion] = n.reducedMotion
            p[K.compact] = n.compactLists
            p[K.userName] = n.userName
            p[K.minDuration] = n.minDurationSec
            p[K.nonMusic] = n.includeNonMusic
            p[K.excluded] = n.excludedFolders
            p[K.resume] = n.resumeLastSession
            p[K.skipSilence] = n.skipSilence
            p[K.history] = n.recordHistory
            p[K.sort] = n.songSort.name
            p[K.sortDesc] = n.songSortDesc
            p[K.statsHome] = n.showStatsOnHome
            p[K.sleepFade] = n.sleepFadeOut
            p[K.lyricsOnline] = n.lyricsOnline
            p[K.autoModel] = n.autoLyricsModel
            p[K.autoLang] = n.autoLyricsLang
            p[K.crossfade] = n.crossfadeSec.coerceIn(0, 12)
            p[K.crossfadeAlbums] = n.crossfadeSkipAlbums
            p[K.balance] = n.balance.coerceIn(-1f, 1f)
            p[K.mono] = n.monoAudio
            p[K.online] = n.onlineEnabled
            p[K.pauseDisconnect] = n.pauseOnDisconnect
            p[K.resumeConnect] = n.resumeOnConnect
            p[K.schedOn] = n.scheduleEnabled
            p[K.schedMinute] = n.scheduleMinute.coerceIn(0, 24 * 60 - 1)
            p[K.schedDays] = n.scheduleDays and 0b1111111
            p[K.schedSource] = n.scheduleSource.name
            p[K.schedPlaylist] = n.schedulePlaylistId
            p[K.schedGentle] = n.scheduleGentle
        }
    }

    suspend fun saveQueue(q: SavedQueue) {
        context.dataStore.edit { p ->
            p[K.qIds] = q.songIds.joinToString(",")
            p[K.qIndex] = q.index
            p[K.qPos] = q.positionMs
            p[K.qShuffle] = q.shuffle
            p[K.qRepeat] = q.repeatMode
            p[K.qSpeed] = q.speed
        }
    }

    suspend fun savePosition(index: Int, positionMs: Long) {
        context.dataStore.edit { p ->
            p[K.qIndex] = index
            p[K.qPos] = positionMs
        }
    }

    suspend fun loadQueue(): SavedQueue? {
        val p = context.dataStore.data.first()
        val ids = p[K.qIds]?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()
        if (ids.isEmpty()) return null
        return SavedQueue(ids, p[K.qIndex] ?: 0, p[K.qPos] ?: 0L, p[K.qShuffle] ?: false, p[K.qRepeat] ?: 0, p[K.qSpeed] ?: 1f)
    }
}
