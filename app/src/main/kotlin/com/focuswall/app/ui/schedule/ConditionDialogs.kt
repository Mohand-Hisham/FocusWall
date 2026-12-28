package com.focuswall.app.ui.schedule

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.focuswall.app.R
import com.focuswall.app.core.Permissions
import com.focuswall.app.ui.common.ChoiceRow
import com.focuswall.app.ui.common.Hint
import com.focuswall.app.ui.common.NumberRow
import com.focuswall.app.ui.common.clockTime
import com.focuswall.app.ui.common.locale
import com.focuswall.app.ui.common.weekDays
import com.focuswall.engine.Condition
import com.focuswall.engine.Interval
import com.focuswall.engine.Period
import kotlinx.coroutines.delay
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun ConditionDialog(kind: ConditionKind, current: Condition?, model: ScheduleViewModel, onDismiss: () -> Unit, onSave: (Condition) -> Unit) {
    var value by remember { mutableStateOf(current ?: defaultCondition(kind)) }
    val v = value
    val valid = when (v) {
        null -> false
        is Condition.Time -> v.days.isNotEmpty() && v.intervals.isNotEmpty()
        is Condition.Wifi -> v.ssids.isNotEmpty()
        else -> true
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(kind.title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                when (kind) {
                    ConditionKind.TIME -> TimeEditor(v as Condition.Time) { value = it }
                    ConditionKind.USAGE -> UsageEditor(v as Condition.Usage) { value = it }
                    ConditionKind.LAUNCHES -> LaunchesEditor(v as Condition.Launches) { value = it }
                    ConditionKind.LOCATION -> LocationGate(stringResource(R.string.location_why)) {
                        LocationEditor(v as Condition.Location?, model) { value = it }
                    }
                    ConditionKind.WIFI -> LocationGate(stringResource(R.string.wifi_why)) {
                        WifiEditor(v as Condition.Wifi?, model) { value = it }
                    }
                }
            }
        },
        confirmButton = { Button({ value?.let(onSave) }, enabled = valid) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeEditor(c: Condition.Time, onChange: (Condition.Time) -> Unit) {
    val context = LocalContext.current
    // Which time is being picked: interval index and whether it is the start.
    var picking by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
        for (day in context.weekDays()) {
            val on = day.value in c.days
            FilterChip(
                on, { onChange(c.copy(days = if (on) c.days - day.value else c.days + day.value)) },
                { Text(day.getDisplayName(TextStyle.SHORT, context.locale)) },
            )
        }
    }
    c.intervals.forEachIndexed { i, interval ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton({ picking = i to true }, Modifier.weight(1f)) { Text(context.clockTime(interval.start), maxLines = 1) }
            Text("–", Modifier.padding(horizontal = 6.dp))
            OutlinedButton({ picking = i to false }, Modifier.weight(1f)) { Text(context.clockTime(interval.end), maxLines = 1) }
            IconButton({ onChange(c.copy(intervals = c.intervals.filterIndexed { j, _ -> j != i })) }, enabled = c.intervals.size > 1) {
                Icon(Icons.Rounded.Close, stringResource(R.string.remove_interval))
            }
        }
        if (interval.start == interval.end) Hint(stringResource(R.string.whole_day))
        else if (interval.end < interval.start) Hint(stringResource(R.string.ends_next_day))
    }
    TextButton({ onChange(c.copy(intervals = c.intervals + Interval(18 * 60, 20 * 60))) }) { Text(stringResource(R.string.add_interval)) }

    picking?.let { (index, isStart) ->
        val interval = c.intervals[index]
        val minutes = if (isStart) interval.start else interval.end
        val state = rememberTimePickerState(minutes / 60 % 24, minutes % 60, android.text.format.DateFormat.is24HourFormat(context))
        AlertDialog(
            onDismissRequest = { picking = null },
            title = { Text(stringResource(if (isStart) R.string.starts else R.string.ends)) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { TimePicker(state) } },
            confirmButton = {
                Button({
                    val picked = state.hour * 60 + state.minute
                    val next = if (isStart) interval.copy(start = picked) else interval.copy(end = picked)
                    onChange(c.copy(intervals = c.intervals.mapIndexed { j, old -> if (j == index) next else old }))
                    picking = null
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton({ picking = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun PeriodChoice(period: Period, onChange: (Period) -> Unit) {
    ChoiceRow(stringResource(R.string.per_day), period == Period.DAILY, { onChange(Period.DAILY) })
    ChoiceRow(stringResource(R.string.per_hour), period == Period.HOURLY, { onChange(Period.HOURLY) })
}

@Composable
private fun UsageEditor(c: Condition.Usage, onChange: (Condition.Usage) -> Unit) {
    Hint(stringResource(R.string.usage_explained))
    val max = if (c.period == Period.HOURLY) 59 else 1439
    NumberRow(stringResource(R.string.minutes), c.minutes, 0..max, 5) { onChange(c.copy(minutes = it)) }
    PeriodChoice(c.period) { onChange(c.copy(period = it, minutes = if (it == Period.HOURLY) c.minutes.coerceAtMost(59) else c.minutes)) }
}

@Composable
private fun LaunchesEditor(c: Condition.Launches, onChange: (Condition.Launches) -> Unit) {
    Hint(stringResource(R.string.launches_explained))
    NumberRow(stringResource(R.string.launches), c.launches, 0..999) { onChange(c.copy(launches = it)) }
    PeriodChoice(c.period) { onChange(c.copy(period = it)) }
}

/** Explains and requests location access, first while using the app and then in the background. */
@Composable
private fun LocationGate(why: String, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var fine by remember { mutableStateOf(Permissions.fineLocation(context)) }
    var background by remember { mutableStateOf(Permissions.backgroundLocation(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            fine = Permissions.fineLocation(context)
            background = Permissions.backgroundLocation(context)
            delay(1000)
        }
    }
    val askFine = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        fine = Permissions.fineLocation(context)
    }
    val askBackground = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { background = it }
    when {
        !fine -> {
            Hint(why)
            Button({
                askFine.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }) { Text(stringResource(R.string.allow_location)) }
        }
        !background && Build.VERSION.SDK_INT >= 29 -> {
            Hint(stringResource(R.string.background_location_why))
            Button({ askBackground.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }) {
                Text(stringResource(R.string.allow_background_location))
            }
        }
        else -> content()
    }
}

@Composable
private fun LocationEditor(c: Condition.Location?, model: ScheduleViewModel, onChange: (Condition.Location?) -> Unit) {
    var latitude by remember { mutableStateOf(c?.let { format(it.latitude) }.orEmpty()) }
    var longitude by remember { mutableStateOf(c?.let { format(it.longitude) }.orEmpty()) }
    var label by remember { mutableStateOf(c?.label.orEmpty()) }
    var radius by remember { mutableIntStateOf(c?.radiusMeters ?: 200) }
    var inside by remember { mutableStateOf(c?.inside ?: true) }
    var searching by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val lat = latitude.toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
    val lon = longitude.toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
    LaunchedEffect(lat, lon, label, radius, inside) {
        onChange(if (lat != null && lon != null) Condition.Location(lat, lon, radius, inside, label.trim()) else null)
    }

    Button({
        searching = true
        failed = false
        model.findLocation { point ->
            searching = false
            failed = point == null
            if (point != null) {
                latitude = format(point.latitude)
                longitude = format(point.longitude)
            }
        }
    }, enabled = !searching) { Text(stringResource(if (searching) R.string.finding_location else R.string.use_current_location)) }
    if (failed) Hint(stringResource(R.string.location_failed))
    OutlinedTextField(label, { label = it.take(40) }, label = { Text(stringResource(R.string.place_name)) }, singleLine = true)
    val numbers = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    OutlinedTextField(
        latitude, { latitude = it }, label = { Text(stringResource(R.string.latitude)) }, singleLine = true,
        isError = latitude.isNotEmpty() && lat == null, keyboardOptions = numbers,
    )
    OutlinedTextField(
        longitude, { longitude = it }, label = { Text(stringResource(R.string.longitude)) }, singleLine = true,
        isError = longitude.isNotEmpty() && lon == null, keyboardOptions = numbers,
    )
    NumberRow(stringResource(R.string.radius_meters), radius, 100..10000, 50) { radius = it }
    ChoiceRow(stringResource(R.string.block_inside), inside, { inside = true })
    ChoiceRow(stringResource(R.string.block_outside), !inside, { inside = false })
}

private fun format(value: Double) = String.format(Locale.US, "%.6f", value)

@Composable
private fun WifiEditor(c: Condition.Wifi?, model: ScheduleViewModel, onChange: (Condition.Wifi) -> Unit) {
    val value = c ?: Condition.Wifi(emptySet())
    var name by remember { mutableStateOf("") }
    var current by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        model.observeWifi()
        while (true) {
            current = model.currentWifi()
            delay(1000)
        }
    }
    current?.takeIf { it !in value.ssids }?.let { ssid ->
        Button({ onChange(value.copy(ssids = value.ssids + ssid)) }) { Text(stringResource(R.string.add_current_wifi, ssid)) }
    }
    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.wifi_name)) }, singleLine = true)
    TextButton({ onChange(value.copy(ssids = value.ssids + name.trim())); name = "" }, enabled = name.isNotBlank()) {
        Text(stringResource(R.string.add))
    }
    for (ssid in value.ssids) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(ssid, Modifier.weight(1f))
            IconButton({ onChange(value.copy(ssids = value.ssids - ssid)) }) { Icon(Icons.Rounded.Close, stringResource(R.string.remove_entry, ssid)) }
        }
    }
    ChoiceRow(stringResource(R.string.while_connected), value.connected, { onChange(value.copy(connected = true)) })
    ChoiceRow(stringResource(R.string.while_not_connected), !value.connected, { onChange(value.copy(connected = false)) })
}
