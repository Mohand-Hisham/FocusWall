package com.focuswall.app.ui.schedule

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focuswall.app.R
import com.focuswall.app.ui.common.Confirm
import com.focuswall.app.ui.common.DayPicker
import com.focuswall.app.ui.common.Hint
import com.focuswall.app.ui.common.LinkRow
import com.focuswall.app.ui.common.Page
import com.focuswall.app.ui.common.Panel
import com.focuswall.app.ui.common.SectionTitle
import com.focuswall.app.ui.common.SwitchRow
import com.focuswall.app.ui.common.condition
import com.focuswall.app.ui.common.scheduleIcons
import com.focuswall.app.ui.common.targetsSummary
import com.focuswall.engine.Blocking
import com.focuswall.engine.Condition
import com.focuswall.engine.Interval
import com.focuswall.engine.Period

enum class ConditionKind(val title: Int, val hint: Int, val icon: ImageVector) {
    TIME(R.string.condition_time, R.string.condition_time_hint, Icons.Rounded.Schedule),
    USAGE(R.string.condition_usage, R.string.condition_usage_hint, Icons.Rounded.HourglassBottom),
    LAUNCHES(R.string.condition_launches, R.string.condition_launches_hint, Icons.Rounded.TouchApp),
    LOCATION(R.string.condition_location, R.string.condition_location_hint, Icons.Rounded.LocationOn),
    WIFI(R.string.condition_wifi, R.string.condition_wifi_hint, Icons.Rounded.Wifi),
    ;

    fun of(b: Blocking): Condition? = b.conditions.firstOrNull { of(it) == this }

    companion object {
        fun of(c: Condition): ConditionKind = when (c) {
            is Condition.Time -> TIME
            is Condition.Usage -> USAGE
            is Condition.Launches -> LAUNCHES
            is Condition.Location -> LOCATION
            is Condition.Wifi -> WIFI
        }
    }
}

@Composable
fun ScheduleScreen(onBack: () -> Unit, model: ScheduleViewModel = hiltViewModel()) {
    val draft by model.draft.collectAsStateWithLifecycle()
    val d = draft ?: return
    val context = LocalContext.current
    var picking by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<ConditionKind?>(null) }
    var leaving by rememberSaveable { mutableStateOf(false) }

    if (picking) {
        BackHandler { picking = false }
        TargetsPicker(d.blocking.targets, { t -> model.edit { it.copy(targets = t) } }) { picking = false }
        return
    }
    val leave = { if (d.changed && !(d.original == null && d.blocking.name.isBlank() && d.blocking.targets.isEmpty)) leaving = true else onBack() }
    BackHandler { leave() }
    ScheduleContent(
        d, leave, { picking = true }, { editing = it }, model::edit, model::remove,
        onSave = {
            model.save({ error ->
                val text = when (error) {
                    SaveError.NAME -> R.string.error_name
                    SaveError.EMPTY -> R.string.error_nothing_chosen
                    SaveError.TIME -> R.string.error_time
                    SaveError.LOCKED -> R.string.locked_by_strict
                }
                Toast.makeText(context, text, Toast.LENGTH_LONG).show()
            }, onBack)
        },
    )
    editing?.let { kind -> ConditionDialog(kind, kind.of(d.blocking), model, { editing = null }) { model.put(it); editing = null } }
    if (leaving) {
        Confirm(
            stringResource(R.string.discard_title), stringResource(R.string.discard_text), stringResource(R.string.discard),
            { leaving = false }, onBack,
        )
    }
}

@Composable
fun ScheduleContent(
    d: Draft, onBack: () -> Unit, onPick: () -> Unit, onCondition: (ConditionKind) -> Unit,
    edit: ((Blocking) -> Blocking) -> Unit, remove: (Condition) -> Unit, onSave: () -> Unit,
) {
    val context = LocalContext.current
    val b = d.blocking
    Page(
        stringResource(if (d.original == null) R.string.new_schedule else R.string.edit_schedule), onBack,
        actions = { TextButton(onSave) { Text(stringResource(R.string.save)) } },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            if (d.locked) Panel(color = MaterialTheme.colorScheme.errorContainer) { Text(stringResource(R.string.locked_schedule_hint)) }
            Panel {
                OutlinedTextField(
                    b.name, { v -> edit { it.copy(name = v.take(60)) } }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.name)) }, singleLine = true,
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    for ((key, icon) in scheduleIcons) {
                        val chosen = b.icon == key
                        Surface(
                            { edit { it.copy(icon = key) } }, Modifier.semantics { selected = chosen }, shape = MaterialTheme.shapes.small,
                            color = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            border = if (chosen) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                        ) { Icon(icon, key, Modifier.padding(12.dp)) }
                    }
                }
            }
            Panel {
                SectionTitle(stringResource(R.string.what))
                Hint(context.targetsSummary(b))
                OutlinedButton(onPick) { Text(stringResource(R.string.choose)) }
            }
            Panel {
                SectionTitle(stringResource(R.string.how))
                SwitchRow(
                    stringResource(R.string.block_launch), b.blockLaunch,
                    { on -> edit { it.copy(blockLaunch = on, blockNotifications = it.blockNotifications || !on) } },
                    stringResource(R.string.block_launch_hint),
                )
                SwitchRow(
                    stringResource(R.string.block_notifications), b.blockNotifications,
                    { on -> edit { it.copy(blockNotifications = on, blockLaunch = it.blockLaunch || !on) } },
                    stringResource(R.string.block_notifications_hint),
                )
            }
            Panel {
                SectionTitle(stringResource(R.string.when_title))
                Hint(stringResource(if (b.conditions.isEmpty()) R.string.when_always else R.string.when_all))
                for (c in b.conditions) {
                    val kind = ConditionKind.of(c)
                    LinkRow(stringResource(kind.title), kind.icon, { onCondition(kind) }, context.condition(c)) {
                        IconButton({ remove(c) }) { Icon(Icons.Rounded.Close, stringResource(R.string.remove_entry, stringResource(kind.title))) }
                    }
                    if (c is Condition.Time) DayPicker(c.days, enabled = !d.locked) { day -> edit { it.toggleDay(day) } }
                }
                val unused = ConditionKind.entries.filter { it.of(b) == null }
                if (unused.isNotEmpty()) Text(stringResource(R.string.add_condition), style = MaterialTheme.typography.labelLarge)
                for (kind in unused) LinkRow(stringResource(kind.title), kind.icon, { onCondition(kind) }, stringResource(kind.hint))
            }
        }
    }
}

fun defaultCondition(kind: ConditionKind): Condition? = when (kind) {
    ConditionKind.TIME -> Condition.Time((1..7).toSet(), listOf(Interval(9 * 60, 17 * 60)))
    ConditionKind.USAGE -> Condition.Usage(30, Period.DAILY)
    ConditionKind.LAUNCHES -> Condition.Launches(10, Period.DAILY)
    ConditionKind.LOCATION, ConditionKind.WIFI -> null
}
