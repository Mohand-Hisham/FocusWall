package com.focuswall.engine

import java.time.ZoneId
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class UsageKind { APP, SITE, RULE }

/**
 * Time and launches of one item within one period. [UsageKind.RULE] entries hold time spent on addresses that
 * matched a blocking only through a URL keyword; their item is the blocking id. Addresses are never stored.
 */
data class UsageEntry(val kind: UsageKind, val item: String, val millis: Long, val launches: Int)

data class GeoPoint(val latitude: Double, val longitude: Double)

sealed interface WifiState {
    /** The network name cannot be read, for example because the permission is missing. */
    data object Unknown : WifiState
    data object Disconnected : WifiState
    data class Connected(val ssid: String) : WifiState
}

enum class Phase { LAUNCH, IN_USE, NOTIFICATION }

sealed interface Subject {
    val phase: Phase

    data class App(val pkg: String, override val phase: Phase, val purchaseScreen: Boolean = false) : Subject
    data class Web(val browser: String, val url: ParsedUrl, override val phase: Phase) : Subject
}

/** Everything the engine needs to know about the outside world. */
data class EngineContext(
    val now: Long,
    val zone: ZoneId,
    val dayStartHour: Int = 0,
    val usageToday: List<UsageEntry> = emptyList(),
    val usageThisHour: List<UsageEntry> = emptyList(),
    val wifi: WifiState = WifiState.Unknown,
    val location: GeoPoint? = null,
    /** Never blocked by anything: dialer, emergency, system UI, keyboards, launcher, this app. */
    val protectedApps: Set<String> = emptySet(),
    /** Left open by allowlists, but can be blocked by name or by Strict Mode: device settings and similar. */
    val essentialApps: Set<String> = emptySet(),
    val browsers: Set<String> = emptySet(),
    val supportedBrowsers: Set<String> = BrowserRules.supportedPackages,
    val installTimes: Map<String, Long> = emptyMap(),
    val adultDomains: DomainSet = DomainSet.EMPTY,
    val strict: StrictLock = StrictLock.NONE,
)

/** The device-wide effects of Strict Mode at this moment. */
data class StrictLock(
    val settingsPackages: Set<String> = emptySet(),
    val restartLockUntil: Long? = null,
) {
    companion object { val NONE = StrictLock() }
}

enum class MatchKind {
    APP, WEBSITE, KEYWORD, ADULT, NOT_ALLOWED, UNSUPPORTED_BROWSER, NEW_APP, PURCHASE, STRICT_SETTINGS, STRICT_RESTART,
}

const val QUICK_BLOCK_ID = -1L
const val STRICT_MODE_ID = -2L

sealed interface Decision {
    data object Allow : Decision

    /** [until] is null when the end is not a fixed moment, e.g. while a Wi-Fi network is connected. */
    data class Block(
        val sourceId: Long,
        val sourceName: String,
        val match: MatchKind,
        val conditions: List<Condition>,
        val until: Long?,
    ) : Decision
}

sealed interface ScheduleStatus {
    data object Disabled : ScheduleStatus
    data class Paused(val until: Long) : ScheduleStatus
    data class Active(val until: Long?) : ScheduleStatus
    data class Waiting(val nextStart: Long?) : ScheduleStatus
}

object BlockEngine {

    fun decide(subject: Subject, quick: QuickBlock, schedules: List<Blocking>, ctx: EngineContext): Decision {
        val pkg = when (subject) {
            is Subject.App -> subject.pkg
            is Subject.Web -> subject.browser
        }
        if (pkg in ctx.protectedApps) return Decision.Allow
        if (subject is Subject.App && subject.phase != Phase.NOTIFICATION) {
            strictBlock(subject, ctx)?.let { return it }
        }
        val notification = subject.phase == Phase.NOTIFICATION
        val blocks = ArrayList<Decision.Block>()

        val phase = quick.phase(ctx.now)
        if (phase is QuickPhase.Focus && (!notification || quick.blockNotifications)) {
            match(quick.targets, subject, ctx)?.let {
                blocks += Decision.Block(QUICK_BLOCK_ID, "", it, emptyList(), phase.until)
            }
        }
        for (schedule in schedules) {
            if (!schedule.enabled || schedule.isPaused(ctx.now)) continue
            if (notification && !schedule.blockNotifications || !notification && !schedule.blockLaunch) continue
            val match = match(schedule.targets, subject, ctx) ?: continue
            val met = conditionsMet(schedule, subject.phase, ctx) ?: continue
            blocks += Decision.Block(schedule.id, schedule.name, match, schedule.conditions, met.until)
        }
        // Report the block that lasts longest, so "until" is never too optimistic.
        return blocks.maxByOrNull { it.until ?: Long.MAX_VALUE } ?: Decision.Allow
    }

    private fun strictBlock(subject: Subject.App, ctx: EngineContext): Decision.Block? {
        val restart = ctx.strict.restartLockUntil
        return when {
            restart != null && ctx.now < restart ->
                Decision.Block(STRICT_MODE_ID, "", MatchKind.STRICT_RESTART, emptyList(), restart)
            subject.pkg in ctx.strict.settingsPackages ->
                Decision.Block(STRICT_MODE_ID, "", MatchKind.STRICT_SETTINGS, emptyList(), null)
            else -> null
        }
    }

    /** Why [subject] falls under [targets], or null when it does not. */
    fun match(targets: BlockTargets, subject: Subject, ctx: EngineContext): MatchKind? = when (subject) {
        is Subject.App -> matchApp(targets, subject, ctx)
        is Subject.Web -> matchWeb(targets, subject.url, ctx)
    }

    private fun matchApp(t: BlockTargets, app: Subject.App, ctx: EngineContext): MatchKind? {
        val pkg = app.pkg
        if (pkg in ctx.protectedApps) return null
        if (t.blockPurchases && app.purchaseScreen) return MatchKind.PURCHASE
        val supported = pkg in ctx.supportedBrowsers
        if (t.blockUnsupportedBrowsers && pkg in ctx.browsers && !supported) return MatchKind.UNSUPPORTED_BROWSER
        val listed = pkg in t.apps
        if (t.mode == ListMode.BLOCKLIST) {
            if (listed) return MatchKind.APP
        } else if (!listed) {
            // Listing a website permits the browsers that can enforce it.
            val opensAllowedSites = supported && t.hasWebRules
            if (pkg !in ctx.essentialApps && !opensAllowedSites) return MatchKind.NOT_ALLOWED
        }
        val since = t.newAppsSince
        val installed = ctx.installTimes[pkg]
        if (since != null && installed != null && installed > since && !(t.mode == ListMode.ALLOWLIST && listed)) {
            return MatchKind.NEW_APP
        }
        return null
    }

    private fun matchWeb(t: BlockTargets, url: ParsedUrl, ctx: EngineContext): MatchKind? {
        val site = t.websites.any { Urls.matchesWebsite(url, it) }
        val keyword = t.keywords.any { Urls.matchesKeyword(url, it) }
        if (t.mode == ListMode.BLOCKLIST) {
            if (site) return MatchKind.WEBSITE
            if (keyword) return MatchKind.KEYWORD
        } else {
            if (site || keyword) return null
            if (t.hasWebRules) return MatchKind.NOT_ALLOWED
        }
        return if (t.blockAdult && ctx.adultDomains.matches(url.host)) MatchKind.ADULT else null
    }

    private class Met(val until: Long?)

    /** Null when a condition is not met; otherwise the earliest known moment at which one stops being met. */
    private fun conditionsMet(b: Blocking, phase: Phase, ctx: EngineContext): Met? {
        var until: Long? = null
        for (condition in b.conditions) {
            val met = check(condition, b, phase, ctx) ?: return null
            until = listOfNotNull(until, met.until).minOrNull()
        }
        return Met(until)
    }

    private fun check(c: Condition, b: Blocking, phase: Phase?, ctx: EngineContext): Met? = when (c) {
        is Condition.Time -> LocalTimes.activeUntil(c, ctx.now, ctx.zone)?.let { Met(it.takeIf { t -> t != Long.MAX_VALUE }) }
        is Condition.Usage ->
            if (usedMillis(b, c.period, ctx) >= c.minutes * MINUTE) Met(periodEnd(c.period, ctx)) else null
        is Condition.Launches -> {
            // A launch that was allowed is never cut short by the launch count itself.
            val met = phase != Phase.IN_USE && launches(b, c.period, ctx) >= c.launches
            if (met) Met(periodEnd(c.period, ctx)) else null
        }
        is Condition.Location -> {
            val here = ctx.location
            val inside = here != null && distanceMeters(here, GeoPoint(c.latitude, c.longitude)) <= c.radiusMeters
            if (here != null && inside == c.inside) Met(null) else null
        }
        is Condition.Wifi -> when (val w = ctx.wifi) {
            WifiState.Unknown -> null
            WifiState.Disconnected -> if (c.connected) null else Met(null)
            is WifiState.Connected -> if ((w.ssid in c.ssids) == c.connected) Met(null) else null
        }
    }

    fun periodEnd(period: Period, ctx: EngineContext): Long = when (period) {
        Period.DAILY -> LocalTimes.nextDayStart(ctx.now, ctx.zone, ctx.dayStartHour)
        Period.HOURLY -> LocalTimes.hourStart(ctx.now, ctx.zone) + HOUR
    }

    private fun entries(b: Blocking, period: Period, ctx: EngineContext): List<UsageEntry> {
        val all = if (period == Period.DAILY) ctx.usageToday else ctx.usageThisHour
        // Time inside a browser is counted per website when the blocking names websites, so it is not counted twice.
        return all.filter { e ->
            when (e.kind) {
                UsageKind.APP -> matchApp(b.targets, Subject.App(e.item, Phase.IN_USE), ctx) != null
                UsageKind.SITE -> matchWeb(b.targets, ParsedUrl(e.item, e.item), ctx) != null
                UsageKind.RULE -> e.item == b.id.toString()
            }
        }.let { matched ->
            val browserCounted = matched.any { it.kind == UsageKind.APP && it.item in ctx.supportedBrowsers }
            if (browserCounted) matched.filter { it.kind == UsageKind.APP } else matched
        }
    }

    fun usedMillis(b: Blocking, period: Period, ctx: EngineContext): Long = entries(b, period, ctx).sumOf { it.millis }

    fun launches(b: Blocking, period: Period, ctx: EngineContext): Int = entries(b, period, ctx).sumOf { it.launches }

    fun isMet(c: Condition, b: Blocking, ctx: EngineContext): Boolean = check(c, b, null, ctx) != null

    fun status(b: Blocking, ctx: EngineContext): ScheduleStatus {
        if (!b.enabled) return ScheduleStatus.Disabled
        if (b.isPaused(ctx.now)) return ScheduleStatus.Paused(b.pausedUntil!!)
        var until: Long? = null
        var met = true
        for (c in b.conditions) {
            val result = check(c, b, null, ctx)
            if (result == null) met = false else until = listOfNotNull(until, result.until).minOrNull()
        }
        if (met) return ScheduleStatus.Active(until)
        val time = b.conditions.filterIsInstance<Condition.Time>().firstOrNull()
        val next = time?.takeIf { LocalTimes.activeUntil(it, ctx.now, ctx.zone) == null }
            ?.let { LocalTimes.nextStart(it, ctx.now, ctx.zone) }
        return ScheduleStatus.Waiting(next)
    }

    /** True when the address matches [b] only through a keyword outside the host, see [UsageKind.RULE]. */
    fun matchesByKeywordOnly(b: Blocking, url: ParsedUrl, ctx: EngineContext): Boolean =
        b.targets.mode == ListMode.BLOCKLIST &&
            matchWeb(b.targets, url, ctx) != null &&
            matchWeb(b.targets, ParsedUrl(url.host, url.host), ctx) == null

    fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
        val lat1 = Math.toRadians(a.latitude)
        val lat2 = Math.toRadians(b.latitude)
        val dLat = lat2 - lat1
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val h = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2)
        return 2 * 6_371_000 * asin(sqrt(h.coerceAtMost(1.0)))
    }
}
