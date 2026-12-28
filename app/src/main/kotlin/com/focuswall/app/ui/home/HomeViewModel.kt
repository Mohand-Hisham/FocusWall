package com.focuswall.app.ui.home

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focuswall.app.R
import com.focuswall.app.core.Blocker
import com.focuswall.app.ui.more.Health
import com.focuswall.engine.BlockEngine
import com.focuswall.engine.Blocking
import com.focuswall.engine.Condition
import com.focuswall.engine.QUICK_BLOCK_ID
import com.focuswall.engine.QuickBlock
import com.focuswall.engine.QuickPhase
import com.focuswall.engine.ScheduleStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class Limit(val used: Long, val total: Long, val launches: Boolean)

data class ScheduleItem(val blocking: Blocking, val status: ScheduleStatus, val locked: Boolean, val limits: List<Limit>)

data class HomeState(
    val now: Long,
    val quick: QuickBlock,
    val phase: QuickPhase,
    val quickLocked: Boolean,
    val schedules: List<ScheduleItem>,
    val strictLocked: Boolean,
    val missing: List<Health>,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val blocker: Blocker,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val seconds = flow { while (true) { emit(Unit); delay(1000) } }
    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val messages = _messages.asSharedFlow()

    val state = combine(blocker.rules.filterNotNull(), seconds) { rules, _ ->
        val ctx = blocker.engineContext(rules)
        HomeState(
            now = ctx.now,
            quick = rules.quick,
            phase = rules.quick.phase(ctx.now),
            quickLocked = blocker.isScheduleLocked(QUICK_BLOCK_ID),
            schedules = rules.schedules.map { b ->
                ScheduleItem(b, BlockEngine.status(b, ctx), blocker.isScheduleLocked(b.id), b.conditions.mapNotNull {
                    when (it) {
                        is Condition.Usage -> Limit(BlockEngine.usedMillis(b, it.period, ctx), it.minutes * 60_000L, false)
                        is Condition.Launches -> Limit(BlockEngine.launches(b, it.period, ctx).toLong(), it.launches.toLong(), true)
                        else -> null
                    }
                })
            },
            strictLocked = blocker.strictLocked(),
            missing = Health.missing(context, rules) + listOf(Health.ACCESSIBILITY).filter { blocker.serviceStalled },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(2000), null)

    /** Runs an edit and explains when Strict Mode refused it. */
    private fun attempt(action: suspend () -> Boolean) {
        viewModelScope.launch { if (!action()) _messages.tryEmit(R.string.locked_by_strict) }
    }

    fun toggleQuick() = attempt {
        val quick = blocker.ready().quick
        if (quick.phase(blocker.clock.now()) == QuickPhase.Idle) blocker.startQuick() else blocker.stopQuick()
    }

    fun saveQuick(edit: (QuickBlock) -> QuickBlock) = attempt { blocker.saveQuick(edit) }
    fun setEnabled(b: Blocking, enabled: Boolean) = attempt { blocker.saveSchedule(b.copy(enabled = enabled, pausedUntil = null)) }
    fun pause(b: Blocking, minutes: Int?) = attempt {
        blocker.saveSchedule(b.copy(pausedUntil = minutes?.let { blocker.clock.now() + it * 60_000L } ?: Long.MAX_VALUE))
    }
    fun resume(b: Blocking) = attempt { blocker.saveSchedule(b.copy(pausedUntil = null)) }
    fun duplicate(b: Blocking) = attempt { blocker.saveSchedule(b.copy(id = 0, name = context.getString(R.string.copy_of, b.name))) }
    fun delete(b: Blocking) = attempt { blocker.deleteSchedule(b.id) }
}
