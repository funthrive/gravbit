package cn.funthrive.gravbit.ui

import cn.funthrive.gravbit.net.Meta
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class StatusCapsTest {
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int): Long =
        LocalDateTime.of(y, m, d, h, min).atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()

    @Test
    fun peakBoundariesWeekday() {
        // 2026-11-24 is Tuesday
        assertFalse(isPeakAt(at(2026, 11, 24, 8, 59)))
        assertTrue(isPeakAt(at(2026, 11, 24, 9, 0)))
        assertTrue(isPeakAt(at(2026, 11, 24, 11, 59)))
        assertFalse(isPeakAt(at(2026, 11, 24, 12, 0)))
        assertFalse(isPeakAt(at(2026, 11, 24, 13, 59)))
        assertTrue(isPeakAt(at(2026, 11, 24, 14, 0)))
        assertTrue(isPeakAt(at(2026, 11, 24, 17, 59)))
        assertFalse(isPeakAt(at(2026, 11, 24, 18, 0)))
    }

    @Test
    fun weekendIsOffPeak() {
        assertFalse(isPeakAt(at(2026, 11, 28, 10, 0))) // Saturday
        assertFalse(isPeakAt(at(2026, 11, 29, 15, 0))) // Sunday
    }

    @Test
    fun serverScheduleSupportsSundayAndDisabledPeak() {
        val sunday = Meta.parseSchedule(JSONObject("""{"tz":"Asia/Shanghai","days":[0],"windows":[["09:00","12:00"]]}"""))
        assertTrue(Meta.isPeakAt(at(2026, 11, 29, 10, 0), sunday))
        assertFalse(Meta.isPeakAt(at(2026, 11, 30, 10, 0), sunday))

        val noDays = Meta.parseSchedule(JSONObject("""{"tz":"Asia/Shanghai","days":[],"windows":[["09:00","12:00"]]}"""))
        val noWindows = Meta.parseSchedule(JSONObject("""{"tz":"Asia/Shanghai","days":[1],"windows":[]}"""))
        assertFalse(Meta.isPeakAt(at(2026, 11, 30, 10, 0), noDays))
        assertFalse(Meta.isPeakAt(at(2026, 11, 30, 10, 0), noWindows))
    }

    @Test
    fun customScheduleAndTimezone() {
        val schedule = Meta.PeakSchedule(
            tz = "UTC",
            days = setOf(1),
            windows = listOf(Meta.PeakWindow(10 * 60, 11 * 60)),
        )
        // Monday 2026-11-23 10:30 UTC
        val t = java.time.LocalDateTime.of(2026, 11, 23, 10, 30)
            .atZone(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        assertTrue(Meta.isPeakAt(t, schedule))
        // Tuesday same time is not in days
        assertFalse(Meta.isPeakAt(t + 24L * 60 * 60 * 1000, schedule))
    }

    @Test
    fun nextBoundarySkipsToWindowAndWeekend() {
        val schedule = Meta.PeakSchedule(
            tz = "UTC",
            days = setOf(1, 2, 3, 4, 5),
            windows = listOf(Meta.PeakWindow(9 * 60, 12 * 60), Meta.PeakWindow(14 * 60, 18 * 60)),
        )
        fun ts(y: Int, mo: Int, d: Int, h: Int, mi: Int) =
            LocalDateTime.of(y, mo, d, h, mi).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
        // Monday 08:30 -> 09:00
        assertEquals(ts(2026, 11, 23, 9, 0), Meta.nextPeakBoundaryMs(ts(2026, 11, 23, 8, 30), schedule))
        // Monday 12:30 -> 14:00
        assertEquals(ts(2026, 11, 23, 14, 0), Meta.nextPeakBoundaryMs(ts(2026, 11, 23, 12, 30), schedule))
        // Friday 19:00 -> Saturday 00:00 (weekend day boundary)
        assertEquals(ts(2026, 11, 28, 0, 0), Meta.nextPeakBoundaryMs(ts(2026, 11, 27, 19, 0), schedule))
    }
}
