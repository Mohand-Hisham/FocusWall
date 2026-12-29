package com.focuswall.engine

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ListMode { BLOCKLIST, ALLOWLIST }

/** What a blocking applies to. Apps are package names, websites are normalised with [Urls.normalizeWebsite]. */
@Serializable
data class BlockTargets(
    val mode: ListMode = ListMode.BLOCKLIST,
    val apps: Set<String> = emptySet(),
    val websites: Set<String> = emptySet(),
    val keywords: Set<String> = emptySet(),
    val blockAdult: Boolean = false,
    val blockUnsupportedBrowsers: Boolean = false,
    /** Apps first installed after this moment are blocked. Null turns the option off. */
    val newAppsSince: Long? = null,
    val blockPurchases: Boolean = false,
) {
    val hasWebRules: Boolean get() = websites.isNotEmpty() || keywords.isNotEmpty()

    /** An allowlist with nothing in it is meaningful: it blocks everything that is not essential. */
    val isEmpty: Boolean
        get() = mode == ListMode.BLOCKLIST && apps.isEmpty() && !hasWebRules && !blockAdult &&
            !blockUnsupportedBrowsers && newAppsSince == null && !blockPurchases
}

/**
 * Minutes after midnight, start inclusive and end exclusive. An end at or before the start runs into the
 * next day, so equal values mean 24 hours. The interval belongs to the day on which it starts.
 */
@Serializable
data class Interval(val start: Int, val end: Int)

@Serializable
enum class Period { DAILY, HOURLY }

@Serializable
sealed interface Condition {
    /** [days] use ISO numbering, Monday = 1. */
    @Serializable
    @SerialName("time")
    data class Time(val days: Set<Int>, val intervals: List<Interval>) : Condition {
        companion object {
            val EVERY_DAY = (1..7).toSet()
            /** Equal start and end mean the whole day. */
            val WHOLE_DAY = Interval(0, 0)
        }
    }

    /** Met once the blocked items together were used for [minutes] within the period. */
    @Serializable
    @SerialName("usage")
    data class Usage(val minutes: Int, val period: Period) : Condition

    /** Met once the blocked items together were opened [launches] times within the period. */
    @Serializable
    @SerialName("launches")
    data class Launches(val launches: Int, val period: Period) : Condition

    @Serializable
    @SerialName("location")
    data class Location(
        val latitude: Double,
        val longitude: Double,
        val radiusMeters: Int,
        val inside: Boolean,
        val label: String = "",
    ) : Condition

    @Serializable
    @SerialName("wifi")
    data class Wifi(val ssids: Set<String>, val connected: Boolean = true) : Condition
}

@Serializable
data class Blocking(
    val id: Long = 0,
    val name: String,
    val icon: String = "shield",
    val enabled: Boolean = true,
    /** Paused until this moment. [Long.MAX_VALUE] means paused until resumed by hand. */
    val pausedUntil: Long? = null,
    val targets: BlockTargets = BlockTargets(),
    val conditions: List<Condition> = emptyList(),
    val blockLaunch: Boolean = true,
    val blockNotifications: Boolean = false,
) {
    /** Days on which this can block, Monday = 1. */
    val days: Set<Int> get() = conditions.filterIsInstance<Condition.Time>().firstOrNull()?.days ?: Condition.Time.EVERY_DAY

    /** Adds or removes one day and keeps the hours. The last day cannot be removed. */
    fun toggleDay(day: Int): Blocking {
        val next = if (day in days) days - day else days + day
        if (next.isEmpty()) return this
        val time = conditions.filterIsInstance<Condition.Time>().firstOrNull()
            ?: return copy(conditions = conditions + Condition.Time(next, listOf(Condition.Time.WHOLE_DAY)))
        return copy(conditions = conditions.map { if (it == time) time.copy(days = next) else it })
    }

    fun isPaused(now: Long): Boolean = pausedUntil != null && now < pausedUntil
}

@Serializable
enum class QuickMode { OPEN, TIMER, POMODORO }

@Serializable
data class QuickSession(
    val mode: QuickMode,
    val startedAt: Long,
    val timerMinutes: Int,
    val focusMinutes: Int,
    val breakMinutes: Int,
    val rounds: Int,
)

sealed interface QuickPhase {
    data object Idle : QuickPhase
    data class Focus(val until: Long?, val round: Int, val rounds: Int) : QuickPhase
    data class Break(val until: Long, val round: Int, val rounds: Int) : QuickPhase
}

@Serializable
data class QuickBlock(
    val targets: BlockTargets = BlockTargets(),
    val mode: QuickMode = QuickMode.OPEN,
    val timerMinutes: Int = 30,
    val focusMinutes: Int = 25,
    val breakMinutes: Int = 5,
    val rounds: Int = 4,
    val blockNotifications: Boolean = false,
    val session: QuickSession? = null,
) {
    fun start(now: Long): QuickBlock =
        copy(session = QuickSession(mode, now, timerMinutes, focusMinutes, breakMinutes, rounds))

    fun stop(): QuickBlock = copy(session = null)

    fun phase(now: Long): QuickPhase {
        val s = session ?: return QuickPhase.Idle
        return when (s.mode) {
            QuickMode.OPEN -> QuickPhase.Focus(null, 1, 1)
            QuickMode.TIMER -> {
                val end = s.startedAt + s.timerMinutes * MINUTE
                if (now < end) QuickPhase.Focus(end, 1, 1) else QuickPhase.Idle
            }
            QuickMode.POMODORO -> {
                val focus = s.focusMinutes * MINUTE
                val cycle = focus + s.breakMinutes * MINUTE
                val elapsed = (now - s.startedAt).coerceAtLeast(0)
                val index = (elapsed / cycle).toInt()
                val inCycle = elapsed - index * cycle
                val cycleStart = s.startedAt + index * cycle
                when {
                    index >= s.rounds -> QuickPhase.Idle
                    inCycle < focus -> QuickPhase.Focus(cycleStart + focus, index + 1, s.rounds)
                    index == s.rounds - 1 -> QuickPhase.Idle // no break after the last round
                    else -> QuickPhase.Break(cycleStart + cycle, index + 1, s.rounds)
                }
            }
        }
    }
}

const val SECOND = 1_000L
const val MINUTE = 60 * SECOND
const val HOUR = 60 * MINUTE
const val DAY = 24 * HOUR
