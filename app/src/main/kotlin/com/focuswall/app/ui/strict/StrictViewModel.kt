package com.focuswall.app.ui.strict

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focuswall.app.core.Blocker
import com.focuswall.app.core.Permissions
import com.focuswall.app.data.Store
import com.focuswall.engine.ApprovalCodes
import com.focuswall.engine.Blocking
import com.focuswall.engine.Pairing
import com.focuswall.engine.PinHash
import com.focuswall.engine.StrictConfig
import com.focuswall.engine.StrictMode
import com.focuswall.engine.StrictSession
import com.focuswall.engine.UnlockError
import com.focuswall.engine.UnlockGoal
import com.focuswall.engine.UnlockMethod
import com.focuswall.engine.UnlockProof
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class StrictState(
    val now: Long,
    val session: StrictSession?,
    val locked: Boolean,
    val followedActive: Boolean,
    val charging: Boolean,
    val schedules: List<Blocking>,
    val accessibility: Boolean,
)

/** False while the schedule is switched off or paused, so that following it would lock nothing. */
fun Blocking.runs(now: Long): Boolean = enabled && !isPaused(now)

@HiltViewModel
class StrictViewModel @Inject constructor(
    private val blocker: Blocker,
    private val store: Store,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val seconds = flow { while (true) { emit(Unit); delay(1000) } }

    val state = combine(blocker.rules.filterNotNull(), seconds) { rules, _ ->
        StrictState(
            blocker.clock.now(), rules.strict, blocker.strictLocked(), blocker.followedActive(), blocker.isCharging(),
            rules.schedules, Permissions.accessibility(context),
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(2000), null)

    private val _config = MutableStateFlow(StrictConfig())
    val config = _config.asStateFlow()
    /** Shown as a QR code until the trusted person's first code proves that the pairing worked. */
    private val _pairing = MutableStateFlow<Pairing?>(null)
    val pairing = _pairing.asStateFlow()

    init {
        viewModelScope.launch {
            val approver = store.approver.get()
            store.strictDraft.get()?.let { draft ->
                _config.value = draft.copy(
                    preventUninstall = draft.preventUninstall && Permissions.deviceAdmin(context),
                    scheduleIds = draft.scheduleIds intersect blocker.ready().schedules.map { it.id }.toSet(),
                )
            }
            _config.value = _config.value.copy(approvalSecret = approver?.secret, approverName = approver?.name.orEmpty())
        }
    }

    fun edit(change: (StrictConfig) -> StrictConfig) { _config.value = change(_config.value) }

    /** Schedules that existed when the person went to create one. */
    private var before: Set<Long>? = null

    fun creatingSchedule() { before = state.value?.schedules.orEmpty().map { it.id }.toSet() }

    /** Back from the editor: a schedule created there is meant to be followed. */
    fun backFromEditor() {
        val old = before ?: return
        before = null
        viewModelScope.launch {
            val created = blocker.ready().schedules.map { it.id }.toSet() - old
            edit { it.copy(scheduleIds = it.scheduleIds + created) }
        }
    }

    fun toggleDay(id: Long, day: Int) = changeSchedule(id) { it.toggleDay(day) }
    fun switchOn(id: Long) = changeSchedule(id) { it.copy(enabled = true, pausedUntil = null) }

    private fun changeSchedule(id: Long, change: (Blocking) -> Blocking) {
        viewModelScope.launch { blocker.ready().schedules.firstOrNull { it.id == id }?.let { blocker.saveSchedule(change(it)) } }
    }

    fun beginPairing(name: String) { _pairing.value = Pairing.create(name.trim()) }
    fun cancelPairing() { _pairing.value = null }

    fun confirmPairing(code: String): Boolean {
        val p = _pairing.value ?: return false
        if (ApprovalCodes.matchingStep(p.secret, code, blocker.clock.now()) == null) return false
        _pairing.value = null
        edit { it.copy(approvalSecret = p.secret, approverName = p.name) }
        viewModelScope.launch { store.approver.set(p) }
        return true
    }

    fun forgetApprover() {
        edit { it.copy(approvalSecret = null, approverName = "") }
        viewModelScope.launch { store.approver.set(null) }
    }

    /** Null when Strict Mode can start; otherwise what is missing. */
    fun problem(c: StrictConfig, pin: String, repeat: String): Int? = when (c.method) {
        UnlockMethod.PIN -> when {
            !PinHash.isValid(pin) -> com.focuswall.app.R.string.error_pin_format
            pin != repeat -> com.focuswall.app.R.string.error_pin_repeat
            else -> null
        }
        UnlockMethod.APPROVAL -> if (c.approvalSecret == null) com.focuswall.app.R.string.error_not_paired else null
        UnlockMethod.SCHEDULES -> {
            val followed = state.value?.schedules.orEmpty().filter { it.id in c.scheduleIds }
            when {
                followed.isEmpty() -> com.focuswall.app.R.string.error_no_schedules
                followed.any { !it.runs(blocker.clock.now()) } -> com.focuswall.app.R.string.error_schedule_off
                else -> null
            }
        }
        else -> null
    }

    fun start(pin: String) {
        viewModelScope.launch {
            val c = _config.value
            val hash = if (c.method == UnlockMethod.PIN) withContext(Dispatchers.Default) { PinHash.create(pin) } else null
            blocker.startStrict(
                c.copy(pin = hash, approvalSecret = c.approvalSecret.takeIf { _ -> c.method == UnlockMethod.APPROVAL }),
            )
        }
    }

    fun extend(minutes: Int) = change { s, now -> StrictMode.extendTimer(s, minutes, now) }
    fun startCooldown() = change(StrictMode::startCooldown)
    fun cancelCooldown() = change { s, _ -> StrictMode.cancelCooldown(s) }
    fun requestEmergency() = change(StrictMode::requestEmergency)
    fun cancelEmergency() = change { s, _ -> StrictMode.cancelEmergency(s) }
    fun relock() = change { s, _ -> s.copy(unlockedUntil = null) }

    private fun change(edit: (StrictSession, Long) -> StrictSession) {
        viewModelScope.launch {
            blocker.editStrict(edit)
            blocker.refresh()
        }
    }

    fun unlock(proof: UnlockProof, goal: UnlockGoal, onResult: (UnlockError?) -> Unit) {
        viewModelScope.launch {
            val result = when (proof) {
                is UnlockProof.Charger -> blocker.unlockWithCharger(goal)
                is UnlockProof.Schedules -> blocker.unlockWithSchedules()
                else -> blocker.unlock(proof, goal)
            }
            onResult(result.error)
        }
    }
}
