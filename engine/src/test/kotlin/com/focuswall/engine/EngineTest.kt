package com.focuswall.engine

import org.junit.Assert.*
import org.junit.Test

class EngineTest {
    private val idle = QuickBlock()
    private fun decide(s: Subject, vararg b: Blocking, quick: QuickBlock = idle, c: EngineContext = ctx()) =
        BlockEngine.decide(s, quick, b.toList(), c)
    private fun blocked(s: Subject, vararg b: Blocking, quick: QuickBlock = idle, c: EngineContext = ctx()) =
        decide(s, *b, quick = quick, c = c) as? Decision.Block

    // Quick Block

    @Test fun quickBlockOpenEndedBlocksUntilStopped() {
        val q = QuickBlock(targets = BlockTargets(apps = setOf("game"))).start(ctx().now)
        assertNull(blocked(app("game"), quick = q)!!.until)
        assertEquals(QUICK_BLOCK_ID, blocked(app("game"), quick = q)!!.sourceId)
        assertEquals(Decision.Allow, decide(app("mail"), quick = q))
        assertEquals(Decision.Allow, decide(app("game"), quick = q.stop()))
    }

    @Test fun quickTimerEnds() {
        val now = ctx().now
        val q = QuickBlock(BlockTargets(apps = setOf("game")), QuickMode.TIMER, timerMinutes = 20).start(now)
        assertEquals(now + 20 * MINUTE, blocked(app("game"), quick = q)!!.until)
        assertNull(blocked(app("game"), quick = q, c = ctx(now + 20 * MINUTE)))
    }

    @Test fun pomodoroAlternatesAndSkipsTheLastBreak() {
        val q = QuickBlock(mode = QuickMode.POMODORO, focusMinutes = 25, breakMinutes = 5, rounds = 2).start(0)
        assertEquals(QuickPhase.Focus(25 * MINUTE, 1, 2), q.phase(0))
        assertEquals(QuickPhase.Break(30 * MINUTE, 1, 2), q.phase(25 * MINUTE))
        assertEquals(QuickPhase.Focus(55 * MINUTE, 2, 2), q.phase(30 * MINUTE))
        assertEquals(QuickPhase.Idle, q.phase(55 * MINUTE))
    }

    @Test fun settingsChangedDuringASessionDoNotAffectIt() {
        val q = QuickBlock(mode = QuickMode.TIMER, timerMinutes = 30).start(0).copy(timerMinutes = 1)
        assertEquals(QuickPhase.Focus(30 * MINUTE, 1, 1), q.phase(5 * MINUTE))
    }

    // Lists

    @Test fun allowlistBlocksEverythingElseExceptEssentials() {
        val b = schedule(targets = BlockTargets(ListMode.ALLOWLIST, apps = setOf("mail")))
        val c = ctx().copy(essentialApps = setOf("settings"), protectedApps = setOf("dialer"))
        assertEquals(MatchKind.NOT_ALLOWED, blocked(app("game"), b, c = c)!!.match)
        listOf("mail", "settings", "dialer").forEach { assertNull(it, blocked(app(it), b, c = c)) }
    }

    @Test fun allowlistWithWebsitesOpensSupportedBrowsersOnly() {
        val b = schedule(targets = BlockTargets(ListMode.ALLOWLIST, websites = setOf("wikipedia.org")))
        assertNull(blocked(app("com.android.chrome"), b))
        assertNotNull(blocked(app("unknown.browser"), b))
        assertNull(blocked(web("en.wikipedia.org/wiki/Focus"), b))
        assertEquals(MatchKind.NOT_ALLOWED, blocked(web("reddit.com"), b)!!.match)
    }

    @Test fun allowlistWithoutWebsitesTreatsBrowsersAsApps() {
        val b = schedule(targets = BlockTargets(ListMode.ALLOWLIST, apps = setOf("com.android.chrome")))
        assertNull(blocked(app("com.android.chrome"), b))
        assertNull(blocked(web("reddit.com"), b))
        assertNotNull(blocked(app("org.mozilla.firefox"), b))
    }

    @Test fun protectedAppsAreNeverBlocked() {
        val b = schedule(targets = BlockTargets(apps = setOf("dialer")))
        val c = ctx().copy(protectedApps = setOf("dialer"), strict = StrictLock(setOf("dialer"), Long.MAX_VALUE))
        assertEquals(Decision.Allow, decide(app("dialer"), b, c = c))
    }

    @Test fun websitesAndKeywordsAndAdult() {
        val b = schedule(targets = BlockTargets(websites = setOf("reddit.com"), keywords = setOf("casino"), blockAdult = true))
        val c = ctx().copy(adultDomains = DomainSet.of(sequenceOf("adult.example")))
        assertEquals(MatchKind.WEBSITE, blocked(web("old.reddit.com"), b, c = c)!!.match)
        assertEquals(MatchKind.KEYWORD, blocked(web("google.com/search?q=casino"), b, c = c)!!.match)
        assertEquals(MatchKind.ADULT, blocked(web("www.adult.example/x"), b, c = c)!!.match)
        assertNull(blocked(web("wikipedia.org"), b, c = c))
    }

    @Test fun optionsForBrowsersNewAppsAndPurchases() {
        val b = schedule(targets = BlockTargets(blockUnsupportedBrowsers = true, newAppsSince = 100, blockPurchases = true))
        val c = ctx().copy(browsers = setOf("odd.browser", "com.android.chrome"), installTimes = mapOf("old" to 100, "new" to 101))
        assertEquals(MatchKind.UNSUPPORTED_BROWSER, blocked(app("odd.browser"), b, c = c)!!.match)
        assertNull(blocked(app("com.android.chrome"), b, c = c))
        assertEquals(MatchKind.NEW_APP, blocked(app("new"), b, c = c)!!.match)
        assertNull(blocked(app("old"), b, c = c))
        assertEquals(MatchKind.PURCHASE, blocked(Subject.App("com.android.vending", Phase.LAUNCH, true), b, c = c)!!.match)
        assertNull(blocked(app("com.android.vending"), b, c = c))
    }

    // Enabled, paused, launch and notification switches

    @Test fun disabledAndPausedSchedulesDoNothing() {
        val b = schedule()
        assertNotNull(blocked(app("game"), b))
        assertNull(blocked(app("game"), b.copy(enabled = false)))
        assertNull(blocked(app("game"), b.copy(pausedUntil = ctx().now + 1)))
        assertNotNull(blocked(app("game"), b.copy(pausedUntil = ctx().now)))
    }

    @Test fun launchAndNotificationsAreIndependent() {
        val n = app("game", Phase.NOTIFICATION)
        val launchOnly = schedule()
        val notifyOnly = schedule().copy(blockLaunch = false, blockNotifications = true)
        assertNull(blocked(n, launchOnly))
        assertNotNull(blocked(n, notifyOnly))
        assertNull(blocked(app("game"), notifyOnly))
    }

    // Conditions

    @Test fun dailyUsageAddsUpAllItemsAndEndsAtTheBeginningOfDay() {
        val b = schedule(Condition.Usage(30, Period.DAILY), targets = BlockTargets(apps = setOf("a", "b"), websites = setOf("x.com")))
        val under = listOf(usage("a", 10), usage("b", 10), usage("x.com", 9, kind = UsageKind.SITE), usage("other", 500))
        assertNull(blocked(app("a"), b, c = ctx(today = under)))
        val c = ctx(today = under + usage("m.x.com", 1, kind = UsageKind.SITE)).copy(dayStartHour = 4)
        assertEquals(at("2026-03-03T04:00"), blocked(app("b"), b, c = c)!!.until)
        assertNotNull(blocked(web("x.com"), b, c = c))
    }

    @Test fun hourlyUsageLooksOnlyAtThisHour() {
        val b = schedule(Condition.Usage(5, Period.HOURLY))
        assertNull(blocked(app("game"), b, c = ctx(at("2026-03-02T10:20"), today = listOf(usage("game", 50)))))
        val c = ctx(at("2026-03-02T10:20"), hour = listOf(usage("game", 5)))
        assertEquals(at("2026-03-02T11:00"), blocked(app("game", Phase.IN_USE), b, c = c)!!.until)
    }

    @Test fun keywordTimeCountsThroughRuleEntries() {
        val t = BlockTargets(keywords = setOf("shorts"))
        val b = schedule(Condition.Usage(5, Period.DAILY), targets = t, id = 7)
        val c = ctx(today = listOf(usage("7", 5, kind = UsageKind.RULE), usage("youtube.com", 60, kind = UsageKind.SITE)))
        assertEquals(5 * MINUTE, BlockEngine.usedMillis(b, Period.DAILY, c))
        assertNotNull(blocked(web("youtube.com/shorts/1"), b, c = c))
        assertTrue(BlockEngine.matchesByKeywordOnly(b, Urls.parse("youtube.com/shorts/1")!!, c))
        assertFalse(BlockEngine.matchesByKeywordOnly(b, Urls.parse("shorts.com")!!, c))
    }

    @Test fun websiteTimeIsNotCountedAgainWhenTheBrowserItselfIsListed() {
        val b = schedule(targets = BlockTargets(apps = setOf("com.android.chrome"), websites = setOf("x.com")))
        val c = ctx(today = listOf(usage("com.android.chrome", 10), usage("x.com", 8, kind = UsageKind.SITE)))
        assertEquals(10 * MINUTE, BlockEngine.usedMillis(b, Period.DAILY, c))
    }

    @Test fun launchCountAllowsExactlyTheLimit() {
        val b = schedule(Condition.Launches(3, Period.DAILY))
        assertNull(blocked(app("game"), b, c = ctx(today = listOf(usage("game", 0, 2)))))
        val full = ctx(today = listOf(usage("game", 0, 3)))
        assertNotNull(blocked(app("game"), b, c = full))
        assertNull("a running session is not cut short", blocked(app("game", Phase.IN_USE), b, c = full))
        assertTrue(BlockEngine.isMet(b.conditions[0], b, full))
    }

    @Test fun locationInsideAndOutside() {
        fun loc(inside: Boolean) = schedule(Condition.Location(30.0444, 31.2357, 200, inside))
        val here = ctx().copy(location = GeoPoint(30.0445, 31.2358))
        val away = ctx().copy(location = GeoPoint(30.06, 31.2357))
        assertNotNull(blocked(app("game"), loc(true), c = here))
        assertNull(blocked(app("game"), loc(true), c = away))
        assertNotNull(blocked(app("game"), loc(false), c = away))
        assertNull(blocked(app("game"), loc(false), c = here))
        assertNull("unknown location never blocks", blocked(app("game"), loc(false), c = ctx()))
        assertEquals(1735.0, BlockEngine.distanceMeters(GeoPoint(30.0444, 31.2357), GeoPoint(30.06, 31.2357)), 5.0)
    }

    @Test fun wifiConnectedAndNotConnected() {
        fun wifi(connected: Boolean) = schedule(Condition.Wifi(setOf("Office"), connected))
        val office = ctx().copy(wifi = WifiState.Connected("Office"))
        val home = ctx().copy(wifi = WifiState.Connected("Home"))
        val none = ctx().copy(wifi = WifiState.Disconnected)
        assertNotNull(blocked(app("game"), wifi(true), c = office))
        assertNull(blocked(app("game"), wifi(true), c = home))
        assertNotNull(blocked(app("game"), wifi(false), c = home))
        assertNotNull(blocked(app("game"), wifi(false), c = none))
        assertNull(blocked(app("game"), wifi(true), c = none))
        assertNull(blocked(app("game"), wifi(false), c = ctx()))
    }

    @Test fun allConditionsMustBeMetAndTheEarliestEndWins() {
        val time = Condition.Time(setOf(1), listOf(Interval(9 * 60, 17 * 60)))
        val b = schedule(time, Condition.Usage(10, Period.DAILY), Condition.Wifi(setOf("Office")))
        val met = ctx(today = listOf(usage("game", 10))).copy(wifi = WifiState.Connected("Office"))
        assertEquals(at("2026-03-02T17:00"), blocked(app("game"), b, c = met)!!.until)
        assertNull(blocked(app("game"), b, c = met.copy(wifi = WifiState.Disconnected)))
        assertNull(blocked(app("game"), b, c = met.copy(usageToday = emptyList())))
        assertNull(blocked(app("game"), b, c = met.copy(now = at("2026-03-02T18:00"))))
    }

    @Test fun theLongestBlockIsReported() {
        fun until(hour: Int, id: Long) = schedule(Condition.Time(setOf(1), listOf(Interval(540, hour * 60))), id = id)
        assertEquals(2L, blocked(app("game"), until(12, 1), until(15, 2), until(13, 3))!!.sourceId)
        assertEquals(4L, blocked(app("game"), until(12, 1), schedule(id = 4))!!.sourceId)
    }

    // Status

    @Test fun statusForTheScheduleList() {
        val time = schedule(Condition.Time(setOf(1), listOf(Interval(11 * 60, 12 * 60))))
        assertEquals(ScheduleStatus.Waiting(at("2026-03-02T11:00")), BlockEngine.status(time, ctx()))
        assertEquals(ScheduleStatus.Active(at("2026-03-02T12:00")), BlockEngine.status(time, ctx(at("2026-03-02T11:30"))))
        assertEquals(ScheduleStatus.Disabled, BlockEngine.status(time.copy(enabled = false), ctx()))
        assertEquals(ScheduleStatus.Paused(Long.MAX_VALUE), BlockEngine.status(time.copy(pausedUntil = Long.MAX_VALUE), ctx()))
        assertEquals(ScheduleStatus.Waiting(null), BlockEngine.status(schedule(Condition.Usage(5, Period.DAILY)), ctx()))
    }

    // Strict Mode locks

    @Test fun strictLocksSettingsAndTheFirstMinutesAfterRestart() {
        val c = ctx().copy(strict = StrictLock(settingsPackages = setOf("settings")))
        assertEquals(MatchKind.STRICT_SETTINGS, blocked(app("settings"), c = c)!!.match)
        assertNull(blocked(app("game"), c = c))
        val restart = ctx().copy(strict = StrictLock(restartLockUntil = ctx().now + 1), protectedApps = setOf("dialer"))
        assertEquals(MatchKind.STRICT_RESTART, blocked(app("game"), c = restart)!!.match)
        assertNull(blocked(app("dialer"), c = restart))
        assertNull(blocked(app("game", Phase.NOTIFICATION), c = restart))
    }
}
