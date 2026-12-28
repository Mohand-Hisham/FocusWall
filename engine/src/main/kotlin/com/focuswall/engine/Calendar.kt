package com.focuswall.engine

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/** Local-time arithmetic that stays correct over daylight saving changes. */
object LocalTimes {
    fun at(date: LocalDate, minutes: Int, zone: ZoneId): Long =
        date.plusDays((minutes / 1440).toLong())
            .atTime((minutes % 1440) / 60, minutes % 60)
            .atZone(zone).toInstant().toEpochMilli()

    fun hourStart(now: Long, zone: ZoneId): Long =
        ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), zone).truncatedTo(ChronoUnit.HOURS).toInstant().toEpochMilli()

    /** The logical date: before the configured beginning of day it is still yesterday. */
    fun logicalDate(now: Long, zone: ZoneId, dayStartHour: Int): LocalDate {
        val local = Instant.ofEpochMilli(now).atZone(zone)
        return if (local.hour < dayStartHour) local.toLocalDate().minusDays(1) else local.toLocalDate()
    }

    fun dayStart(date: LocalDate, zone: ZoneId, dayStartHour: Int): Long = at(date, dayStartHour * 60, zone)

    fun dayStart(now: Long, zone: ZoneId, dayStartHour: Int): Long =
        dayStart(logicalDate(now, zone, dayStartHour), zone, dayStartHour)

    fun nextDayStart(now: Long, zone: ZoneId, dayStartHour: Int): Long =
        dayStart(logicalDate(now, zone, dayStartHour).plusDays(1), zone, dayStartHour)

    private fun span(date: LocalDate, interval: Interval, zone: ZoneId): LongRange {
        val start = at(date, interval.start, zone)
        val end = at(date, if (interval.end <= interval.start) interval.end + 1440 else interval.end, zone)
        return start until end
    }

    /**
     * If the condition holds at [now], returns when it stops holding, joining intervals that touch or overlap.
     * [Long.MAX_VALUE] means it never stops. Returns null when the condition does not hold.
     */
    fun activeUntil(condition: Condition.Time, now: Long, zone: ZoneId): Long? {
        var end = endAt(condition, now, zone) ?: return null
        val horizon = now + 8 * DAY
        while (true) {
            if (end > horizon) return Long.MAX_VALUE
            end = endAt(condition, end, zone) ?: return end
        }
    }

    private fun endAt(condition: Condition.Time, now: Long, zone: ZoneId): Long? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        var best: Long? = null
        for (offset in -1L..0L) {
            val date = today.plusDays(offset)
            if (date.dayOfWeek.value !in condition.days) continue
            for (interval in condition.intervals) {
                val span = span(date, interval, zone)
                if (now in span) best = maxOf(best ?: 0, span.last + 1)
            }
        }
        return best
    }

    /** The next moment after [now] at which an interval starts, or null when there is none. */
    fun nextStart(condition: Condition.Time, now: Long, zone: ZoneId): Long? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return (0L..7L).asSequence()
            .map { today.plusDays(it) }
            .filter { it.dayOfWeek.value in condition.days }
            .flatMap { date -> condition.intervals.asSequence().map { at(date, it.start, zone) } }
            .filter { it > now }
            .minOrNull()
    }
}
