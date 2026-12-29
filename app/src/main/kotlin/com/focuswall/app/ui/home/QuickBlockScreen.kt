package com.focuswall.app.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focuswall.app.R
import com.focuswall.app.ui.common.ChoiceRow
import com.focuswall.app.ui.common.Hint
import com.focuswall.app.ui.common.LengthPicker
import com.focuswall.app.ui.common.NumberRow
import com.focuswall.app.ui.common.Page
import com.focuswall.app.ui.common.Panel
import com.focuswall.app.ui.common.SectionTitle
import com.focuswall.app.ui.common.SwitchRow
import com.focuswall.app.ui.common.targetsSummary
import com.focuswall.app.ui.schedule.TargetsPicker
import com.focuswall.engine.QuickBlock
import com.focuswall.engine.QuickMode

@Composable
fun QuickBlockScreen(onBack: () -> Unit, model: HomeViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        model.messages.collect { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show() }
    }
    val quick = state?.quick ?: return
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) {
        BackHandler { picking = false }
        TargetsPicker(quick.targets, { t -> model.saveQuick { it.copy(targets = t) } }) { picking = false }
    } else {
        QuickBlockContent(quick, onBack, { picking = true }, model::saveQuick)
    }
}

@Composable
fun QuickBlockContent(quick: QuickBlock, onBack: () -> Unit, onPick: () -> Unit, save: ((QuickBlock) -> QuickBlock) -> Unit) {
    val context = LocalContext.current
    Page(stringResource(R.string.quick_block), onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            Panel {
                SectionTitle(stringResource(R.string.what_to_block))
                Hint(context.targetsSummary(quick.targets))
                OutlinedButton(onPick) { Text(stringResource(R.string.choose)) }
                SwitchRow(
                    stringResource(R.string.also_notifications), quick.blockNotifications,
                    { on -> save { it.copy(blockNotifications = on) } }, stringResource(R.string.also_notifications_hint),
                )
            }
            Panel {
                SectionTitle(stringResource(R.string.how_long))
                ChoiceRow(
                    stringResource(R.string.mode_open), quick.mode == QuickMode.OPEN,
                    { save { it.copy(mode = QuickMode.OPEN) } }, stringResource(R.string.mode_open_hint),
                )
                ChoiceRow(
                    stringResource(R.string.mode_timer), quick.mode == QuickMode.TIMER,
                    { save { it.copy(mode = QuickMode.TIMER) } }, stringResource(R.string.mode_timer_hint),
                )
                if (quick.mode == QuickMode.TIMER) {
                    LengthPicker(quick.timerMinutes) { v -> save { it.copy(timerMinutes = v) } }
                }
                ChoiceRow(
                    stringResource(R.string.mode_pomodoro), quick.mode == QuickMode.POMODORO,
                    { save { it.copy(mode = QuickMode.POMODORO) } }, stringResource(R.string.mode_pomodoro_hint),
                )
                if (quick.mode == QuickMode.POMODORO) {
                    NumberRow(stringResource(R.string.focus_minutes), quick.focusMinutes, 1..180, 5) { v -> save { it.copy(focusMinutes = v) } }
                    NumberRow(stringResource(R.string.break_minutes), quick.breakMinutes, 1..60) { v -> save { it.copy(breakMinutes = v) } }
                    NumberRow(stringResource(R.string.rounds), quick.rounds, 1..24) { v -> save { it.copy(rounds = v) } }
                }
                if (quick.session != null) Hint(stringResource(R.string.applies_next_start))
            }
        }
    }
}
