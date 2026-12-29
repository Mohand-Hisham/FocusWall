package com.focuswall.app.ui.strict

import android.app.admin.DevicePolicyManager
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focuswall.app.R
import com.focuswall.app.core.Permissions
import com.focuswall.app.service.AdminReceiver
import com.focuswall.app.ui.Routes
import com.focuswall.app.ui.common.BrickWall
import com.focuswall.app.ui.common.ChoiceRow
import com.focuswall.app.ui.common.Confirm
import com.focuswall.app.ui.common.DayPicker
import com.focuswall.app.ui.common.Hint
import com.focuswall.app.ui.common.LengthPicker
import com.focuswall.app.ui.common.NumberRow
import com.focuswall.app.ui.common.Page
import com.focuswall.app.ui.common.Panel
import com.focuswall.app.ui.common.SectionTitle
import com.focuswall.app.ui.common.SwitchRow
import com.focuswall.app.ui.common.condition
import com.focuswall.app.ui.common.countdown
import com.focuswall.app.ui.common.days
import com.focuswall.app.ui.common.duration
import com.focuswall.app.ui.common.length
import com.focuswall.app.ui.common.moment
import com.focuswall.engine.Blocking
import com.focuswall.engine.Condition
import com.focuswall.engine.StrictConfig
import com.focuswall.engine.StrictMode
import com.focuswall.engine.StrictSession
import com.focuswall.engine.UnlockError
import com.focuswall.engine.UnlockGoal
import com.focuswall.engine.UnlockMethod
import com.focuswall.engine.UnlockProof

val UnlockMethod.title: Int
    get() = when (this) {
        UnlockMethod.PIN -> R.string.method_pin
        UnlockMethod.CHARGER -> R.string.method_charger
        UnlockMethod.TIMER -> R.string.method_timer
        UnlockMethod.COOLDOWN -> R.string.method_cooldown
        UnlockMethod.SCHEDULES -> R.string.method_schedules
        UnlockMethod.APPROVAL -> R.string.method_approval
    }

val UnlockMethod.hint: Int
    get() = when (this) {
        UnlockMethod.PIN -> R.string.method_pin_hint
        UnlockMethod.CHARGER -> R.string.method_charger_hint
        UnlockMethod.TIMER -> R.string.method_timer_hint
        UnlockMethod.COOLDOWN -> R.string.method_cooldown_hint
        UnlockMethod.SCHEDULES -> R.string.method_schedules_hint
        UnlockMethod.APPROVAL -> R.string.method_approval_hint
    }

@Composable
fun StrictScreen(open: (String) -> Unit, model: StrictViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val s = state ?: return
    Page(stringResource(R.string.strict_mode)) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            if (s.session == null) StrictSetup(s, model, open) else ActiveStrict(s, s.session, model)
        }
    }
}

// ---- Setup ----

@Composable
private fun StrictSetup(s: StrictState, model: StrictViewModel, open: (String) -> Unit) {
    val adminExplanation = stringResource(R.string.admin_explanation)
    val context = LocalContext.current
    val config by model.config.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { model.backFromEditor() }
    var pin by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<Int?>(null) }
    var reviewing by remember { mutableStateOf(false) }
    val admin = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.edit { it.copy(preventUninstall = Permissions.deviceAdmin(context)) }
    }

    Hint(stringResource(R.string.strict_intro))
    if (!s.accessibility) {
        Panel(onClick = { open(Routes.HEALTH) }, color = MaterialTheme.colorScheme.tertiaryContainer) {
            Text(stringResource(R.string.strict_needs_accessibility), color = MaterialTheme.colorScheme.onTertiaryContainer)
        }
    }
    Panel {
        SectionTitle(stringResource(R.string.unlock_method))
        for (method in UnlockMethod.entries) {
            ChoiceRow(stringResource(method.title), config.method == method, { model.edit { it.copy(method = method) }; error = null }, stringResource(method.hint))
            if (config.method == method) MethodOptions(s, config, model, pin, { pin = it }, repeat, { repeat = it }, open)
        }
    }
    Panel {
        SectionTitle(stringResource(R.string.what_gets_locked))
        SwitchRow(stringResource(R.string.lock_blockings), true, {}, stringResource(R.string.lock_blockings_hint), enabled = false)
        SwitchRow(
            stringResource(R.string.lock_uninstall), config.preventUninstall,
            { on ->
                if (on && !Permissions.deviceAdmin(context)) {
                    admin.launch(
                        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, AdminReceiver.component(context))
                            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, adminExplanation),
                    )
                } else {
                    if (!on) AdminReceiver.deactivate(context)
                    model.edit { it.copy(preventUninstall = on) }
                }
            },
            stringResource(R.string.lock_uninstall_hint),
        )
        SwitchRow(
            stringResource(R.string.lock_settings), config.blockSettings,
            { on -> model.edit { it.copy(blockSettings = on) } }, stringResource(R.string.lock_settings_hint),
        )
        SwitchRow(
            stringResource(R.string.lock_recents), config.blockRecents,
            { on -> model.edit { it.copy(blockRecents = on) } }, stringResource(R.string.lock_recents_hint),
        )
        SwitchRow(
            stringResource(R.string.lock_restart), config.lockAfterRestart,
            { on -> model.edit { it.copy(lockAfterRestart = on) } }, stringResource(R.string.lock_restart_hint),
        )
    }
    Panel {
        SectionTitle(stringResource(R.string.safety_title))
        Hint(stringResource(R.string.safety_emergency))
        Hint(stringResource(R.string.safety_no_limit))
        Hint(stringResource(R.string.safety_calls))
    }
    error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    Button({
        error = model.problem(config, pin, repeat)
        if (error == null) reviewing = true
    }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.review_and_start)) }

    if (reviewing) {
        AlertDialog(
            onDismissRequest = { reviewing = false },
            title = { Text(stringResource(R.string.review_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) { Summary(s, config) }
            },
            confirmButton = { Button({ reviewing = false; model.start(pin); pin = ""; repeat = "" }) { Text(stringResource(R.string.start_strict)) } },
            dismissButton = { TextButton({ reviewing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Summary(s: StrictState, c: StrictConfig) {
    val context = LocalContext.current
    Text(stringResource(R.string.summary_unlock, stringResource(c.method.title)), style = MaterialTheme.typography.titleMedium)
    Text(
        when (c.method) {
            UnlockMethod.TIMER -> stringResource(R.string.summary_timer, context.length(c.timerMinutes))
            UnlockMethod.COOLDOWN -> stringResource(R.string.summary_cooldown, c.cooldownMinutes)
            UnlockMethod.SCHEDULES -> stringResource(
                if (c.lockAll) R.string.summary_schedules_all else R.string.summary_schedules_followed,
                s.schedules.filter { it.id in c.scheduleIds }.joinToString { it.name },
            )
            else -> stringResource(c.method.hint)
        },
    )
    if (c.method == UnlockMethod.SCHEDULES) FollowedDays(s, c)
    Text(stringResource(R.string.summary_locked), style = MaterialTheme.typography.titleMedium)
    val locks = buildList {
        add(R.string.lock_blockings)
        if (c.preventUninstall) add(R.string.lock_uninstall)
        if (c.blockSettings) add(R.string.lock_settings)
        if (c.blockRecents) add(R.string.lock_recents)
        if (c.lockAfterRestart) add(R.string.lock_restart)
    }
    for (lock in locks) Text("• " + stringResource(lock))
    Text(stringResource(R.string.safety_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.safety_no_limit))
    Text(stringResource(R.string.safety_emergency))
}

@Composable
private fun MethodOptions(
    s: StrictState, c: StrictConfig, model: StrictViewModel,
    pin: String, onPin: (String) -> Unit, repeat: String, onRepeat: (String) -> Unit, open: (String) -> Unit,
) {
    val context = LocalContext.current
    Column(Modifier.padding(start = 32.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
        when (c.method) {
            UnlockMethod.PIN -> {
                PinField(pin, R.string.new_pin, onPin)
                PinField(repeat, R.string.repeat_pin, onRepeat)
                Hint(stringResource(R.string.pin_advice))
            }
            UnlockMethod.CHARGER -> Unit
            UnlockMethod.TIMER -> {
                LengthPicker(c.timerMinutes) { v -> model.edit { it.copy(timerMinutes = v) } }
                Hint(stringResource(R.string.timer_until, context.moment(s.now + c.timerMinutes * 60_000L, s.now)))
            }
            UnlockMethod.COOLDOWN ->
                NumberRow(stringResource(R.string.minutes), c.cooldownMinutes, StrictMode.COOLDOWN_RANGE) { v -> model.edit { it.copy(cooldownMinutes = v) } }
            UnlockMethod.SCHEDULES -> {
                if (s.schedules.isEmpty()) Hint(stringResource(R.string.no_schedules_to_follow))
                for (b in s.schedules) {
                    val followed = b.id in c.scheduleIds
                    SwitchRow(b.name, followed, { on ->
                        model.edit { it.copy(scheduleIds = if (on) it.scheduleIds + b.id else it.scheduleIds - b.id) }
                    })
                    if (followed) FollowedSchedule(b, s.now, { model.toggleDay(b.id, it) }, { model.switchOn(b.id) }) { open(Routes.schedule(b.id)) }
                }
                OutlinedButton({
                    model.creatingSchedule()
                    open(Routes.schedule(template = "days"))
                }) { Text(stringResource(R.string.new_schedule)) }
                ChoiceRow(stringResource(R.string.lock_all_blockings), c.lockAll, { model.edit { it.copy(lockAll = true) } })
                ChoiceRow(stringResource(R.string.lock_followed_only), !c.lockAll, { model.edit { it.copy(lockAll = false) } })
            }
            UnlockMethod.APPROVAL -> PairingOptions(c, model)
        }
    }
}

/** The days of one followed schedule. They decide when it blocks and when Strict Mode locks. */
@Composable
fun FollowedSchedule(b: Blocking, now: Long, onDay: (Int) -> Unit, onSwitchOn: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    if (!b.runs(now)) {
        Text(stringResource(R.string.schedule_is_off), color = MaterialTheme.colorScheme.error)
        OutlinedButton(onSwitchOn) { Text(stringResource(R.string.switch_on)) }
    }
    Text(stringResource(R.string.blocked_on_days), style = MaterialTheme.typography.labelLarge)
    DayPicker(b.days, onToggle = onDay)
    val free = Condition.Time.EVERY_DAY - b.days
    Hint(if (free.isEmpty()) stringResource(R.string.no_free_days) else stringResource(R.string.free_days, context.days(free)))
    for (c in b.conditions) Hint(context.condition(c))
    TextButton(onEdit) { Text(stringResource(R.string.edit_schedule)) }
}

@Composable
private fun FollowedDays(s: StrictState, c: StrictConfig) {
    val context = LocalContext.current
    for (b in s.schedules.filter { it.id in c.scheduleIds }) Hint(stringResource(R.string.schedule_days, b.name, context.days(b.days)))
}

@Composable
private fun PinField(value: String, label: Int, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, { v -> onChange(v.filter { it in '0'..'9' }.take(10)) }, label = { Text(stringResource(label)) }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
    )
}

@Composable
private fun PairingOptions(c: StrictConfig, model: StrictViewModel) {
    val pairing by model.pairing.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val p = pairing
    when {
        c.approvalSecret != null && p == null -> {
            Text(stringResource(R.string.paired))
            TextButton(model::forgetApprover) { Text(stringResource(R.string.pair_again)) }
        }
        p == null -> {
            Hint(stringResource(R.string.pairing_steps))
            OutlinedTextField(name, { name = it.take(40) }, label = { Text(stringResource(R.string.your_name)) }, singleLine = true)
            Button({ model.beginPairing(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.show_qr)) }
        }
        else -> {
            Hint(stringResource(R.string.scan_instructions))
            QrCode(p.toUri())
            Hint(stringResource(R.string.manual_key, p.secret.chunked(4).joinToString(" ")))
            CodeField(code, wrong) { code = it; wrong = false }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ if (model.confirmPairing(code)) code = "" else wrong = true }, enabled = code.length == 6) {
                    Text(stringResource(R.string.confirm_pairing))
                }
                TextButton(model::cancelPairing) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
}

@Composable
private fun CodeField(value: String, wrong: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, { v -> onChange(v.filter { it.isDigit() }.take(6)) }, label = { Text(stringResource(R.string.six_digit_code)) },
        singleLine = true, isError = wrong, supportingText = if (wrong) ({ Text(stringResource(R.string.wrong_code)) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
    )
}

// ---- Active ----

@Composable
private fun ActiveStrict(s: StrictState, session: StrictSession, model: StrictViewModel) {
    val context = LocalContext.current
    var unlocking by remember { mutableStateOf(false) }
    var emergency by remember { mutableStateOf(false) }
    val unlockedUntil = session.unlockedUntil
    val method = session.config.method
    Panel(color = if (s.locked) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerLow) {
        BrickWall(
            if (s.locked) 1f else 0.35f, Modifier.fillMaxWidth().height(80.dp), rows = 4,
            brick = MaterialTheme.colorScheme.secondary, gap = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
        Text(
            stringResource(
                when {
                    s.locked -> R.string.strict_is_on
                    unlockedUntil != null -> R.string.strict_unlocked
                    else -> R.string.strict_waiting
                },
            ),
            style = MaterialTheme.typography.headlineSmall,
        )
        val end = session.timerEndsAt ?: session.capAt
        when {
            unlockedUntil != null -> {
                Text(context.countdown(unlockedUntil - s.now), style = MaterialTheme.typography.displaySmall)
                Hint(stringResource(R.string.locks_again))
                Button(model::relock) { Text(stringResource(R.string.lock_now)) }
            }
            end != null -> {
                Text(context.countdown(end - s.now), style = MaterialTheme.typography.displaySmall)
                Hint(stringResource(if (session.timerEndsAt != null) R.string.ends_by_timer else R.string.ends_by_cap))
            }
        }
        if (method == UnlockMethod.SCHEDULES && unlockedUntil == null) {
            Hint(stringResource(if (s.followedActive) R.string.followed_running else R.string.followed_idle))
            FollowedDays(s, session.config)
        }
    }
    Panel {
        SectionTitle(stringResource(method.title))
        Hint(stringResource(method.hint))
        when (method) {
            UnlockMethod.TIMER -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val atCap = session.capAt != null && session.timerEndsAt == session.capAt
                for (minutes in listOf(15, 30, 60, 120)) {
                    OutlinedButton({ model.extend(minutes) }, enabled = !atCap) { Text(stringResource(R.string.add_time, context.length(minutes))) }
                }
            }
            UnlockMethod.COOLDOWN -> {
                val ready = StrictMode.cooldownReadyAt(session)
                when {
                    ready == null -> Button(model::startCooldown) { Text(stringResource(R.string.start_cooldown)) }
                    s.now < ready -> {
                        Text(context.countdown(ready - s.now), style = MaterialTheme.typography.displaySmall)
                        OutlinedButton(model::cancelCooldown) { Text(stringResource(R.string.keep_strict)) }
                    }
                    else -> {
                        Hint(stringResource(R.string.cooldown_ready))
                        Button({ unlocking = true }) { Text(stringResource(R.string.unlock)) }
                    }
                }
            }
            UnlockMethod.CHARGER -> {
                Hint(stringResource(if (s.charging) R.string.charger_connected else R.string.charger_missing))
                Button({ unlocking = true }, enabled = s.charging) { Text(stringResource(R.string.unlock)) }
            }
            UnlockMethod.SCHEDULES -> Button({ unlocking = true }, enabled = !s.followedActive) { Text(stringResource(R.string.turn_off_strict)) }
            UnlockMethod.PIN, UnlockMethod.APPROVAL -> Button({ unlocking = true }) { Text(stringResource(R.string.unlock)) }
        }
    }
    Panel {
        SectionTitle(stringResource(R.string.emergency_title))
        val ready = StrictMode.emergencyReadyAt(session)
        when {
            ready == null -> {
                Hint(stringResource(R.string.safety_emergency))
                OutlinedButton({ emergency = true }) { Text(stringResource(R.string.request_emergency)) }
            }
            s.now < ready -> {
                Text(stringResource(R.string.emergency_ready_at, context.moment(ready, s.now)))
                Text(context.countdown(ready - s.now), style = MaterialTheme.typography.headlineSmall)
                OutlinedButton(model::cancelEmergency) { Text(stringResource(R.string.cancel_request)) }
            }
            else -> Button({ model.unlock(UnlockProof.Emergency, UnlockGoal.End) {} }) { Text(stringResource(R.string.emergency_unlock_now)) }
        }
    }
    if (emergency) {
        Confirm(
            stringResource(R.string.emergency_title), stringResource(R.string.emergency_confirm),
            stringResource(R.string.request_emergency), { emergency = false }, model::requestEmergency,
        )
    }
    if (unlocking) UnlockDialog(session, model) { unlocking = false }
}

@Composable
private fun UnlockDialog(session: StrictSession, model: StrictViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val method = session.config.method
    var minutes by remember { mutableStateOf<Int?>(if (method == UnlockMethod.SCHEDULES) null else 5) }
    var secret by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<UnlockError?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.unlock_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(4.dp)) {
                if (method != UnlockMethod.SCHEDULES) {
                    for (m in listOf(5, 15, 30, 60)) {
                        ChoiceRow(stringResource(R.string.unlock_for, context.duration(m * 60_000L)), minutes == m, { minutes = m })
                    }
                }
                ChoiceRow(stringResource(R.string.turn_off_strict), minutes == null, { minutes = null })
                if (method == UnlockMethod.PIN) PinField(secret, R.string.pin) { secret = it; error = null }
                if (method == UnlockMethod.APPROVAL) CodeField(secret, false) { secret = it; error = null }
                error?.let {
                    val text = when (it) {
                        UnlockError.WRONG_PIN -> R.string.wrong_pin
                        UnlockError.WRONG_CODE -> R.string.wrong_code
                        UnlockError.TOO_MANY_ATTEMPTS -> R.string.too_many_attempts
                        UnlockError.NOT_CHARGING -> R.string.charger_missing
                        UnlockError.NOT_READY -> R.string.cooldown_expired
                        UnlockError.SCHEDULE_ACTIVE -> R.string.followed_running
                        UnlockError.WRONG_METHOD -> R.string.cooldown_expired
                    }
                    Text(stringResource(text), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button({
                val proof = when (method) {
                    UnlockMethod.PIN -> UnlockProof.Pin(secret)
                    UnlockMethod.APPROVAL -> UnlockProof.Approval(secret)
                    UnlockMethod.CHARGER -> UnlockProof.Charger(true)
                    UnlockMethod.SCHEDULES -> UnlockProof.Schedules(false)
                    else -> UnlockProof.Cooldown
                }
                model.unlock(proof, minutes?.let { UnlockGoal.Temporary(it) } ?: UnlockGoal.End) {
                    error = it
                    if (it == null) onDismiss()
                }
            }) { Text(stringResource(R.string.unlock)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
