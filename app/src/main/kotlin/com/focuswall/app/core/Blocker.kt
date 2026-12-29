package com.focuswall.app.core

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.focuswall.app.R
import com.focuswall.app.data.AppSettings
import com.focuswall.app.data.Backup
import com.focuswall.app.data.BackupUsage
import com.focuswall.app.data.InstalledApps
import com.focuswall.app.data.PackageFacts
import com.focuswall.app.data.ScheduleDao
import com.focuswall.app.data.ScheduleRow
import com.focuswall.app.data.Store
import com.focuswall.app.data.UsageDao
import com.focuswall.app.data.UsageRow
import com.focuswall.app.service.AdminReceiver
import com.focuswall.app.service.EventReceiver
import com.focuswall.app.service.GuardService
import com.focuswall.app.widget.Widgets
import com.focuswall.engine.BlockEngine
import com.focuswall.engine.Blocking
import com.focuswall.engine.Condition
import com.focuswall.engine.DAY
import com.focuswall.engine.Decision
import com.focuswall.engine.DomainSet
import com.focuswall.engine.EngineContext
import com.focuswall.engine.LocalTimes
import com.focuswall.engine.MINUTE
import com.focuswall.engine.MatchKind
import com.focuswall.engine.ParsedUrl
import com.focuswall.engine.Phase
import com.focuswall.engine.QUICK_BLOCK_ID
import com.focuswall.engine.QuickBlock
import com.focuswall.engine.QuickPhase
import com.focuswall.engine.SECOND
import com.focuswall.engine.STRICT_MODE_ID
import com.focuswall.engine.ScheduleStatus
import com.focuswall.engine.ScreenRules
import com.focuswall.engine.StrictConfig
import com.focuswall.engine.StrictGuard
import com.focuswall.engine.StrictLock
import com.focuswall.engine.StrictMode
import com.focuswall.engine.StrictSession
import com.focuswall.engine.Subject
import com.focuswall.engine.UnlockGoal
import com.focuswall.engine.UnlockMethod
import com.focuswall.engine.UnlockProof
import com.focuswall.engine.UnlockResult
import com.focuswall.engine.UsageKind
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Everything the person configured, plus the running Strict Mode session. */
data class Rules(
    val quick: QuickBlock,
    val schedules: List<Blocking>,
    val strict: StrictSession?,
    val settings: AppSettings,
)

/** One refused launch or page, shown on the block page. */
data class BlockEvent(
    val decision: Decision.Block,
    val pkg: String,
    val label: String,
    val host: String?,
    val time: Long,
)

/** Implemented by the accessibility service. */
interface ScreenController {
    fun goHome()
    fun foregroundPackage(): String?
    /** Reports the app in front again, e.g. after the screen was turned on. */
    fun rescan()
}

/**
 * Connects the outside world with the engine: keeps the rules, follows the app in front, records usage and shows
 * the block page. All tracking runs on one thread. Rules live in memory and are written through to storage.
 */
@Singleton
class Blocker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: Store,
    private val scheduleDao: ScheduleDao,
    private val usageDao: UsageDao,
    private val ledger: UsageLedger,
    private val installed: InstalledApps,
    private val surroundings: Surroundings,
    private val history: UsageHistory,
    val clock: DeviceClock,
) {
    private val errors = CoroutineExceptionHandler { _, e -> android.util.Log.e("FocusWall", "Background task failed", e) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1) + errors)
    private val writing = Mutex()

    private val _rules = MutableStateFlow<Rules?>(null)
    val rules: StateFlow<Rules?> = _rules.asStateFlow()
    private val _lastBlock = MutableStateFlow<BlockEvent?>(null)
    val lastBlock: StateFlow<BlockEvent?> = _lastBlock.asStateFlow()

    @Volatile private var facts = PackageFacts()
    @Volatile private var adult = DomainSet.EMPTY
    private var adultLoading = false
    @Volatile var controller: ScreenController? = null

    /** Android says the accessibility service is on, yet never connected it. */
    val serviceStalled: Boolean
        get() = controller == null && Permissions.accessibility(context) &&
            SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime() > 20 * SECOND

    // The app in front. Touched only on the tracking thread.
    private var currentPkg: String? = null
    private var currentPurchase = false
    private var currentUrl: ParsedUrl? = null
    private var accountedAt = 0L
    private var ledgerDay = 0L
    private var lastFlush = 0L
    private var lastMinute = 0L
    private var lastPhase: QuickPhase = QuickPhase.Idle
    private var lastAttempt: Pair<String, Long>? = null
    private var leaving: Leaving? = null
    private var started = false

    fun start() {
        if (started) return
        started = true
        listenToSystem()
        scope.launch {
            val strict = store.strict.get()
            clock.restore(strict != null, strict?.zoneId)
            val quick = store.quick.get() ?: QuickBlock()
            _rules.value = Rules(
                quick,
                scheduleDao.all().map { it.blocking.copy(id = it.id) },
                strict,
                store.settings.get() ?: AppSettings(),
            )
            lastPhase = quick.phase(clock.now())
            facts = installed.facts()
            reloadLedger()
            rulesChanged()
            tick()
            importHistory()
            val power = context.getSystemService(PowerManager::class.java)
            while (true) {
                // With the screen off nothing can be opened; alarms still deliver timer ends.
                if (power.isInteractive) tick()
                delay(if (power.isInteractive) 1500 else 5000)
            }
        }
    }

    suspend fun ready(): Rules = _rules.filterNotNull().first()

    // ---- Engine input ----

    fun engineContext(rules: Rules? = _rules.value): EngineContext {
        val now = clock.now()
        val zone = clock.zone()
        val startHour = rules?.settings?.dayStartHour ?: 0
        val base = EngineContext(
            now = now,
            zone = zone,
            dayStartHour = startHour,
            usageToday = ledger.entries(LocalTimes.dayStart(now, zone, startHour)),
            usageThisHour = ledger.entries(LocalTimes.hourStart(now, zone)),
            wifi = surroundings.wifi,
            location = surroundings.location,
            protectedApps = facts.protectedApps,
            essentialApps = facts.essentialApps,
            browsers = facts.browsers,
            installTimes = facts.installTimes,
            adultDomains = adult,
        )
        val session = rules?.strict ?: return base
        if (!isLocked(rules, base)) return base
        val sinceBoot = SystemClock.elapsedRealtime()
        return base.copy(
            strict = StrictLock(
                settingsPackages = if (session.config.blockSettings) ScreenRules.settingsPackages else emptySet(),
                restartLockUntil = if (session.config.lockAfterRestart && sinceBoot < StrictMode.RESTART_LOCK) {
                    now + StrictMode.RESTART_LOCK - sinceBoot
                } else {
                    null
                },
            ),
        )
    }

    private fun isLocked(rules: Rules, ctx: EngineContext): Boolean =
        StrictMode.isLocked(rules.strict, ctx.now, followedActive(rules, ctx))

    private fun followedActive(rules: Rules, ctx: EngineContext): Boolean {
        val ids = rules.strict?.config?.scheduleIds ?: return false
        return rules.schedules.any { it.id in ids && BlockEngine.status(it, ctx) is ScheduleStatus.Active }
    }

    /** True while Strict Mode restrictions hold right now. */
    fun strictLocked(): Boolean {
        val rules = _rules.value ?: return false
        return rules.strict != null && isLocked(rules, engineContext(rules.copy(strict = null)))
    }

    fun followedActive(): Boolean = _rules.value?.let { followedActive(it, engineContext(it.copy(strict = null))) } ?: false

    /** Strict Mode options that act on system screens, or null when nothing is locked. */
    fun strictOptions(): StrictConfig? = _rules.value?.strict?.config?.takeIf { strictLocked() }

    val launcher: String? get() = facts.launcher

    // ---- Tracking ----

    /** [visible] holds other apps on screen at the same time, e.g. in split screen. */
    fun onScreen(pkg: String, className: String?, visible: List<String> = emptyList()) {
        scope.launch {
            if (_rules.value == null || pkg in TRANSIENT) return@launch
            if (className != null || pkg != currentPkg) currentPurchase = ScreenRules.isPurchaseScreen(pkg, className.orEmpty())
            val launch = pkg != currentPkg
            if (launch) {
                account()
                currentPkg = pkg
                currentUrl = null
            }
            val blocked = check(if (launch) Phase.LAUNCH else Phase.IN_USE)
            if (launch && !blocked) record(UsageKind.APP, pkg, launches = 1)
            for (other in visible) if (other != pkg && other !in TRANSIENT) checkOther(other)
        }
    }

    /** [url] is null when the address bar shows something that is not an address. */
    fun onUrl(browser: String, url: ParsedUrl?) {
        scope.launch {
            if (browser != currentPkg || url == currentUrl) return@launch
            account()
            val newSite = url != null && url.host != currentUrl?.host
            currentUrl = url
            val blocked = check(if (newSite) Phase.LAUNCH else Phase.IN_USE)
            if (newSite && !blocked) record(UsageKind.SITE, url!!.host, launches = 1)
        }
    }

    fun onScreenOff() {
        scope.launch {
            account()
            ledger.flush()
        }
    }

    private fun listenToSystem() {
        val screen = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) {
                    onScreenOff()
                } else {
                    controller?.rescan()
                    refresh()
                }
            }
        }
        val screenFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(context, screen, screenFilter, ContextCompat.RECEIVER_NOT_EXPORTED)
        val packages = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = onPackagesChanged()
        }
        val packageFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(context, packages, packageFilter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun refresh() {
        scope.launch { if (_rules.value != null) tick() }
    }

    fun onPackagesChanged() {
        scope.launch {
            facts = installed.facts()
            tick()
        }
    }

    private fun decide(subject: Subject, ctx: EngineContext): Decision {
        val r = _rules.value ?: return Decision.Allow
        return BlockEngine.decide(subject, r.quick, r.schedules, ctx)
    }

    private fun check(phase: Phase): Boolean {
        val pkg = currentPkg ?: return false
        val ctx = engineContext()
        // An address change is a launch of the site, not of the browser around it.
        val appPhase = if (currentUrl != null) Phase.IN_USE else phase
        val app = decide(Subject.App(pkg, appPhase, currentPurchase), ctx)
        if (app is Decision.Block) {
            present(app, pkg, null)
            return true
        }
        val url = currentUrl ?: return false
        if (isLeaving(url.host)) return false
        val web = decide(Subject.Web(pkg, url, phase), ctx)
        if (web is Decision.Block) {
            present(web, pkg, url.host)
            return true
        }
        return false
    }

    /** The browser needs a moment to move on from [host]; until then its address bar still shows the blocked page. */
    fun onLeavingPage(host: String) {
        scope.launch { leaving = Leaving(host, SystemClock.elapsedRealtime()) }
    }

    private class Leaving(val host: String, val since: Long, var seenAt: Long? = null)

    /** Counts from when the browser is back on screen, which can take a while on a slow phone. */
    private fun isLeaving(host: String): Boolean {
        val l = leaving ?: return false
        val now = SystemClock.elapsedRealtime()
        val seen = l.seenAt ?: now.also { l.seenAt = it }
        if (host == l.host && now - seen < 10 * SECOND && seen - l.since < MINUTE) return true
        leaving = null
        return false
    }

    /** Known at once this way; the system may report the block page seconds later. */
    fun onBlockPageShown() = onScreen(context.packageName, null)

    private fun checkOther(pkg: String) {
        val decision = decide(Subject.App(pkg, Phase.IN_USE), engineContext()) as? Decision.Block ?: return
        // Home closes the split screen. Only then the block page, or home would cover it.
        controller?.goHome()
        scope.launch {
            delay(500)
            present(decision, pkg, null)
        }
    }

    private fun present(decision: Decision.Block, pkg: String, host: String?) {
        val key = host ?: pkg
        val elapsed = SystemClock.elapsedRealtime()
        val last = lastAttempt
        if (last != null && last.first == key && elapsed - last.second < 1200) return
        lastAttempt = key to elapsed
        // On a slow phone the block page may need several tries to appear. That is still one attempt.
        if (last == null || last.first != key || elapsed - last.second > 3 * SECOND) {
            record(if (host != null) UsageKind.SITE else UsageKind.APP, key, blocked = 1)
        }
        _lastBlock.value = BlockEvent(decision, pkg, installed.label(pkg), host, clock.now())
        runCatching { context.startActivity(BlockActivityIntents.show(context)) }
        // If the block page could not appear, leave the app at least.
        scope.launch {
            delay(1000)
            val screen = controller ?: return@launch
            val front = screen.foregroundPackage()
            if (front == pkg && decide(Subject.App(pkg, Phase.IN_USE), engineContext()) is Decision.Block) screen.goHome()
        }
    }

    fun shouldHideNotification(pkg: String): Boolean {
        if (_rules.value == null) return false
        return decide(Subject.App(pkg, Phase.NOTIFICATION), engineContext()) is Decision.Block
    }

    /** Shows the block page for one of this app's own system pages. */
    fun presentStrictSettings(pkg: String) {
        scope.launch {
            present(
                Decision.Block(STRICT_MODE_ID, "", MatchKind.STRICT_SETTINGS, emptyList(), null),
                pkg, null,
            )
            // Going home at the same moment would hide the block page, so that is only the second line of defence.
            delay(700)
            controller?.let { if (it.foregroundPackage() == pkg) it.goHome() }
        }
    }

    private fun record(kind: UsageKind, item: String, millis: Long = 0, launches: Int = 0, blocked: Int = 0) {
        ledger.add(LocalTimes.hourStart(clock.now(), clock.zone()), kind, item, millis, launches, blocked)
    }

    /** Books the time since the last call to the app and website in front. */
    private fun account() {
        val elapsed = SystemClock.elapsedRealtime()
        // A long gap means the process was asleep, not that the app was used.
        val spent = (elapsed - accountedAt).takeIf { it in 1..10 * SECOND } ?: 0
        accountedAt = elapsed
        val pkg = currentPkg ?: return
        if (spent == 0L || pkg == context.packageName) return
        if (context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        record(UsageKind.APP, pkg, millis = spent)
        val url = currentUrl ?: return
        record(UsageKind.SITE, url.host, millis = spent)
        val rules = _rules.value ?: return
        val limited = rules.schedules.filter { s -> s.enabled && s.targets.hasWebRules && s.conditions.any { it is Condition.Usage } }
        if (limited.isEmpty()) return
        val ctx = engineContext(rules)
        for (s in limited) if (BlockEngine.matchesByKeywordOnly(s, url, ctx)) record(UsageKind.RULE, s.id.toString(), millis = spent)
    }

    private suspend fun tick() {
        val rules = _rules.value ?: return
        account()
        val now = clock.now()
        followQuickBlock(rules, now)
        followStrictMode(now)
        if (currentPkg != null) check(Phase.IN_USE)

        val elapsed = SystemClock.elapsedRealtime()
        if (elapsed - lastFlush > 15 * SECOND) {
            lastFlush = elapsed
            ledger.flush()
        }
        if (elapsed - lastMinute > MINUTE || lastMinute == 0L) {
            lastMinute = elapsed
            clock.sync()
            observeSurroundings()
            GuardService.update(context, this)
            if (LocalTimes.dayStart(now, clock.zone(), rules.settings.dayStartHour) != ledgerDay) reloadLedger()
            Widgets.updateAll(context)
        }
    }

    private suspend fun followQuickBlock(rules: Rules, now: Long) {
        val phase = rules.quick.phase(now)
        if (phase == lastPhase) return
        val before = lastPhase
        lastPhase = phase
        if (rules.quick.session != null) {
            when (phase) {
                is QuickPhase.Break -> Notifications.event(context, R.string.notify_break_title, R.string.notify_break_text)
                is QuickPhase.Focus -> if (before is QuickPhase.Break) {
                    Notifications.event(context, R.string.notify_focus_title, R.string.notify_focus_text)
                }
                QuickPhase.Idle -> {
                    Notifications.event(context, R.string.notify_done_title, R.string.notify_done_text)
                    change { it.copy(quick = it.quick.stop()) }
                }
            }
        }
        scheduleAlarm()
        Widgets.updateAll(context)
    }

    private suspend fun followStrictMode(now: Long) {
        val session = _rules.value?.strict ?: return
        val next = StrictMode.tick(session, now)
        if (next == session) return
        change { it.copy(strict = next) }
        if (next == null) {
            strictEnded()
            Notifications.event(context, R.string.notify_strict_end_title, R.string.notify_strict_end_text)
        }
    }

    private suspend fun reloadLedger() {
        val start = LocalTimes.dayStart(clock.now(), clock.zone(), _rules.value?.settings?.dayStartHour ?: 0)
        ledgerDay = start
        ledger.reload(start)
    }

    /** Fills gaps from the system's own usage history, e.g. from before the app was installed. */
    fun importHistory() {
        scope.launch(Dispatchers.IO) {
            ledger.flush()
            val rows = history.read(clock.now(), clock.zone())
            if (rows.isNotEmpty()) usageDao.mergeAll(rows)
            usageDao.prune(clock.now() - 400 * DAY)
            reloadLedger()
        }
    }

    suspend fun flushUsage() = ledger.flush()

    // ---- Changes ----

    /** Applies [edit] to the rules in memory and stores whatever changed. */
    private suspend fun change(edit: (Rules) -> Rules) = writing.withLock { apply(edit) }

    private suspend fun apply(edit: (Rules) -> Rules) {
        val old = ready()
        val new = edit(old)
        _rules.value = new
        if (new.quick != old.quick) store.quick.set(new.quick)
        if (new.strict != old.strict) store.strict.set(new.strict)
        if (new.settings != old.settings) store.settings.set(new.settings)
        rulesChanged()
    }

    private suspend fun rulesChanged() {
        val rules = _rules.value ?: return
        if ((rules.quick.targets.blockAdult || rules.schedules.any { it.targets.blockAdult })) loadAdultDomains()
        observeSurroundings()
        GuardService.update(context, this)
        scheduleAlarm()
        Widgets.updateAll(context)
    }

    private fun observeSurroundings() {
        val conditions = _rules.value?.schedules.orEmpty().filter { it.enabled }.flatMap { it.conditions }
        surroundings.observe(conditions.any { it is Condition.Wifi }, conditions.any { it is Condition.Location })
    }

    private fun loadAdultDomains() {
        if (adultLoading) return
        adultLoading = true
        scope.launch(Dispatchers.IO) {
            adult = context.assets.open("adult-domains.dat").use { raw ->
                GZIPInputStream(raw).bufferedReader().useLines { DomainSet.of(it) }
            }
            refresh()
        }
    }

    fun serviceNeeded(): Boolean {
        val r = _rules.value ?: return false
        return r.strict != null || r.schedules.any { it.enabled } || r.quick.phase(clock.now()) != QuickPhase.Idle
    }

    /** True while a schedule depends on location or on the Wi-Fi name, which Android treats as location too. */
    fun locationNeeded(): Boolean = _rules.value?.schedules.orEmpty()
        .any { s -> s.enabled && s.conditions.any { it is Condition.Location || it is Condition.Wifi } }

    private fun scheduleAlarm() {
        val rules = _rules.value ?: return
        val now = clock.now()
        val quick = when (val p = rules.quick.phase(now)) {
            is QuickPhase.Focus -> p.until
            is QuickPhase.Break -> p.until
            QuickPhase.Idle -> null
        }
        val next = listOfNotNull(quick, rules.strict?.let { StrictMode.nextChange(it, now) }).minOrNull()
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = PendingIntent.getBroadcast(
            context, 1, Intent(context, EventReceiver::class.java).setAction(EventReceiver.ACTION_TICK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (next == null) {
            alarms.cancel(intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + next - now + 250, intent)
        }
    }

    /** Strict Mode refuses edits that would weaken a locked blocking. Every function below returns false then. */
    private fun mayChange(old: Blocking, new: Blocking?): Boolean {
        val session = _rules.value?.strict ?: return true
        if (!strictLocked() || !StrictGuard.locks(session, old.id)) return true
        return StrictGuard.mayReplace(old, new)
    }

    fun isScheduleLocked(id: Long): Boolean {
        val session = _rules.value?.strict ?: return false
        return strictLocked() && StrictGuard.locks(session, id)
    }

    suspend fun saveSchedule(blocking: Blocking): Boolean = writing.withLock {
        val old = ready().schedules.firstOrNull { it.id == blocking.id }
        if (old != null && !mayChange(old, blocking)) return@withLock false
        val saved = if (old == null) {
            blocking.copy(id = scheduleDao.insert(ScheduleRow(blocking = blocking.copy(id = 0))))
        } else {
            scheduleDao.upsert(ScheduleRow(blocking.id, blocking))
            blocking
        }
        apply { r -> r.copy(schedules = if (old == null) r.schedules + saved else r.schedules.map { if (it.id == saved.id) saved else it }) }
        true
    }.also { refresh() }

    suspend fun deleteSchedule(id: Long): Boolean = writing.withLock {
        val old = ready().schedules.firstOrNull { it.id == id } ?: return@withLock true
        if (!mayChange(old, null)) return@withLock false
        scheduleDao.delete(id)
        apply { r -> r.copy(schedules = r.schedules.filter { it.id != id }) }
        true
    }

    suspend fun saveQuick(edit: (QuickBlock) -> QuickBlock): Boolean = writing.withLock {
        val rules = ready()
        val new = edit(rules.quick)
        val session = rules.strict
        val locked = session != null && strictLocked() && StrictGuard.locks(session, QUICK_BLOCK_ID)
        if (locked && !StrictGuard.mayReplace(rules.quick, new, clock.now())) return@withLock false
        apply { it.copy(quick = new) }
        true
    }.also {
        lastPhase = _rules.value?.quick?.phase(clock.now()) ?: QuickPhase.Idle
        refresh()
    }

    suspend fun startQuick() = saveQuick { it.start(clock.now()) }
    suspend fun stopQuick() = saveQuick { it.stop() }

    /** Settings that would soften Strict Mode are ignored while it holds. */
    suspend fun saveSettings(edit: (AppSettings) -> AppSettings): Boolean = writing.withLock {
        val old = ready().settings
        val new = edit(old)
        if (new.dayStartHour != old.dayStartHour && strictLocked()) return@withLock false
        apply { it.copy(settings = new) }
        if (new.dayStartHour != old.dayStartHour) reloadLedger()
        true
    }

    // ---- Strict Mode ----

    suspend fun startStrict(config: StrictConfig): Boolean = writing.withLock {
        val rules = ready()
        if (rules.strict != null) return@withLock false
        val zone = clock.zone().id
        clock.setGuard(true, zone)
        val session = StrictMode.start(config, clock.now()).copy(zoneId = zone)
        apply { it.copy(strict = session) }
        store.strictDraft.set(config.copy(pin = null, approvalSecret = null))
        true
    }.also { refresh() }

    suspend fun editStrict(edit: (StrictSession, Long) -> StrictSession) =
        change { r -> r.strict?.let { r.copy(strict = edit(it, clock.now())) } ?: r }

    suspend fun unlock(proof: UnlockProof, goal: UnlockGoal): UnlockResult = writing.withLock {
        val session = ready().strict ?: return@withLock UnlockResult(null)
        val result = withContext(Dispatchers.Default) { StrictMode.unlock(session, proof, goal, clock.now()) }
        apply { it.copy(strict = result.session) }
        if (result.session == null) strictEnded()
        result
    }

    suspend fun unlockWithCharger(goal: UnlockGoal) = unlock(UnlockProof.Charger(surroundings.isCharging()), goal)
    suspend fun unlockWithSchedules() = unlock(UnlockProof.Schedules(followedActive()), UnlockGoal.End)
    fun isCharging() = surroundings.isCharging()

    /** Once Strict Mode is over nothing may stand in the way of uninstalling. */
    private suspend fun strictEnded() {
        clock.setGuard(false, null)
        AdminReceiver.deactivate(context)
        Widgets.updateAll(context)
    }

    fun followsSchedules(): Boolean = _rules.value?.strict?.config?.method == UnlockMethod.SCHEDULES

    // ---- Backup ----

    suspend fun createBackup(withUsage: Boolean): Backup {
        ledger.flush()
        val r = ready()
        val usage = if (withUsage) usageDao.all().map { BackupUsage(it.hour, it.kind, it.item, it.millis, it.launches, it.blocked) } else emptyList()
        return Backup(createdAt = System.currentTimeMillis(), settings = r.settings, quick = r.quick.stop(), schedules = r.schedules, usage = usage)
    }

    /** Replaces schedules, Quick Block and settings. Refused during Strict Mode. */
    suspend fun restore(backup: Backup): Boolean = writing.withLock {
        val rules = ready()
        if (rules.strict != null) return@withLock false
        scheduleDao.replaceAll(backup.schedules.map { ScheduleRow(blocking = it.copy(id = 0)) })
        if (backup.usage.isNotEmpty()) {
            usageDao.mergeAll(backup.usage.map { UsageRow(it.h, it.k, it.i, it.m, it.l, it.b) }.filter { it.kind != UsageKind.RULE })
        }
        val saved = scheduleDao.all().map { it.blocking.copy(id = it.id) }
        apply {
            it.copy(
                quick = backup.quick.stop(),
                schedules = saved,
                settings = backup.settings.copy(
                    onboardingDone = it.settings.onboardingDone,
                    accessibilityConsent = it.settings.accessibilityConsent,
                    dayStartHour = backup.settings.dayStartHour.coerceIn(0, 23),
                ),
            )
        }
        reloadLedger()
        true
    }

    suspend fun clearUsage(): Boolean {
        if (strictLocked()) return false
        ledger.flush()
        usageDao.clear()
        reloadLedger()
        return true
    }

    private companion object {
        /** Short-lived system dialogs. They do not count as leaving the app underneath. */
        val TRANSIENT = setOf(
            "android", "com.android.systemui", "com.google.android.permissioncontroller", "com.android.permissioncontroller",
            "com.android.intentresolver", "com.google.android.gms", "com.android.credentialmanager",
        )
    }
}
