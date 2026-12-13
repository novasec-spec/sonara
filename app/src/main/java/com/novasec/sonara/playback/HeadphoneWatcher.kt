package com.novasec.sonara.playback

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.novasec.sonara.util.AutomationLogic

/**
 * Tells [PlaybackService] when headphones or Bluetooth audio connect. Android reports every
 * device that is already connected when the callback is registered, so those first reports
 * are ignored. It only works while SONARA's player service is running.
 */
class HeadphoneWatcher(context: Context, private val onConnected: () -> Unit) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private var startedAt = 0L

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            if (SystemClock.elapsedRealtime() - startedAt < IGNORE_MS) return
            if (added.any { it.isSink && AutomationLogic.isHeadphones(it.type) }) {
                // Bluetooth reports the device a moment before audio is routed to it.
                handler.postDelayed({ onConnected() }, ROUTE_DELAY_MS)
            }
        }
    }

    fun start() {
        startedAt = SystemClock.elapsedRealtime()
        runCatching { audio.registerAudioDeviceCallback(callback, handler) }
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        runCatching { audio.unregisterAudioDeviceCallback(callback) }
    }

    private companion object {
        const val IGNORE_MS = 1_500L
        const val ROUTE_DELAY_MS = 1_200L
    }
}
