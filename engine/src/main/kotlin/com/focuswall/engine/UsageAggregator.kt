package com.focuswall.engine

import java.time.ZoneId

data class UsageEvent(val time: Long, val pkg: String, val type: Type) {
    enum class Type { RESUMED, PAUSED, SCREEN_OFF }
}

data class HourUsage(val hour: Long, val pkg: String, val millis: Long, val launches: Int)

/** Turns the system's raw usage events into time and launches per app and local hour. */
object UsageAggregator {
    fun aggregate(events: List<UsageEvent>, until: Long, zone: ZoneId): List<HourUsage> {
        val millis = HashMap<Pair<Long, String>, Long>()
        val launches = HashMap<Pair<Long, String>, Int>()
        var pkg: String? = null
        var since = 0L
        var lastApp: String? = null

        fun close(end: Long) {
            val open = pkg ?: return
            var from = since
            while (from < end) {
                val hour = LocalTimes.hourStart(from, zone)
                val to = minOf(end, hour + HOUR)
                millis.merge(hour to open, to - from, Long::plus)
                from = to
            }
            pkg = null
        }

        for (e in events) when (e.type) {
            UsageEvent.Type.RESUMED -> {
                close(e.time)
                pkg = e.pkg
                since = e.time
                if (e.pkg != lastApp) launches.merge(LocalTimes.hourStart(e.time, zone) to e.pkg, 1, Int::plus)
                lastApp = e.pkg
            }
            UsageEvent.Type.PAUSED -> if (e.pkg == pkg) close(e.time)
            UsageEvent.Type.SCREEN_OFF -> close(e.time)
        }
        close(until)
        return (millis.keys + launches.keys).map { HourUsage(it.first, it.second, millis[it] ?: 0, launches[it] ?: 0) }
    }
}
