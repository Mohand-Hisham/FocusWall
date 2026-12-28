package com.focuswall.app.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focuswall.app.R
import com.focuswall.app.ui.Routes
import com.focuswall.app.ui.common.AppIcon
import com.focuswall.app.ui.common.Hint
import com.focuswall.app.ui.common.Page
import com.focuswall.app.ui.common.Panel
import com.focuswall.app.ui.common.clockTime
import com.focuswall.app.ui.common.duration
import com.focuswall.app.ui.common.locale
import com.focuswall.engine.UsageKind
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.time.format.TextStyle

@Composable
fun StatsScreen(open: (String) -> Unit, model: StatsViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val s = state ?: return
    StatsContent(s, open, model::edit)
}

@Composable
private fun value(metric: Metric, amount: Long): String = when (metric) {
    Metric.TIME -> LocalContext.current.duration(amount)
    Metric.LAUNCHES -> pluralStringResource(R.plurals.times_opened, amount.toInt(), amount.toInt())
    Metric.BLOCKED -> pluralStringResource(R.plurals.times_blocked, amount.toInt(), amount.toInt())
}

@Composable
fun StatsContent(s: StatsState, open: (String) -> Unit, edit: ((StatsQuery) -> StatsQuery) -> Unit) {
    val context = LocalContext.current
    val q = s.query
    Page(stringResource(R.string.tab_stats)) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!s.usageAccess) item {
                Panel(onClick = { open(Routes.HEALTH) }, color = MaterialTheme.colorScheme.tertiaryContainer) {
                    Text(stringResource(R.string.stats_need_access), color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Span.entries.forEachIndexed { i, span ->
                        SegmentedButton(q.span == span, { edit { it.copy(span = span, offset = 0) } }, SegmentedButtonDefaults.itemShape(i, 2)) {
                            Text(stringResource(if (span == Span.DAY) R.string.day else R.string.week))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ edit { it.copy(offset = it.offset - 1) } }) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.earlier))
                    }
                    val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(context.locale).withDecimalStyle(DecimalStyle.of(context.locale))
                    val label = when {
                        q.span == Span.DAY && q.offset == 0 -> stringResource(R.string.today)
                        q.span == Span.DAY && q.offset == -1 -> stringResource(R.string.yesterday)
                        q.span == Span.WEEK && q.offset == 0 -> stringResource(R.string.this_week)
                        q.span == Span.DAY -> s.firstDay.format(format)
                        else -> stringResource(R.string.time_range, s.firstDay.format(format), s.firstDay.plusDays(6).format(format))
                    }
                    Text(label, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                    IconButton({ edit { it.copy(offset = it.offset + 1) } }, enabled = q.offset < 0) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.later))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(q.kind == UsageKind.APP, { edit { it.copy(kind = UsageKind.APP, item = null) } }, { Text(stringResource(R.string.tab_apps)) })
                    FilterChip(q.kind == UsageKind.SITE, { edit { it.copy(kind = UsageKind.SITE, item = null) } }, { Text(stringResource(R.string.tab_websites)) })
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    MetricTile(R.string.screen_time, context.duration(s.total.millis), q.metric == Metric.TIME, Modifier.weight(1.3f)) {
                        edit { it.copy(metric = Metric.TIME) }
                    }
                    MetricTile(R.string.opened, "%d".format(context.locale, s.total.launches), q.metric == Metric.LAUNCHES, Modifier.weight(1f)) {
                        edit { it.copy(metric = Metric.LAUNCHES) }
                    }
                    MetricTile(R.string.blocked, "%d".format(context.locale, s.total.blocked), q.metric == Metric.BLOCKED, Modifier.weight(1f)) {
                        edit { it.copy(metric = Metric.BLOCKED) }
                    }
                }
            }
            item {
                Panel {
                    q.item?.let { item ->
                        val label = s.items.firstOrNull { it.key == item }?.label ?: item
                        InputChip(true, { edit { it.copy(item = null) } }, { Text(label) }, trailingIcon = { Icon(Icons.Rounded.Close, stringResource(R.string.show_all)) })
                    }
                    BarChart(s)
                }
            }
            if (s.items.isEmpty()) item { Hint(stringResource(R.string.no_usage_yet)) }
            val largest = s.items.firstOrNull()?.totals?.of(q.metric) ?: 1
            items(s.items, key = { it.key }) { item ->
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                        .clickable { edit { it.copy(item = if (it.item == item.key) null else item.key) } }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (q.kind == UsageKind.APP) AppIcon(item.key) else Icon(Icons.Rounded.Language, null, Modifier.width(36.dp), MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row {
                            Text(item.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(value(q.metric, item.totals.of(q.metric)), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        LinearProgressIndicator(
                            { item.totals.of(q.metric).toFloat() / largest }, Modifier.fillMaxWidth().padding(top = 6.dp),
                            color = barColor(q.metric), trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {},
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun barColor(metric: Metric): Color =
    if (metric == Metric.BLOCKED) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary

@Composable
private fun MetricTile(label: Int, value: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Panel(modifier, onClick, if (selected) MaterialTheme.colorScheme.primaryContainer else null) {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(value, style = MaterialTheme.typography.titleLarge, maxLines = 1)
    }
}

/** One series, one hue. Tapping a bar shows its value; the list below is the same data as text. */
@Composable
private fun BarChart(s: StatsState) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val q = s.query
    var chosen by remember(q, s.firstDay) { mutableStateOf<Int?>(null) }
    val max = (s.bars.maxOrNull() ?: 0).coerceAtLeast(1)
    fun name(i: Int): String = if (q.span == Span.DAY) {
        val hour = (s.dayStartHour + i) % 24
        resources.getString(R.string.time_range, context.clockTime(hour * 60), context.clockTime((hour + 1) % 24 * 60))
    } else {
        s.firstDay.plusDays(i.toLong()).dayOfWeek.getDisplayName(TextStyle.FULL, context.locale)
    }
    val peak = s.bars.indexOf(s.bars.maxOrNull() ?: 0).takeIf { (s.bars.maxOrNull() ?: 0) > 0 }
    val shown = chosen ?: peak
    Text(
        when {
            shown == null -> stringResource(R.string.no_usage_yet)
            chosen == null -> stringResource(R.string.busiest, name(shown), value(q.metric, s.bars[shown]))
            else -> stringResource(R.string.label_value, name(shown), value(q.metric, s.bars[shown]))
        },
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val color = barColor(q.metric)
    Row(Modifier.fillMaxWidth().height(150.dp), Arrangement.spacedBy(2.dp), Alignment.Bottom) {
        s.bars.forEachIndexed { i, amount ->
            val description = stringResource(R.string.label_value, name(i), value(q.metric, amount))
            Box(
                Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = description }
                    .clickable(remember { MutableInteractionSource() }, null) { chosen = if (chosen == i) null else i },
                Alignment.BottomCenter,
            ) {
                val fraction = if (amount == 0L) 0.008f else (amount.toFloat() / max).coerceAtLeast(0.02f)
                Box(
                    Modifier.widthIn(max = 28.dp).fillMaxWidth().fillMaxHeight(fraction)
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        .background(
                            when {
                                amount == 0L -> MaterialTheme.colorScheme.outlineVariant
                                chosen != null && chosen != i -> color.copy(alpha = 0.4f)
                                else -> color
                            },
                        ),
                )
            }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        if (q.span == Span.WEEK) {
            for (i in 0..6) {
                Text(
                    s.firstDay.plusDays(i.toLong()).dayOfWeek.getDisplayName(TextStyle.SHORT, context.locale), Modifier.weight(1f),
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                )
            }
        } else {
            for (i in 0 until 24 step 6) {
                Text(context.clockTime((s.dayStartHour + i) % 24 * 60), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
