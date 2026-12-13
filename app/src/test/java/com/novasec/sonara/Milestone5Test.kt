package com.novasec.sonara

import com.novasec.sonara.util.AutomationLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class Milestone5Test {
    private val nairobi = TimeZone.getTimeZone("Africa/Nairobi")

    private fun at(zone: TimeZone, y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        Calendar.getInstance(zone).apply { clear(); set(y, mo - 1, d, h, mi, 0) }.timeInMillis

    @Test fun parsesTimes() {
        assertEquals(7 * 60 + 30, AutomationLogic.parseTime("07:30"))
        assertEquals(7 * 60 + 5, AutomationLogic.parseTime(" 7.05 "))
        assertEquals(23 * 60 + 59, AutomationLogic.parseTime("23:59"))
        assertNull(AutomationLogic.parseTime("24:00"))
        assertNull(AutomationLogic.parseTime("7:3"))
        assertNull(AutomationLogic.parseTime("seven"))
        assertEquals("07:05", AutomationLogic.formatTime(7 * 60 + 5))
    }

    @Test fun onceFiresTodayOrTomorrow() {
        // Sunday 13 Dec 2026, 19:30 in Nairobi
        val now = at(nairobi, 2026, 12, 13, 19, 30)
        assertEquals(at(nairobi, 2026, 12, 13, 21, 0), AutomationLogic.nextFire(now, nairobi, 21 * 60, 0))
        assertEquals(at(nairobi, 2026, 12, 14, 7, 0), AutomationLogic.nextFire(now, nairobi, 7 * 60, 0))
        // The same minute counts as passed
        assertEquals(at(nairobi, 2026, 12, 14, 19, 30), AutomationLogic.nextFire(now, nairobi, 19 * 60 + 30, 0))
    }

    @Test fun weekdaysSkipTheWeekend() {
        // Friday 18 Dec 2026 at 08:00, alarm at 07:00 on weekdays -> Monday 21 Dec
        val now = at(nairobi, 2026, 12, 18, 8, 0)
        assertEquals(at(nairobi, 2026, 12, 21, 7, 0), AutomationLogic.nextFire(now, nairobi, 7 * 60, AutomationLogic.WEEKDAYS))
        // Saturday only (bit 5)
        assertEquals(at(nairobi, 2026, 12, 19, 7, 0), AutomationLogic.nextFire(now, nairobi, 7 * 60, 1 shl 5))
    }

    @Test fun keepsWallClockAcrossDaylightSaving() {
        val berlin = TimeZone.getTimeZone("Europe/Berlin")
        // Saturday 27 Mar 2027 at 12:00; clocks go forward on Sunday 28 Mar
        val now = at(berlin, 2027, 3, 27, 12, 0)
        val next = AutomationLogic.nextFire(now, berlin, 7 * 60, 1 shl 0)!! // Monday
        val cal = Calendar.getInstance(berlin).apply { timeInMillis = next }
        assertEquals(29, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(7, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, cal.get(Calendar.MINUTE))
    }

    @Test fun rejectsBadMinutes() {
        assertNull(AutomationLogic.nextFire(0L, nairobi, 24 * 60, 0))
        assertNull(AutomationLogic.nextFire(0L, nairobi, -1, 0))
    }

    @Test fun describesDays() {
        assertEquals("Once", AutomationLogic.describeDays(0))
        assertEquals("Every day", AutomationLogic.describeDays(AutomationLogic.EVERY_DAY))
        assertEquals("Weekdays", AutomationLogic.describeDays(AutomationLogic.WEEKDAYS))
        assertEquals("Weekends", AutomationLogic.describeDays(0b1100000))
        assertEquals("Mon, Wed", AutomationLogic.describeDays(0b0000101))
    }

    @Test fun dayIndexStartsOnMonday() {
        assertEquals(0, AutomationLogic.dayIndex(Calendar.MONDAY))
        assertEquals(6, AutomationLogic.dayIndex(Calendar.SUNDAY))
    }

    @Test fun describesWait() {
        assertEquals("In 5 min", AutomationLogic.describeWait(0, 5 * 60_000L))
        assertEquals("In 7 h 5 min", AutomationLogic.describeWait(0, (7 * 60 + 5) * 60_000L))
        assertEquals("In 2 d 3 h", AutomationLogic.describeWait(0, (51 * 60) * 60_000L))
    }

    @Test fun gentleStartRises() {
        assertEquals(0.1f, AutomationLogic.fadeInGain(0, 30_000), 0.001f)
        assertTrue(AutomationLogic.fadeInGain(15_000, 30_000) < AutomationLogic.fadeInGain(25_000, 30_000))
        assertEquals(1f, AutomationLogic.fadeInGain(30_000, 30_000), 0.001f)
        assertEquals(1f, AutomationLogic.fadeInGain(5, 0), 0.001f)
    }

    @Test fun headphoneTypes() {
        assertTrue(AutomationLogic.isHeadphones(8))  // Bluetooth A2DP
        assertTrue(AutomationLogic.isHeadphones(3))  // wired headset
        assertFalse(AutomationLogic.isHeadphones(2)) // built-in speaker
        assertFalse(AutomationLogic.isHeadphones(7)) // Bluetooth SCO (calls)
    }

    @Test fun pausesAtTheEndOfTheQueueOnly() {
        assertTrue(AutomationLogic.pauseAtEnd(true, false, 0, 5))
        assertFalse(AutomationLogic.pauseAtEnd(false, true, 3, 5))
        assertTrue(AutomationLogic.pauseAtEnd(false, true, 4, 5))
        assertFalse(AutomationLogic.pauseAtEnd(false, true, 0, 0))
    }
}
