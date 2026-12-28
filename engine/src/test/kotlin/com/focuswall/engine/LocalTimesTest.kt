package com.focuswall.engine

import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId

class LocalTimesTest {
    private fun time(days: Set<Int>, vararg i: Pair<Int, Int>) = Condition.Time(days, i.map { Interval(it.first * 60, it.second * 60) })
    private val all = (1..7).toSet()

    @Test fun startIsInclusiveAndEndExclusive() {
        val c = time(setOf(1), 9 to 17)
        assertNull(LocalTimes.activeUntil(c, at("2026-03-02T08:59:59"), UTC))
        assertEquals(at("2026-03-02T17:00"), LocalTimes.activeUntil(c, at("2026-03-02T09:00"), UTC))
        assertNull(LocalTimes.activeUntil(c, at("2026-03-02T17:00"), UTC))
        assertNull(LocalTimes.activeUntil(c, at("2026-03-03T10:00"), UTC))
    }

    @Test fun overnightBelongsToTheStartingDay() {
        val c = time(setOf(1), 22 to 6)
        assertNotNull(LocalTimes.activeUntil(c, at("2026-03-02T23:00"), UTC))
        assertEquals(at("2026-03-03T06:00"), LocalTimes.activeUntil(c, at("2026-03-03T05:59"), UTC))
        assertNull(LocalTimes.activeUntil(c, at("2026-03-02T05:00"), UTC))
        assertNull(LocalTimes.activeUntil(c, at("2026-03-03T23:00"), UTC))
    }

    @Test fun touchingIntervalsAreJoined() {
        assertEquals(at("2026-03-02T15:00"), LocalTimes.activeUntil(time(setOf(1), 9 to 12, 12 to 15), at("2026-03-02T10:00"), UTC))
        assertEquals(at("2026-03-03T06:00"), LocalTimes.activeUntil(time(setOf(1, 2), 20 to 24, 0 to 6), at("2026-03-02T21:00"), UTC))
    }

    @Test fun equalStartAndEndMeansWholeDay() {
        assertEquals(at("2026-03-03T09:00"), LocalTimes.activeUntil(time(setOf(1), 9 to 9), at("2026-03-02T10:00"), UTC))
        assertEquals(Long.MAX_VALUE, LocalTimes.activeUntil(time(all, 0 to 0), at("2026-03-02T10:00"), UTC))
    }

    @Test fun nextStartFindsTheFollowingWeek() {
        val c = time(setOf(1), 9 to 10)
        assertEquals(at("2026-03-02T09:00"), LocalTimes.nextStart(c, at("2026-03-02T08:00"), UTC))
        assertEquals(at("2026-03-09T09:00"), LocalTimes.nextStart(c, at("2026-03-02T09:00"), UTC))
        assertNull(LocalTimes.nextStart(time(emptySet(), 9 to 10), at("2026-03-02T09:00"), UTC))
    }

    @Test fun daylightSavingKeepsWallClockTimes() {
        val ny = ZoneId.of("America/New_York") // clocks go forward on 2026-03-08 at 02:00
        val c = time(setOf(6), 22 to 6)
        assertEquals(at("2026-03-08T06:00", ny), LocalTimes.activeUntil(c, at("2026-03-07T23:00", ny), ny))
        assertEquals(7 * HOUR, at("2026-03-08T06:00", ny) - at("2026-03-07T22:00", ny))
    }

    @Test fun beginningOfDayShiftsTheLogicalDay() {
        assertEquals(at("2026-03-01T04:00"), LocalTimes.dayStart(at("2026-03-02T03:59"), UTC, 4))
        assertEquals(at("2026-03-02T04:00"), LocalTimes.dayStart(at("2026-03-02T04:00"), UTC, 4))
        assertEquals(at("2026-03-02T04:00"), LocalTimes.nextDayStart(at("2026-03-02T03:59"), UTC, 4))
    }

    @Test fun hourStartRespectsHalfHourZones() {
        val india = ZoneId.of("Asia/Kolkata")
        assertEquals(at("2026-03-02T10:00", india), LocalTimes.hourStart(at("2026-03-02T10:45", india), india))
    }
}
