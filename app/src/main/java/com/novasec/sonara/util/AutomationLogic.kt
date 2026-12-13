package com.novasec.sonara.util

import java.util.Calendar
import java.util.TimeZone

/** What scheduled playback starts. */
enum class ScheduleSource(val label: String) {
    RESUME("Where you left off"),
    SHUFFLE_ALL("Shuffle all songs"),
    FAVORITES("Your favorites"),
    PLAYLIST("A playlist"),
}

/** Pure helpers for the automation screen, kept apart from Android so they can be unit tested. */
object AutomationLogic {

    /** Days are a bit mask: bit 0 is Monday, bit 6 is Sunday. 0 means "once". */
    val DAY_LABELS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    const val WEEKDAYS = 0b0011111
    const val EVERY_DAY = 0b1111111

    /** Monday = 0 ... Sunday = 6, from a [Calendar.DAY_OF_WEEK] value. */
    fun dayIndex(calendarDay: Int): Int = (calendarDay + 5) % 7

    /** "07:30" or "7:30" to minutes after midnight, or null when it isn't a time. */
    fun parseTime(text: String): Int? {
        val m = Regex("""^\s*(\d{1,2})\s*[:.h]\s*(\d{2})\s*$""").find(text) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        if (h !in 0..23 || min !in 0..59) return null
        return h * 60 + min
    }

    fun formatTime(minuteOfDay: Int): String = "%02d:%02d".format(minuteOfDay / 60 % 24, minuteOfDay % 60)

    /**
     * The next time (epoch ms) at or after one minute from [now] that falls on [minuteOfDay] and,
     * when [days] isn't 0, on one of those days. Null if [minuteOfDay] is out of range.
     */
    fun nextFire(now: Long, zone: TimeZone, minuteOfDay: Int, days: Int): Long? {
        if (minuteOfDay !in 0 until 24 * 60) return null
        val cal = Calendar.getInstance(zone).apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
            set(Calendar.MINUTE, minuteOfDay % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        repeat(8) {
            val allowedDay = days == 0 || (days shr dayIndex(cal.get(Calendar.DAY_OF_WEEK)) and 1) == 1
            if (cal.timeInMillis > now + 5_000 && allowedDay) return cal.timeInMillis
            cal.add(Calendar.DAY_OF_MONTH, 1)
            // Keep the wall-clock time across daylight-saving changes.
            cal.set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
            cal.set(Calendar.MINUTE, minuteOfDay % 60)
        }
        return null
    }

    /** "Every day", "Weekdays", "Mon, Wed" or "Once". */
    fun describeDays(days: Int): String = when (days and EVERY_DAY) {
        0 -> "Once"
        EVERY_DAY -> "Every day"
        WEEKDAYS -> "Weekdays"
        0b1100000 -> "Weekends"
        else -> DAY_LABELS.filterIndexed { i, _ -> (days shr i and 1) == 1 }.joinToString(", ")
    }

    /** A short line such as "In 7 h 5 min" for the next scheduled start. */
    fun describeWait(now: Long, at: Long): String {
        val mins = ((at - now + 59_999) / 60_000).coerceAtLeast(0)
        val d = mins / (24 * 60)
        val h = mins % (24 * 60) / 60
        val m = mins % 60
        return when {
            d > 0 -> "In $d d $h h"
            h > 0 -> "In $h h $m min"
            else -> "In $m min"
        }
    }

    /** Volume for a gentle start: rises from 10% to full over [fadeMs]. */
    fun fadeInGain(elapsedMs: Long, fadeMs: Long): Float {
        if (fadeMs <= 0 || elapsedMs >= fadeMs) return 1f
        val t = (elapsedMs.coerceAtLeast(0).toFloat() / fadeMs)
        return (0.1f + 0.9f * t * t).coerceIn(0.1f, 1f)
    }

    /**
     * Android's audio device types that mean "the listener just put headphones on":
     * wired headset (3), wired headphones (4), Bluetooth A2DP (8), USB headset (22),
     * hearing aid (23), BLE headset (26).
     */
    private val HEADPHONE_TYPES = setOf(3, 4, 8, 22, 23, 26)

    fun isHeadphones(type: Int): Boolean = type in HEADPHONE_TYPES

    /** Whether playback should stop at the end of the current item for "stop after this song/queue". */
    fun pauseAtEnd(stopAfterCurrent: Boolean, stopAfterQueue: Boolean, index: Int, count: Int): Boolean =
        stopAfterCurrent || (stopAfterQueue && count > 0 && index == count - 1)
}
