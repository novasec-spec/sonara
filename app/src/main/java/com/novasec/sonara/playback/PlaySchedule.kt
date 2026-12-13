package com.novasec.sonara.playback

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.novasec.sonara.container
import com.novasec.sonara.data.Settings
import com.novasec.sonara.ui.MainActivity
import com.novasec.sonara.util.AutomationLogic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.TimeZone

/**
 * Scheduled playback ("wake up to music"). It uses Android's alarm clock, so the start is on
 * time even in battery saving, and the phone shows the alarm icon while one is set.
 * Android 12 and newer ask the listener to allow SONARA to set alarms first.
 */
object PlaySchedule {
    private const val TAG = "SonaraAutomation"
    const val ACTION_FIRE = "com.novasec.sonara.automation.PLAY"

    fun canSchedule(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }

    /** The time of the next start, or null when nothing is scheduled. */
    fun next(settings: Settings, now: Long = System.currentTimeMillis()): Long? =
        if (!settings.scheduleEnabled) null
        else AutomationLogic.nextFire(now, TimeZone.getDefault(), settings.scheduleMinute, settings.scheduleDays)

    /** Sets or clears the alarm so it matches [settings]. Returns the time set, if any. */
    fun sync(context: Context, settings: Settings): Long? {
        val app = context.applicationContext
        val am = app.getSystemService(AlarmManager::class.java) ?: return null
        val operation = fireIntent(app)
        am.cancel(operation)
        val at = next(settings) ?: return null.also { Log.i(TAG, "Schedule off") }
        if (!canSchedule(app)) {
            Log.w(TAG, "Schedule on, but SONARA isn't allowed to set alarms")
            return null
        }
        val show = PendingIntent.getActivity(
            app, 61,
            Intent(app, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, "settings/automation")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return runCatching {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), operation)
            Log.i(TAG, "Scheduled playback set for $at")
            at
        }.onFailure { Log.w(TAG, "Couldn't set the alarm", it) }.getOrNull()
    }

    private fun fireIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 60,
        Intent(context, ScheduledPlayReceiver::class.java).setAction(ACTION_FIRE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Starts the scheduled music, then sets the next alarm (or turns a one-time schedule off). */
    suspend fun fire(context: Context) {
        val app = context.applicationContext
        val c = app.container
        val s = c.settings.current()
        if (!s.scheduleEnabled) return
        val ok = runCatching {
            QuickPlay.run(app, QuickPlay.from(s.scheduleSource), s.schedulePlaylistId, gentle = s.scheduleGentle)
        }.onFailure { Log.w(TAG, "Scheduled playback failed", it) }.getOrDefault(false)
        Log.i(TAG, "Scheduled playback fired: started=$ok source=${s.scheduleSource}")
        if (s.scheduleDays == 0) {
            c.settings.update { it.copy(scheduleEnabled = false) }
        }
        sync(app, c.settings.current())
    }
}

class ScheduledPlayReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PlaySchedule.ACTION_FIRE) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                PlaySchedule.fire(context)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Alarms are cleared when the phone restarts, the app updates or the clock changes; this sets them again. */
class ScheduleRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                PlaySchedule.sync(context, context.applicationContext.container.settings.current())
            } finally {
                pending.finish()
            }
        }
    }
}
