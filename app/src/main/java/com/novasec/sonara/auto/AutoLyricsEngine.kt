package com.novasec.sonara.auto

import android.content.Context
import android.util.Log
import com.novasec.sonara.BuildConfig
import com.novasec.sonara.data.LyricsRepository
import com.novasec.sonara.data.SettingsRepository
import com.novasec.sonara.data.Song
import com.novasec.sonara.util.AutoLyricsLogic
import com.novasec.sonara.util.HeardSegment
import com.novasec.sonara.util.HeardToken
import com.novasec.sonara.util.Lrc
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.cancellation.CancellationException

/**
 * Auto lyrics: listens to a song with an on-device speech model and either writes out the words it
 * hears ([Mode.HEAR]) or gives times to lyrics you already have ([Mode.SYNC]). One song at a time.
 * The model is downloaded once, only when the listener asks; the music itself never leaves the phone.
 */
class AutoLyricsEngine(
    private val context: Context,
    private val lyrics: LyricsRepository,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {
    enum class Mode { HEAR, SYNC }

    enum class Stage(val label: String) {
        READING("Reading the song"),
        LISTENING("Listening for the words"),
        LINING_UP("Lining the lyrics up"),
    }

    sealed interface State {
        data object Idle : State
        data class Downloading(val songId: Long, val model: SpeechModel, val done: Long) : State
        data class Working(val songId: Long, val title: String, val mode: Mode, val stage: Stage, val percent: Int) : State
        data class Finished(val songId: Long, val mode: Mode, val ok: Boolean, val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private var job: Job? = null
    @Volatile private var handle = 0L
    @Volatile private var cancelled = false

    val available: Boolean get() = WhisperNative.available

    private val modelDir get() = File(context.filesDir, "speech").apply { mkdirs() }
    fun modelFile(m: SpeechModel) = File(modelDir, m.file)
    fun isDownloaded(m: SpeechModel) = modelFile(m).length() == m.bytes
    fun downloaded(): List<SpeechModel> = SpeechModels.all.filter { isDownloaded(it) }
    fun busy(): Boolean = job?.isActive == true

    fun deleteModels() {
        modelDir.listFiles()?.forEach { it.delete() }
    }

    /** Forget a finished job's message (after it has been shown). */
    fun dismiss() {
        if (_state.value is State.Finished) _state.value = State.Idle
    }

    fun cancel() {
        cancelled = true
        handle.takeIf { it != 0L }?.let { WhisperNative.cancel(it) }
        job?.cancel()
    }

    /**
     * Starts a job. [plainLines] are the lyrics to time in [Mode.SYNC]. Returns false when another
     * song is already being worked on, or the speech engine can't run on this phone.
     */
    fun start(song: Song, mode: Mode, plainLines: List<String> = emptyList()): Boolean {
        if (busy() || !available) return false
        cancelled = false
        job = scope.launch(Dispatchers.Default) {
            val started = System.currentTimeMillis()
            try {
                val s = settings.current()
                val model = SpeechModels.byId(s.autoLyricsModel)
                if (!isDownloaded(model)) download(song, model)
                _state.value = State.Working(song.id, song.title, mode, Stage.READING, 0)
                val pcm = AudioDecoder.decode(context, song.uri, MAX_MS, { f ->
                    _state.value = State.Working(song.id, song.title, mode, Stage.READING, (f * 100).toInt())
                }, { cancelled })
                Log.i(TAG, "decoded ${song.title}: ${pcm.size / AudioDecoder.RATE} s of audio")
                _state.value = State.Working(song.id, song.title, mode, Stage.LISTENING, 0)
                // No prompt, even when timing known lyrics: with one the model crams several lines into
                // one stretch and its times get worse (checked on GitHub's servers with the test songs).
                val raw = transcribe(song, mode, model, pcm, s.autoLyricsLang, null)
                val segments = AutoLyricsLogic.snapToOnsets(raw, AutoLyricsLogic.frameEnergy(pcm, AudioDecoder.RATE))
                when (mode) {
                    Mode.HEAR -> {
                        val result = AutoLyricsLogic.buildLyrics(segments)
                        if (result.isEmpty) {
                            finish(song, mode, false, "No words could be heard in this song. It may be instrumental.")
                        } else {
                            lyrics.saveAuto(song, result)
                            logLines(song, result.lines.map { it.timeMs to it.text })
                            finish(song, mode, true, "Lyrics made from the song")
                        }
                    }
                    Mode.SYNC -> {
                        _state.value = State.Working(song.id, song.title, mode, Stage.LINING_UP, 100)
                        val heard = AutoLyricsLogic.allWords(segments, keepQuiet = true)
                        Log.i(TAG, "heard for ${song.title}: " + heard.take(80).joinToString(" ") { "${it.text}@${it.startMs}" })
                        val aligned = AutoLyricsLogic.align(plainLines, heard, song.durationMs)
                        if (aligned == null) {
                            Log.i(TAG, "sync failed for ${song.title}: heard ${heard.size} words")
                            finish(song, mode, false, "Couldn't match these lyrics to the singing. You can time them by tapping along instead.")
                        } else {
                            lyrics.saveAligned(song, com.novasec.sonara.util.Lyrics(aligned.lines, synced = true))
                            Log.i(TAG, "sync coverage ${(aligned.coverage * 100).toInt()}% for ${song.title}")
                            logLines(song, aligned.lines.map { it.timeMs to it.text })
                            finish(song, mode, true, "Lyrics timed to the song")
                        }
                    }
                }
                Log.i(TAG, "done in ${(System.currentTimeMillis() - started) / 1000} s, model ${model.id}")
            } catch (e: CancellationException) {
                _state.value = State.Idle
            } catch (e: InterruptedException) {
                _state.value = State.Idle
            } catch (e: AudioDecoder.Failed) {
                Log.w(TAG, "decode failed: ${e.message}")
                finish(song, mode, false, if (e.message == "too long") "This song is too long for auto lyrics (the limit is 20 minutes)." else "SONARA couldn't read this song's audio.")
            } catch (e: DownloadFailed) {
                Log.w(TAG, "model download failed: ${e.message}")
                finish(song, mode, false, e.message ?: "Couldn't download the speech model.")
            } catch (e: Exception) {
                Log.w(TAG, "auto lyrics failed", e)
                finish(song, mode, false, if (cancelled) "Stopped" else "Auto lyrics didn't work for this song.")
            }
        }
        return true
    }

    private fun finish(song: Song, mode: Mode, ok: Boolean, message: String) {
        Log.i(TAG, "finished ${song.title}: ok=$ok $message")
        _state.value = State.Finished(song.id, mode, ok, message)
        // Say so wherever the listener is, even if another song is playing by now.
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(context, "${song.title}: $message", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun logLines(song: Song, lines: List<Pair<Long, String>>) {
        Log.i(TAG, "lyrics for ${song.title}: ${lines.size} lines")
        lines.take(40).forEach { (t, text) -> Log.i(TAG, "line [${Lrc.stamp(t)}] $text") }
    }

    private suspend fun transcribe(song: Song, mode: Mode, model: SpeechModel, pcm: FloatArray, lang: String, prompt: String?): List<HeardSegment> {
        val h = withContext(Dispatchers.IO) { WhisperNative.init(modelFile(model).absolutePath, when (model.id) { "tiny" -> 1; "base" -> 2; "small" -> 3; else -> 0 }) }
        if (h == 0L) {
            // A damaged file: remove it so the next try downloads it again.
            modelFile(model).delete()
            throw DownloadFailed("The speech model file was damaged. Try again to download it again.")
        }
        handle = h
        try {
            if (cancelled) throw InterruptedException()
            val cores = Runtime.getRuntime().availableProcessors()
            val threads = when { cores >= 6 -> 4; cores >= 3 -> cores - 1; else -> cores.coerceAtLeast(1) }
            Log.i(TAG, "transcribing ${song.title} with ${model.id}, $threads threads, language $lang")
            val watcher = scope.launch(Dispatchers.Default) {
                while (isActive) {
                    delay(700)
                    val p = WhisperNative.progress(h)
                    val cur = _state.value
                    if (cur is State.Working && cur.songId == song.id && cur.stage == Stage.LISTENING) _state.value = cur.copy(percent = p.coerceIn(0, 99))
                }
            }
            val bytes = try {
                WhisperNative.transcribe(h, pcm, threads, lang, prompt)
            } finally {
                watcher.cancel()
            }
            if (bytes == null) {
                if (cancelled) throw InterruptedException()
                throw IllegalStateException("speech engine failed")
            }
            return parse(bytes)
        } finally {
            handle = 0L
            WhisperNative.free(h)
        }
    }

    private class DownloadFailed(message: String) : Exception(message)

    private suspend fun download(song: Song, model: SpeechModel) = withContext(Dispatchers.IO) {
        val dest = modelFile(model)
        val part = File(dest.path + ".part")
        part.delete()
        _state.value = State.Downloading(song.id, model, 0)
        val conn = try {
            (URL(model.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "SONARA/${BuildConfig.VERSION_NAME} (Android music player)")
            }
        } catch (e: Exception) { throw DownloadFailed("Couldn't reach the download server. Check your connection.") }
        try {
            val code = try { conn.responseCode } catch (e: Exception) { throw DownloadFailed("Couldn't reach the download server. Check your connection.") }
            if (code != 200) throw DownloadFailed("The download server answered with error $code. Try again later.")
            val digest = MessageDigest.getInstance("SHA-256")
            var done = 0L
            var lastShown = 0L
            conn.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (cancelled) throw InterruptedException()
                        val n = try { input.read(buf) } catch (e: Exception) { throw DownloadFailed("The download stopped part way. Check your connection and try again.") }
                        if (n < 0) break
                        output.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        if (done - lastShown > 512 * 1024) { lastShown = done; _state.value = State.Downloading(song.id, model, done) }
                    }
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (done != model.bytes || sha != model.sha256) {
                part.delete()
                throw DownloadFailed("The downloaded model didn't match what was expected, so SONARA didn't keep it. Try again.")
            }
            if (!part.renameTo(dest)) throw DownloadFailed("Couldn't save the speech model. Is the phone's storage full?")
            Log.i(TAG, "downloaded ${model.file} (${model.bytes} bytes, checked)")
        } finally {
            conn.disconnect()
            if (!dest.exists()) part.delete()
        }
    }

    companion object {
        const val TAG = "SonaraAutoLyrics"
        private const val MAX_MS = 20 * 60_000L

        /** Reads the engine's JSON (strings come hex-encoded, so letters split across tokens survive). */
        fun parse(bytes: ByteArray): List<HeardSegment> {
            val root = JSONObject(String(bytes, Charsets.UTF_8))
            val segs = root.optJSONArray("segments") ?: return emptyList()
            val out = ArrayList<HeardSegment>()
            for (i in 0 until segs.length()) {
                val s = segs.getJSONObject(i)
                val tokens = s.optJSONArray("tokens")
                val toks = ArrayList<HeardToken>()
                if (tokens != null) for (j in 0 until tokens.length()) {
                    val t = tokens.getJSONObject(j)
                    toks += HeardToken(unhex(t.optString("h")), t.optLong("t0"), t.optLong("t1"), t.optLong("d", -1))
                }
                val text = String(unhex(s.optString("h")), Charsets.UTF_8)
                out += HeardSegment(s.optLong("t0"), s.optLong("t1"), text, s.optDouble("nsp", 0.0).toFloat(), AutoLyricsLogic.wordsFromTokens(toks))
            }
            return out
        }

        fun unhex(h: String): ByteArray {
            val out = ByteArray(h.length / 2)
            for (i in out.indices) out[i] = ((Character.digit(h[i * 2], 16) shl 4) or Character.digit(h[i * 2 + 1], 16)).toByte()
            return out
        }
    }
}
