package com.focuswall.app.ui.common

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.focuswall.app.R
import com.focuswall.engine.StrictMode
import java.time.format.TextStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Recomposes its readers about once a second. */
@Composable
fun rememberTicker(): Long {
    val time by produceState(0L) {
        while (true) {
            value++
            delay(1000)
        }
    }
    return time
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {},
    floating: @Composable () -> Unit = {},
    bottom: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
                    }
                },
                actions = { actions() },
            )
        },
        floatingActionButton = floating,
        bottomBar = bottom,
        content = content,
    )
}

@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, color: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    val container = color ?: MaterialTheme.colorScheme.surfaceContainerLow
    val inner: @Composable () -> Unit = { Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp), content = content) }
    if (onClick != null) {
        Surface(onClick, modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = container, content = inner)
    } else {
        Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = container, content = inner)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier.padding(top = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground,
    )
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, hint: String? = null, enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled, role = Role.Switch) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Hint(hint)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked, null, enabled = enabled)
    }
}

@Composable
fun ChoiceRow(title: String, selected: Boolean, onClick: () -> Unit, hint: String? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, null)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Hint(hint)
        }
    }
}

@Composable
fun LinkRow(title: String, icon: ImageVector, onClick: () -> Unit, hint: String? = null, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Hint(hint)
        }
        trailing()
    }
}

/** A number with minus and plus. The number itself can be typed. */
@Composable
fun NumberRow(title: String, value: Int, range: IntRange, step: Int = 1, onChange: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        IconButton({ onChange((value - step).coerceIn(range)) }, enabled = value > range.first) {
            Icon(Icons.Rounded.Remove, stringResource(R.string.less))
        }
        OutlinedTextField(
            text,
            { input ->
                val digits = input.filter { it.isDigit() }.take(5)
                text = digits
                digits.toIntOrNull()?.takeIf { it in range }?.let(onChange)
            },
            Modifier.width(84.dp), singleLine = true, isError = text.toIntOrNull()?.let { it in range } != true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        IconButton({ onChange((value + step).coerceIn(range)) }, enabled = value < range.last) {
            Icon(Icons.Rounded.Add, stringResource(R.string.more_of))
        }
    }
}

/** All seven days at once, in the order of the person's calendar. */
@Composable
fun DayPicker(days: Set<Int>, enabled: Boolean = true, onToggle: (Int) -> Unit) {
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (day in context.weekDays()) {
            FilterChip(
                day.value in days, { onToggle(day.value) },
                { Text(day.getDisplayName(TextStyle.SHORT, context.locale)) }, enabled = enabled,
            )
        }
    }
}

/** Any length up to a year: common lengths to tap, and days, hours and minutes for the rest. */
@Composable
fun LengthPicker(minutes: Int, onChange: (Int) -> Unit) {
    val context = LocalContext.current
    fun set(value: Int) = onChange(value.coerceIn(1, StrictMode.MAX_TIMER_MINUTES))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (preset in listOf(30, 60, 120, 240, 480, 1440, 7 * 1440)) {
            FilterChip(minutes == preset, { set(preset) }, { Text(context.length(preset)) })
        }
    }
    val days = minutes / 1440
    val hours = minutes / 60 % 24
    val rest = minutes % 60
    NumberRow(stringResource(R.string.days), days, 0..365) { set(it * 1440 + hours * 60 + rest) }
    NumberRow(stringResource(R.string.hours), hours, 0..23) { set(days * 1440 + it * 60 + rest) }
    NumberRow(stringResource(R.string.minutes), rest, 0..59, 5) { set(days * 1440 + hours * 60 + it) }
}

@Composable
fun Confirm(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { Button({ onDismiss(); onConfirm() }) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private val iconCache = android.util.LruCache<String, ImageBitmap>(200)

@Composable
fun AppIcon(pkg: String, size: Dp = 36.dp) {
    val context = LocalContext.current
    val image by produceState(iconCache.get(pkg), pkg) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull()
                    ?.let { d: Drawable -> d.toBitmap(96, 96).asImageBitmap() }?.also { iconCache.put(pkg, it) }
            }
        }
    }
    val bitmap = image
    if (bitmap != null) Image(bitmap, null, Modifier.size(size)) else Box(Modifier.size(size))
}

/** The app's motif: a wall that fills brick by brick. [progress] is 0..1. */
@Composable
fun BrickWall(progress: Float, modifier: Modifier, brick: Color, gap: Color, rows: Int = 5, columns: Int = 7) {
    Canvas(modifier) {
        val spacing = 3.dp.toPx()
        val height = (size.height - spacing * (rows - 1)) / rows
        val width = (size.width - spacing * (columns - 1)) / columns
        val perRow = columns + 0.5f
        clipRect {
            for (row in 0 until rows) {
                // Built from the bottom up, every second course shifted by half a brick.
                val y = size.height - (row + 1) * height - row * spacing
                val shift = if (row % 2 == 1) -(width + spacing) / 2 else 0f
                val filled = (progress * rows - row).coerceIn(0f, 1f) * perRow
                for (column in 0..columns) {
                    val x = shift + column * (width + spacing)
                    if (x >= size.width) continue
                    drawRoundRect(
                        if (column + 0.5f < filled) brick else gap,
                        Offset(x, y), Size(width, height), CornerRadius(3.dp.toPx()),
                    )
                }
            }
        }
    }
}
