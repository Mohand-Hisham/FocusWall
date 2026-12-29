package com.focuswall.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focuswall.app.R
import com.focuswall.app.ui.Routes
import com.focuswall.app.ui.common.BrickWall
import com.focuswall.app.ui.common.Confirm
import com.focuswall.app.ui.common.Hint
import com.focuswall.app.ui.common.Page
import com.focuswall.app.ui.common.Panel
import com.focuswall.app.ui.common.SectionTitle
import com.focuswall.app.ui.common.condition
import com.focuswall.app.ui.common.countdown
import com.focuswall.app.ui.common.duration
import com.focuswall.app.ui.common.length
import com.focuswall.app.ui.common.scheduleIcon
import com.focuswall.app.ui.common.scheduleStatus
import com.focuswall.app.ui.common.targetsSummary
import com.focuswall.app.ui.schedule.Templates
import com.focuswall.engine.Blocking
import com.focuswall.engine.QuickMode
import com.focuswall.engine.QuickPhase
import com.focuswall.engine.ScheduleStatus

@Composable
fun HomeScreen(open: (String) -> Unit, model: HomeViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        model.messages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show() }
    }
    val s = state ?: return
    HomeContent(s, open, HomeActions(model::toggleQuick, model::setEnabled, model::pause, model::resume, model::duplicate, model::delete))
}

data class HomeActions(
    val toggleQuick: () -> Unit = {},
    val setEnabled: (Blocking, Boolean) -> Unit = { _, _ -> },
    val pause: (Blocking, Int?) -> Unit = { _, _ -> },
    val resume: (Blocking) -> Unit = {},
    val duplicate: (Blocking) -> Unit = {},
    val delete: (Blocking) -> Unit = {},
)

@Composable
fun HomeContent(s: HomeState, open: (String) -> Unit, actions: HomeActions) {
    var choosing by remember { mutableStateOf(false) }
    Page(
        stringResource(R.string.app_name),
        floating = {
            ExtendedFloatingActionButton(
                text = { Text(stringResource(R.string.new_schedule)) },
                icon = { Icon(Icons.Rounded.Add, null) },
                onClick = { choosing = true },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (s.missing.isNotEmpty()) item(key = "health") { HealthBanner(s) { open(Routes.HEALTH) } }
            item(key = "quick") { QuickCard(s, actions.toggleQuick) { open(Routes.QUICK) } }
            item(key = "title") { SectionTitle(stringResource(R.string.schedules)) }
            if (s.schedules.isEmpty()) {
                item(key = "empty") {
                    Panel {
                        Text(stringResource(R.string.schedules_empty_title), style = MaterialTheme.typography.titleMedium)
                        Hint(stringResource(R.string.schedules_empty_text))
                    }
                }
            }
            items(s.schedules, key = { it.blocking.id }) { ScheduleCard(it, s.now, open, actions) }
        }
    }
    if (choosing) TemplateSheet({ choosing = false }) { choosing = false; open(Routes.schedule(template = it)) }
}

@Composable
private fun HealthBanner(s: HomeState, onClick: () -> Unit) {
    Panel(onClick = onClick, color = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.health_banner_title),
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                val names = s.missing.map { stringResource(it.title) }.joinToString(stringResource(R.string.list_separator))
                Text(names, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
            }
        }
    }
}

@Composable
private fun QuickCard(s: HomeState, onToggle: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    val phase = s.phase
    val active = phase != QuickPhase.Idle
    val until = when (phase) {
        is QuickPhase.Focus -> phase.until
        is QuickPhase.Break -> phase.until
        QuickPhase.Idle -> null
    }
    val session = s.quick.session
    val length = when {
        session == null -> 0L
        phase is QuickPhase.Break -> session.breakMinutes * 60_000L
        session.mode == QuickMode.POMODORO -> session.focusMinutes * 60_000L
        else -> session.timerMinutes * 60_000L
    }
    val progress = when {
        !active -> 0f
        until == null -> 1f
        phase is QuickPhase.Break -> ((until - s.now).toFloat() / length).coerceIn(0f, 1f)
        else -> (1f - (until - s.now).toFloat() / length).coerceIn(0f, 1f)
    }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.quick_block), style = MaterialTheme.typography.titleLarge)
                Hint(context.targetsSummary(s.quick.targets))
            }
            if (s.quickLocked && active) Icon(Icons.Rounded.Lock, stringResource(R.string.locked), tint = MaterialTheme.colorScheme.secondary)
            IconButton(onEdit) { Icon(Icons.Rounded.Tune, stringResource(R.string.edit_quick_block)) }
        }
        BrickWall(
            progress, Modifier.fillMaxWidth().height(92.dp).padding(vertical = 4.dp),
            brick = MaterialTheme.colorScheme.secondary, gap = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
        val headline = when (phase) {
            QuickPhase.Idle -> when (s.quick.mode) {
                QuickMode.OPEN -> stringResource(R.string.quick_ready_open)
                QuickMode.TIMER -> stringResource(R.string.quick_ready_timer, context.length(s.quick.timerMinutes))
                QuickMode.POMODORO -> stringResource(R.string.quick_ready_pomodoro, s.quick.rounds, s.quick.focusMinutes, s.quick.breakMinutes)
            }
            is QuickPhase.Focus -> until?.let { context.countdown(it - s.now) } ?: stringResource(R.string.quick_running_open)
            is QuickPhase.Break -> context.countdown(until!! - s.now)
        }
        Text(headline, style = if (until != null) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleMedium)
        when (phase) {
            is QuickPhase.Focus -> if (phase.rounds > 1) Hint(stringResource(R.string.focus_round, phase.round, phase.rounds))
            is QuickPhase.Break -> Hint(stringResource(R.string.break_round, phase.round, phase.rounds))
            QuickPhase.Idle -> Unit
        }
        val nothing = s.quick.targets.isEmpty
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                active -> OutlinedButton(onToggle, enabled = !s.quickLocked) {
                    Icon(Icons.Rounded.Stop, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.stop))
                }
                nothing -> Button(onEdit) { Text(stringResource(R.string.choose_what_to_block)) }
                else -> Button(onToggle, colors = ButtonDefaults.buttonColors()) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.start_blocking))
                }
            }
        }
    }
}

@Composable
private fun ScheduleCard(item: ScheduleItem, now: Long, open: (String) -> Unit, actions: HomeActions) {
    val context = LocalContext.current
    val b = item.blocking
    val active = item.status is ScheduleStatus.Active
    var menu by remember { mutableStateOf(false) }
    var pausing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    Panel(onClick = { open(Routes.schedule(b.id)) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                scheduleIcon(b.icon), null,
                tint = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(b.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    context.scheduleStatus(item.status, now), style = MaterialTheme.typography.bodyMedium,
                    color = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item.locked) Icon(Icons.Rounded.Lock, stringResource(R.string.locked), tint = MaterialTheme.colorScheme.secondary)
            val label = stringResource(R.string.enable_schedule, b.name)
            Switch(b.enabled, { actions.setEnabled(b, it) }, Modifier.semantics { contentDescription = label })
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more_options)) }
                DropdownMenu(menu, { menu = false }) {
                    if (b.enabled) {
                        if (b.isPaused(now)) {
                            DropdownMenuItem({ Text(stringResource(R.string.resume)) }, { menu = false; actions.resume(b) })
                        } else {
                            DropdownMenuItem({ Text(stringResource(R.string.pause)) }, { menu = false; pausing = true })
                        }
                    }
                    DropdownMenuItem({ Text(stringResource(R.string.duplicate)) }, { menu = false; actions.duplicate(b) })
                    DropdownMenuItem({ Text(stringResource(R.string.delete)) }, { menu = false; deleting = true })
                }
            }
        }
        Hint(context.targetsSummary(b))
        b.conditions.forEach { Hint("• " + context.condition(it)) }
        for (limit in item.limits) {
            LinearProgressIndicator(
                { (limit.used.toFloat() / limit.total.coerceAtLeast(1)).coerceIn(0f, 1f) }, Modifier.fillMaxWidth(),
                color = if (limit.used >= limit.total) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            Hint(
                if (limit.launches) stringResource(R.string.launches_used, limit.used, limit.total)
                else stringResource(R.string.time_used, context.duration(limit.used), context.duration(limit.total)),
            )
        }
    }
    if (pausing) PauseDialog({ pausing = false }) { actions.pause(b, it) }
    if (deleting) {
        Confirm(
            stringResource(R.string.delete_title, b.name), stringResource(R.string.delete_text),
            stringResource(R.string.delete), { deleting = false },
        ) { actions.delete(b) }
    }
}

@Composable
private fun PauseDialog(onDismiss: () -> Unit, onPause: (Int?) -> Unit) {
    val context = LocalContext.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pause_title)) },
        text = {
            Column {
                for (minutes in listOf(15, 30, 60, 180, 1440)) {
                    DropdownMenuItem({ Text(context.duration(minutes * 60_000L)) }, { onDismiss(); onPause(minutes) })
                }
                DropdownMenuItem({ Text(stringResource(R.string.pause_until_resumed)) }, { onDismiss(); onPause(null) })
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateSheet(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    ModalBottomSheet(onDismiss) {
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp)) {
            item {
                Text(stringResource(R.string.new_schedule), style = MaterialTheme.typography.titleLarge)
                Hint(stringResource(R.string.templates_hint), Modifier.padding(top = 4.dp, bottom = 8.dp))
            }
            items(Templates.all) { t ->
                com.focuswall.app.ui.common.LinkRow(
                    stringResource(t.title), scheduleIcon(t.icon), { onPick(t.key) }, hint = stringResource(t.description),
                )
            }
        }
    }
}
