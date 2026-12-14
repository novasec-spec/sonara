package com.novasec.sonara.auto

import android.util.Log

/**
 * The on-device speech-to-text engine (whisper.cpp, MIT licence), reached through JNI.
 * Nothing leaves the phone: audio goes in, text with times comes out.
 */
object WhisperNative {
    /** False when the native library couldn't load on this phone (it then can't make auto lyrics). */
    val available: Boolean by lazy {
        runCatching { System.loadLibrary("sonara_whisper"); true }
            .onFailure { Log.w("SonaraAutoLyrics", "speech engine unavailable", it) }
            .getOrDefault(false)
    }

    /** Loads a model file; returns a handle, or 0 if the file isn't a usable model. */
    /** [alignmentHeads]: 1 tiny, 2 base, 3 small (turns on DTW word timing), 0 off. */
    external fun init(modelPath: String, alignmentHeads: Int): Long
    external fun free(handle: Long)
    /** 0 to 100 while [transcribe] runs. */
    external fun progress(handle: Long): Int
    /** Asks a running [transcribe] to stop; it then returns null. */
    external fun cancel(handle: Long)
    external fun systemInfo(): String
    /** 16 kHz mono audio in, JSON (UTF-8 bytes) out; null if cancelled or failed. */
    external fun transcribe(handle: Long, pcm: FloatArray, threads: Int, language: String, prompt: String?): ByteArray?
}
