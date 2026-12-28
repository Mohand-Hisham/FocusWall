package com.focuswall.app.ui.stats

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focuswall.app.core.Blocker
import com.focuswall.app.core.Permissions
import com.focuswall.app.data.InstalledApps
import com.focuswall.app.data.UsageDao
import com.focuswall.app.data.UsageRow
import com.focuswall.app.ui.common.weekDays
import com.focuswall.engine.LocalTimes
import com.focuswall.engine.UsageKind
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

enum class Span { DAY, WEEK }
enum class Metric { TIME, LAUNCHES, BLOCKED }

data class StatsQuery(
    val span: Span = Span.DAY,
    /** 0 is the current day or week, -1 the one before. */
    val offset: Int = 0,
    val metric: Metric = Metric.TIME,
    val kind: UsageKind = UsageKind.APP,
    /** Restricts the chart to one app or website. */
    val item: String? = null,
)

data class Totals(val millis: Long = 0, val launches: Int = 0, val blocked: Int = 0) {
    operator fun plus(r: UsageRow) = Totals(millis + r.millis, launches + r.launches, blocked + r.blocked)
    fun of(metric: Metric): Long = when (metric) {
        Metric.TIME -> millis
        Metric.LAUNCHES -> launches.toLong()
        Metric.BLOCKED -> blocked.toLong()
    }
}

data class StatsItem(val key: String, val label: String, val totals: Totals)

data class StatsState(
    val query: StatsQuery,
    val firstDay: LocalDate,
    /** Local hour of the first bar in the day view. */
    val dayStartHour: Int,
    val total: Totals,
    val bars: List<Long>,
    val items: List<StatsItem>,
    val usageAccess: Boolean,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StatsViewModel @Inject constructor(
    private val blocker: Blocker,
    private val dao: UsageDao,
    private val installed: InstalledApps,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val _query = MutableStateFlow(StatsQuery())
    val query = _query.asStateFlow()

    val state = combine(_query, blocker.rules.filterNotNull().map { it.settings.dayStartHour }) { q, h -> q to h }
        .flatMapLatest { (q, startHour) ->
            val zone = blocker.clock.zone()
            val today = LocalTimes.logicalDate(blocker.clock.now(), zone, startHour)
            val first = when (q.span) {
                Span.DAY -> today.plusDays(q.offset.toLong())
                Span.WEEK -> {
                    val back = context.weekDays().indexOf(today.dayOfWeek)
                    today.minusDays(back.toLong()).plusWeeks(q.offset.toLong())
                }
            }
            val days = if (q.span == Span.DAY) 1 else 7
            // Bar edges come from the calendar, so days with a clock change stay correct.
            val edges = if (q.span == Span.DAY) {
                (0..24).map { LocalTimes.at(first, (startHour + it) * 60, zone) }
            } else {
                (0..7).map { LocalTimes.dayStart(first.plusDays(it.toLong()), zone, startHour) }
            }
            dao.observeBetween(edges.first(), LocalTimes.dayStart(first.plusDays(days.toLong()), zone, startHour))
                .map { rows -> build(q, first, startHour, edges, rows) }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(2000), null)

    init {
        blocker.importHistory()
        viewModelScope.launch {
            while (true) {
                blocker.flushUsage()
                delay(5000)
            }
        }
    }

    fun edit(change: (StatsQuery) -> StatsQuery) { _query.value = change(_query.value) }

    private fun build(q: StatsQuery, first: LocalDate, startHour: Int, edges: List<Long>, all: List<UsageRow>): StatsState {
        val hidden = setOfNotNull(blocker.launcher, context.packageName, "com.android.systemui")
        val rows = all.filter { it.kind == q.kind && it.item !in hidden }
        val chartRows = rows.filter { q.item == null || it.item == q.item }
        val bars = LongArray(edges.size - 1)
        for (r in chartRows) {
            val index = edges.indexOfLast { it <= r.hour }.coerceIn(bars.indices)
            bars[index] += Totals().plus(r).of(q.metric)
        }
        val items = rows.groupBy { it.item }.map { (key, list) ->
            StatsItem(key, if (q.kind == UsageKind.APP) installed.label(key) else key, list.fold(Totals()) { t, r -> t + r })
        }.filter { it.totals.of(q.metric) > 0 }.sortedByDescending { it.totals.of(q.metric) }
        return StatsState(q, first, startHour, chartRows.fold(Totals()) { t, r -> t + r }, bars.toList(), items, Permissions.usageAccess(context))
    }
}
