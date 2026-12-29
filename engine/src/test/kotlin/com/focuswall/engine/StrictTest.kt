package com.focuswall.engine

import org.junit.Assert.*
import org.junit.Test

class StrictTest {
    private val end = UnlockGoal.End
    private fun start(method: UnlockMethod, edit: (StrictConfig) -> StrictConfig = { it }) =
        StrictMode.start(edit(StrictConfig(method)), 0)

    @Test fun noSessionEndsByItselfExceptTheTimer() {
        for (method in UnlockMethod.entries - UnlockMethod.TIMER) {
            assertTrue("$method", StrictMode.isLocked(start(method), 90 * DAY, followedActive = true))
        }
        for (minutes in listOf(30, 60, 120, 1440, 30 * 1440)) {
            val s = start(UnlockMethod.TIMER) { it.copy(timerMinutes = minutes) }
            assertTrue(StrictMode.isLocked(s, minutes * MINUTE - 1, false))
            assertNull(StrictMode.tick(s, minutes * MINUTE))
        }
    }

    @Test fun sessionsOfOlderVersionsKeepTheirLimit() {
        val s = start(UnlockMethod.PIN).copy(capAt = 30 * MINUTE)
        assertNotNull(StrictMode.tick(s, 30 * MINUTE - 1))
        assertNull(StrictMode.tick(s, 30 * MINUTE))
    }

    /** Sunday and Monday chosen, week after week, with the other days free. 2026-03-02 is a Monday. */
    @Test fun followedDaysLockAndFreeDaysDoNot() {
        var b = schedule(targets = BlockTargets(apps = setOf("a")))
        for (day in 2..6) b = b.toggleDay(day)
        assertEquals(setOf(1, 7), b.days)
        val s = StrictMode.start(StrictConfig(UnlockMethod.SCHEDULES, scheduleIds = setOf(b.id)), at("2026-03-01T12:00"))
        for (day in 1..21) {
            val now = at("2026-03-%02dT15:00".format(day))
            val chosen = day % 7 == 1 || day % 7 == 2
            val active = BlockEngine.status(b, ctx(now)) is ScheduleStatus.Active
            assertEquals("day $day", chosen, active)
            assertEquals("day $day", chosen, StrictMode.isLocked(s, now, active))
        }
    }

    @Test fun togglingADayKeepsHoursAndOtherConditions() {
        val time = Condition.Time(setOf(1, 2), listOf(Interval(540, 1020)))
        val b = schedule(Condition.Usage(5, Period.DAILY), time)
        assertEquals(listOf(Condition.Usage(5, Period.DAILY), time.copy(days = setOf(2))), b.toggleDay(1).conditions)
        assertEquals("the last day stays", setOf(2), b.toggleDay(1).toggleDay(2).days)
    }

    @Test fun timerCanOnlyBeExtended() {
        val s = start(UnlockMethod.TIMER) { it.copy(timerMinutes = 60) }
        assertEquals(90 * MINUTE, StrictMode.extendTimer(s, 30, 0).timerEndsAt)
        assertEquals(60 * MINUTE, StrictMode.extendTimer(s, -30, 0).timerEndsAt)
        assertEquals(UnlockError.WRONG_METHOD, StrictMode.unlock(s, UnlockProof.Charger(true), end, 1).error)
        assertNull(StrictMode.tick(s, 60 * MINUTE))
    }

    @Test fun pinUnlocksAndSlowsDownGuessing() {
        var s: StrictSession = start(UnlockMethod.PIN) { it.copy(pin = PinHash.create("2580")) }
        assertNull(StrictMode.unlock(s, UnlockProof.Pin("2580"), end, 1).session)
        repeat(5) {
            val r = StrictMode.unlock(s, UnlockProof.Pin("0000"), end, 1)
            assertEquals(UnlockError.WRONG_PIN, r.error)
            s = r.session!!
        }
        assertEquals(UnlockError.TOO_MANY_ATTEMPTS, StrictMode.unlock(s, UnlockProof.Pin("2580"), end, 2).error)
        assertNull(StrictMode.unlock(s, UnlockProof.Pin("2580"), end, 31 * SECOND).session)
    }

    @Test fun chargerMustBeConnected() {
        val s = start(UnlockMethod.CHARGER)
        assertEquals(UnlockError.NOT_CHARGING, StrictMode.unlock(s, UnlockProof.Charger(false), end, 1).error)
        assertNull(StrictMode.unlock(s, UnlockProof.Charger(true), end, 1).session)
    }

    @Test fun cooldownIsClampedWaitsAndExpires() {
        assertEquals(2, start(UnlockMethod.COOLDOWN) { it.copy(cooldownMinutes = 0) }.config.cooldownMinutes)
        assertEquals(10, start(UnlockMethod.COOLDOWN) { it.copy(cooldownMinutes = 99) }.config.cooldownMinutes)
        val s = StrictMode.startCooldown(start(UnlockMethod.COOLDOWN) { it.copy(cooldownMinutes = 5) }, 0)
        assertEquals(UnlockError.NOT_READY, StrictMode.unlock(s, UnlockProof.Cooldown, end, 5 * MINUTE - 1).error)
        assertNull(StrictMode.unlock(s, UnlockProof.Cooldown, end, 5 * MINUTE).session)
        val late = StrictMode.unlock(s, UnlockProof.Cooldown, end, 10 * MINUTE)
        assertEquals(UnlockError.NOT_READY, late.error)
        assertNull(late.session!!.cooldownStartedAt)
    }

    @Test fun followingSchedulesLocksOnlyWhileTheyRun() {
        val s = start(UnlockMethod.SCHEDULES) { it.copy(scheduleIds = setOf(3), lockAll = false) }
        assertTrue(StrictMode.isLocked(s, 1, followedActive = true))
        assertFalse(StrictMode.isLocked(s, 1, followedActive = false))
        assertEquals(UnlockError.SCHEDULE_ACTIVE, StrictMode.unlock(s, UnlockProof.Schedules(true), end, 1).error)
        assertNull(StrictMode.unlock(s, UnlockProof.Schedules(false), end, 1).session)
        assertTrue(StrictGuard.locks(s, 3))
        assertFalse(StrictGuard.locks(s, 4))
        assertTrue(StrictGuard.locks(s.copy(config = s.config.copy(lockAll = true)), 4))
    }

    @Test fun approvalCodesWorkOfflineAndOnlyOnce() {
        val pairing = Pairing.create("Sara")
        val now = 1_000_000 * MINUTE
        val s = start(UnlockMethod.APPROVAL) { it.copy(approvalSecret = pairing.secret) }
        val code = ApprovalCodes.code(pairing.secret, ApprovalCodes.step(now) - 1)
        val r = StrictMode.unlock(s, UnlockProof.Approval(code), UnlockGoal.Temporary(5), now)
        assertNull(r.error)
        assertEquals(now + 5 * MINUTE, r.session!!.unlockedUntil)
        assertEquals(UnlockError.WRONG_CODE, StrictMode.unlock(r.session!!, UnlockProof.Approval(code), end, now).error)
        assertNull(ApprovalCodes.matchingStep(pairing.secret, code, now + 10 * MINUTE))
    }

    @Test fun codesFollowRfc6238() {
        // RFC 6238 test secret; the counter 1 corresponds to the published value 94287082.
        val secret = Base32.encode("12345678901234567890".toByteArray())
        assertEquals("287082", ApprovalCodes.code(secret, 1))
        assertEquals("081804", ApprovalCodes.code(secret, 37037036))
    }

    @Test fun temporaryUnlockLocksAgain() {
        val s = StrictMode.unlock(start(UnlockMethod.CHARGER), UnlockProof.Charger(true), UnlockGoal.Temporary(10), 0).session!!
        assertFalse(StrictMode.isLocked(s, 10 * MINUTE - 1, false))
        assertTrue(StrictMode.isLocked(s, 10 * MINUTE, false))
        assertNull(StrictMode.tick(s, 10 * MINUTE)!!.unlockedUntil)
    }

    @Test fun emergencyUnlockWorksForEveryMethodAfter24Hours() {
        for (method in UnlockMethod.entries) {
            val s = StrictMode.requestEmergency(start(method) { it.copy(timerMinutes = 60 * 24 * 7) }, 0)
            assertEquals(UnlockError.NOT_READY, StrictMode.unlock(s, UnlockProof.Emergency, end, DAY - 1).error)
            assertNull(StrictMode.unlock(s, UnlockProof.Emergency, end, DAY).session)
            assertEquals("asking again does not restart the wait", 0L, StrictMode.requestEmergency(s, 5).emergencyRequestedAt)
        }
    }

    @Test fun nextChangeIsTheNearestMoment() {
        val s = StrictMode.requestEmergency(start(UnlockMethod.TIMER) { it.copy(timerMinutes = 10) }, 0)
        assertEquals(10 * MINUTE, StrictMode.nextChange(s, 0))
    }

    @Test fun guardAcceptsStrongerAndRejectsWeaker() {
        val old = schedule(Condition.Usage(5, Period.DAILY), targets = BlockTargets(apps = setOf("a"), blockAdult = true))
        fun ok(n: Blocking?) = StrictGuard.mayReplace(old, n)
        assertTrue(ok(old.copy(name = "renamed")))
        assertTrue(ok(old.copy(targets = old.targets.copy(apps = setOf("a", "b")))))
        assertTrue(ok(old.copy(blockNotifications = true)))
        assertFalse(ok(null))
        assertFalse(ok(old.copy(enabled = false)))
        assertFalse(ok(old.copy(pausedUntil = 5)))
        assertFalse(ok(old.copy(conditions = emptyList())))
        assertFalse(ok(old.copy(blockLaunch = false)))
        assertFalse(ok(old.copy(targets = old.targets.copy(apps = setOf("b")))))
        assertFalse(ok(old.copy(targets = old.targets.copy(blockAdult = false))))
        assertFalse(ok(old.copy(targets = old.targets.copy(mode = ListMode.ALLOWLIST))))
    }

    @Test fun guardForAllowlistsIsReversed() {
        val old = BlockTargets(ListMode.ALLOWLIST, apps = setOf("a", "b"), websites = setOf("x.com"))
        assertTrue(StrictGuard.isAtLeastAsStrong(old, old.copy(apps = setOf("a"))))
        assertFalse(StrictGuard.isAtLeastAsStrong(old, old.copy(apps = setOf("a", "b", "c"))))
        assertFalse(StrictGuard.isAtLeastAsStrong(old, old.copy(websites = emptySet())))
    }

    @Test fun guardKeepsARunningQuickBlock() {
        val q = QuickBlock(BlockTargets(apps = setOf("a")), QuickMode.TIMER, timerMinutes = 10)
        assertTrue(StrictGuard.mayReplace(q, q.start(0), 0))
        val running = q.start(0)
        assertFalse(StrictGuard.mayReplace(running, running.stop(), 1))
        assertFalse(StrictGuard.mayReplace(running, running.start(1), 1))
        assertTrue(StrictGuard.mayReplace(running, running.copy(targets = BlockTargets(apps = setOf("a", "b"))), 1))
        assertTrue(StrictGuard.mayReplace(running, running.stop(), 10 * MINUTE))
    }

    @Test fun pinAndPairingFormats() {
        assertTrue(PinHash.isValid("1234"))
        assertFalse(PinHash.isValid("123"))
        assertFalse(PinHash.isValid("12a4"))
        val p = Pairing.create("سارة & co")
        assertEquals(p, Pairing.parse(p.toUri()))
        assertNull(Pairing.parse("https://example.com"))
        assertNull(Pairing.parse("focuswall://pair?s=ABC&n=x"))
    }
}
