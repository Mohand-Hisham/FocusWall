package com.focuswall.engine

import kotlinx.serialization.Serializable

@Serializable
enum class UnlockMethod { PIN, CHARGER, TIMER, COOLDOWN, SCHEDULES, APPROVAL }

@Serializable
data class StrictConfig(
    val method: UnlockMethod = UnlockMethod.TIMER,
    val pin: PinHash? = null,
    val timerMinutes: Int = 30,
    val cooldownMinutes: Int = 5,
    /** For [UnlockMethod.SCHEDULES]: Strict Mode holds while any of these is active. */
    val scheduleIds: Set<Long> = emptySet(),
    /** For [UnlockMethod.SCHEDULES]: lock every blocking, or only the followed ones. */
    val lockAll: Boolean = true,
    /** For [UnlockMethod.APPROVAL]: Base32 secret shared with the trusted person. */
    val approvalSecret: String? = null,
    val approverName: String = "",
    val preventUninstall: Boolean = false,
    val blockSettings: Boolean = false,
    val blockRecents: Boolean = false,
    val lockAfterRestart: Boolean = false,
)

@Serializable
data class StrictSession(
    val config: StrictConfig,
    val startedAt: Long,
    /** End of the timer method. */
    val timerEndsAt: Long? = null,
    /** Safety cap; set unless longer sessions were enabled in settings. */
    val capAt: Long? = null,
    val cooldownStartedAt: Long? = null,
    val unlockedUntil: Long? = null,
    val emergencyRequestedAt: Long? = null,
    val failedAttempts: Int = 0,
    val attemptsLockedUntil: Long? = null,
    /** Last approval time step used; a code works only once. */
    val lastApprovalStep: Long = -1,
    /** Time zone at the start; used while the device time zone is set by hand. */
    val zoneId: String? = null,
)

/** What the person gives to unlock. */
sealed interface UnlockProof {
    data class Pin(val pin: String) : UnlockProof
    data class Charger(val connected: Boolean) : UnlockProof
    data object Cooldown : UnlockProof
    data class Approval(val code: String) : UnlockProof
    data class Schedules(val anyFollowedActive: Boolean) : UnlockProof
    data object Emergency : UnlockProof
}

sealed interface UnlockGoal {
    data object End : UnlockGoal
    data class Temporary(val minutes: Int) : UnlockGoal
}

enum class UnlockError { WRONG_PIN, WRONG_CODE, TOO_MANY_ATTEMPTS, NOT_CHARGING, NOT_READY, SCHEDULE_ACTIVE, WRONG_METHOD }

/** [session] is null when Strict Mode has ended. */
data class UnlockResult(val session: StrictSession?, val error: UnlockError? = null)

object StrictMode {
    const val SAFETY_CAP = 30 * MINUTE
    const val EMERGENCY_DELAY = 24 * HOUR
    const val COOLDOWN_WINDOW = 5 * MINUTE
    const val RESTART_LOCK = 3 * MINUTE
    const val MAX_TIMER_MINUTES = 60 * 24 * 60
    val COOLDOWN_RANGE = 2..10

    fun start(config: StrictConfig, now: Long, longSessions: Boolean): StrictSession {
        val cap = if (longSessions) null else now + SAFETY_CAP
        val timer = if (config.method == UnlockMethod.TIMER) {
            minOf(now + config.timerMinutes.coerceIn(1, MAX_TIMER_MINUTES) * MINUTE, cap ?: Long.MAX_VALUE)
        } else {
            null
        }
        return StrictSession(config.copy(cooldownMinutes = config.cooldownMinutes.coerceIn(COOLDOWN_RANGE)), now, timer, cap)
    }

    /** Applies the passing of time. Returns null once Strict Mode is over. */
    fun tick(session: StrictSession, now: Long): StrictSession? {
        if (session.capAt != null && now >= session.capAt) return null
        if (session.timerEndsAt != null && now >= session.timerEndsAt) return null
        var s = session
        if (s.unlockedUntil != null && now >= s.unlockedUntil) s = s.copy(unlockedUntil = null)
        val cooldown = s.cooldownStartedAt
        if (cooldown != null && now >= cooldown + s.config.cooldownMinutes * MINUTE + COOLDOWN_WINDOW) {
            s = s.copy(cooldownStartedAt = null)
        }
        return s
    }

    /** The moment of the next change that [tick] or the unlock checks would notice. */
    fun nextChange(s: StrictSession, now: Long): Long? = listOfNotNull(
        s.capAt, s.timerEndsAt, s.unlockedUntil, cooldownReadyAt(s), emergencyReadyAt(s),
    ).filter { it > now }.minOrNull()

    /** True while the restrictions hold. [followedActive] matters only for [UnlockMethod.SCHEDULES]. */
    fun isLocked(session: StrictSession?, now: Long, followedActive: Boolean): Boolean {
        val s = session?.let { tick(it, now) } ?: return false
        if (s.unlockedUntil != null) return false
        return s.config.method != UnlockMethod.SCHEDULES || followedActive
    }

    fun extendTimer(s: StrictSession, minutes: Int, now: Long): StrictSession {
        val end = s.timerEndsAt ?: return s
        if (minutes <= 0) return s
        val limit = s.capAt ?: (now + MAX_TIMER_MINUTES * MINUTE)
        return s.copy(timerEndsAt = maxOf(end, minOf(end + minutes * MINUTE, limit)))
    }

    fun startCooldown(s: StrictSession, now: Long): StrictSession =
        if (s.config.method == UnlockMethod.COOLDOWN && s.cooldownStartedAt == null) s.copy(cooldownStartedAt = now) else s

    fun cancelCooldown(s: StrictSession): StrictSession = s.copy(cooldownStartedAt = null)

    fun cooldownReadyAt(s: StrictSession): Long? = s.cooldownStartedAt?.plus(s.config.cooldownMinutes * MINUTE)

    fun requestEmergency(s: StrictSession, now: Long): StrictSession =
        if (s.emergencyRequestedAt == null) s.copy(emergencyRequestedAt = now) else s

    fun cancelEmergency(s: StrictSession): StrictSession = s.copy(emergencyRequestedAt = null)

    fun emergencyReadyAt(s: StrictSession): Long? = s.emergencyRequestedAt?.plus(EMERGENCY_DELAY)

    fun unlock(s: StrictSession, proof: UnlockProof, goal: UnlockGoal, now: Long): UnlockResult {
        val current = tick(s, now) ?: return UnlockResult(null)
        if (proof is UnlockProof.Emergency) {
            val ready = emergencyReadyAt(current)
            return if (ready != null && now >= ready) UnlockResult(null) else UnlockResult(current, UnlockError.NOT_READY)
        }
        val error = verify(current, proof, now)
        if (error == UnlockError.WRONG_PIN || error == UnlockError.WRONG_CODE) return UnlockResult(failed(current, now), error)
        if (error != null) return UnlockResult(current, error)
        val step = (proof as? UnlockProof.Approval)?.let { ApprovalCodes.matchingStep(current.config.approvalSecret!!, it.code, now) }
        return when (goal) {
            UnlockGoal.End -> UnlockResult(null)
            is UnlockGoal.Temporary -> UnlockResult(
                current.copy(
                    unlockedUntil = now + goal.minutes.coerceIn(1, 120) * MINUTE,
                    cooldownStartedAt = null, failedAttempts = 0, attemptsLockedUntil = null,
                    lastApprovalStep = step ?: current.lastApprovalStep,
                ),
            )
        }
    }

    private fun verify(s: StrictSession, proof: UnlockProof, now: Long): UnlockError? {
        val lockedAttempts = s.attemptsLockedUntil != null && now < s.attemptsLockedUntil
        val method = s.config.method
        return when (proof) {
            is UnlockProof.Pin -> when {
                method != UnlockMethod.PIN -> UnlockError.WRONG_METHOD
                lockedAttempts -> UnlockError.TOO_MANY_ATTEMPTS
                s.config.pin?.matches(proof.pin) == true -> null
                else -> UnlockError.WRONG_PIN
            }
            is UnlockProof.Approval -> {
                val step = s.config.approvalSecret?.let { ApprovalCodes.matchingStep(it, proof.code, now) }
                when {
                    method != UnlockMethod.APPROVAL -> UnlockError.WRONG_METHOD
                    lockedAttempts -> UnlockError.TOO_MANY_ATTEMPTS
                    step != null && step > s.lastApprovalStep -> null
                    else -> UnlockError.WRONG_CODE
                }
            }
            is UnlockProof.Charger -> when {
                method != UnlockMethod.CHARGER -> UnlockError.WRONG_METHOD
                proof.connected -> null
                else -> UnlockError.NOT_CHARGING
            }
            UnlockProof.Cooldown -> {
                val ready = cooldownReadyAt(s)
                when {
                    method != UnlockMethod.COOLDOWN -> UnlockError.WRONG_METHOD
                    ready != null && now >= ready -> null
                    else -> UnlockError.NOT_READY
                }
            }
            is UnlockProof.Schedules -> when {
                method != UnlockMethod.SCHEDULES -> UnlockError.WRONG_METHOD
                proof.anyFollowedActive -> UnlockError.SCHEDULE_ACTIVE
                else -> null
            }
            UnlockProof.Emergency -> null
        }
    }

    private fun failed(s: StrictSession, now: Long): StrictSession {
        val attempts = s.failedAttempts + 1
        // From the fifth mistake on: 30 s, 1 min, 2 min ... up to 1 hour.
        val wait = if (attempts >= 5) (30 * SECOND shl (attempts - 5).coerceAtMost(7)).coerceAtMost(HOUR) else null
        return s.copy(failedAttempts = attempts, attemptsLockedUntil = wait?.let { now + it })
    }
}

/** Decides which edits are allowed while Strict Mode holds: a blocking may be made stronger, never weaker. */
object StrictGuard {
    fun locks(session: StrictSession, blockingId: Long): Boolean =
        session.config.method != UnlockMethod.SCHEDULES || session.config.lockAll || blockingId in session.config.scheduleIds

    fun mayReplace(old: Blocking, new: Blocking?): Boolean {
        if (new == null) return false
        return (new.enabled || !old.enabled) &&
            (new.pausedUntil == null || new.pausedUntil == old.pausedUntil) &&
            new.conditions == old.conditions &&
            (new.blockLaunch || !old.blockLaunch) &&
            (new.blockNotifications || !old.blockNotifications) &&
            isAtLeastAsStrong(old.targets, new.targets)
    }

    /** Quick Block may be started or strengthened, but a running session cannot be stopped or shortened. */
    fun mayReplace(old: QuickBlock, new: QuickBlock, now: Long): Boolean {
        val phase = old.phase(now)
        if (phase == QuickPhase.Idle) return true
        return new.session == old.session &&
            (new.blockNotifications || !old.blockNotifications) &&
            isAtLeastAsStrong(old.targets, new.targets)
    }

    fun isAtLeastAsStrong(old: BlockTargets, new: BlockTargets): Boolean {
        if (old.mode != new.mode) return false
        val lists = if (old.mode == ListMode.BLOCKLIST) {
            new.apps.containsAll(old.apps) && new.websites.containsAll(old.websites) && new.keywords.containsAll(old.keywords)
        } else {
            // Emptying the web lists would lift the website restriction, so that counts as weaker.
            old.apps.containsAll(new.apps) && old.websites.containsAll(new.websites) &&
                old.keywords.containsAll(new.keywords) && new.hasWebRules == old.hasWebRules
        }
        return lists &&
            (new.blockAdult || !old.blockAdult) &&
            (new.blockUnsupportedBrowsers || !old.blockUnsupportedBrowsers) &&
            (new.blockPurchases || !old.blockPurchases) &&
            (old.newAppsSince == null || new.newAppsSince != null && new.newAppsSince <= old.newAppsSince)
    }
}
