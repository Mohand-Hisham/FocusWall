package com.focuswall.app.ui.common

import android.content.Context
import android.text.format.DateFormat
import com.focuswall.app.R
import com.focuswall.engine.Blocking
import com.focuswall.engine.Condition
import com.focuswall.engine.DAY
import com.focuswall.engine.Decision
import com.focuswall.engine.HOUR
import com.focuswall.engine.Interval
import com.focuswall.engine.MINUTE
import com.focuswall.engine.MatchKind
import com.focuswall.engine.Period
import com.focuswall.engine.ScheduleStatus
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** Texts that need more than a plain resource. Every function follows the language of [Context]. */
val Context.locale: Locale get() = resources.configuration.locales[0]

fun Context.duration(millis: Long): String {
    val minutes = millis / MINUTE
    return when {
        minutes >= 60 && minutes % 60 == 0L -> getString(R.string.duration_h, minutes / 60)
        minutes >= 60 -> getString(R.string.duration_hm, minutes / 60, minutes % 60)
        minutes > 0 || millis == 0L -> getString(R.string.duration_m, minutes)
        else -> getString(R.string.duration_under_minute)
    }
}

/** A chosen length, with days from two days on: 2 d 3 h. */
fun Context.length(minutes: Int): String {
    if (minutes < 2 * 1440) return duration(minutes * MINUTE)
    val days = getString(R.string.duration_d, minutes / 1440)
    return if (minutes % 1440 == 0) days else days + " " + duration(minutes % 1440 * MINUTE)
}

/** Ticking form: 1:05:09 or 24:59. */
fun Context.countdown(millis: Long): String {
    val s = (millis.coerceAtLeast(0) + 999) / 1000
    return if (s >= 3600) String.format(locale, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    else String.format(locale, "%d:%02d", s / 60, s % 60)
}

fun Context.clockTime(minutes: Int): String {
    val pattern = if (DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm a"
    return LocalTime.of(minutes / 60 % 24, minutes % 60).format(DateTimeFormatter.ofPattern(pattern, locale).withDecimalStyle(DecimalStyle.of(locale)))
}

fun Context.moment(time: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
    val at = Instant.ofEpochMilli(time).atZone(zone)
    val days = at.toLocalDate().toEpochDay() - Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
    val clock = clockTime(at.hour * 60 + at.minute)
    return when (days) {
        0L -> clock
        1L -> getString(R.string.tomorrow_at, clock)
        in 2L..6L -> getString(R.string.day_at, at.dayOfWeek.getDisplayName(TextStyle.FULL, locale), clock)
        else -> getString(R.string.day_at, at.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withDecimalStyle(DecimalStyle.of(locale))), clock)
    }
}

fun Context.weekDays(): List<DayOfWeek> {
    val first = WeekFields.of(locale).firstDayOfWeek
    return (0L..6L).map { first.plus(it) }
}

fun Context.days(days: Set<Int>): String = when {
    days.size == 7 -> getString(R.string.every_day)
    else -> weekDays().filter { it.value in days }.joinToString(getString(R.string.list_separator)) { it.getDisplayName(TextStyle.SHORT, locale) }
}

fun Context.interval(i: Interval): String =
    if (i.start == i.end) getString(R.string.whole_day) else getString(R.string.time_range, clockTime(i.start), clockTime(i.end))

fun Context.condition(c: Condition): String = when (c) {
    is Condition.Time -> getString(
        R.string.condition_time_summary, days(c.days), c.intervals.joinToString(getString(R.string.list_separator)) { interval(it) },
    )
    is Condition.Usage -> getString(
        if (c.period == Period.DAILY) R.string.condition_usage_daily else R.string.condition_usage_hourly, duration(c.minutes * MINUTE),
    )
    is Condition.Launches -> resources.getQuantityString(
        if (c.period == Period.DAILY) R.plurals.condition_launches_daily else R.plurals.condition_launches_hourly, c.launches, c.launches,
    )
    is Condition.Location -> {
        val place = c.label.ifBlank { String.format(Locale.US, "%.4f, %.4f", c.latitude, c.longitude) }
        getString(if (c.inside) R.string.condition_inside else R.string.condition_outside, place)
    }
    is Condition.Wifi -> getString(
        if (c.connected) R.string.condition_wifi_on else R.string.condition_wifi_off, c.ssids.joinToString(getString(R.string.list_separator)),
    )
}

fun Context.scheduleStatus(status: ScheduleStatus, now: Long): String = when (status) {
    ScheduleStatus.Disabled -> getString(R.string.status_off)
    is ScheduleStatus.Paused ->
        if (status.until - now > 3650 * DAY) getString(R.string.status_paused) else getString(R.string.status_paused_until, moment(status.until, now))
    is ScheduleStatus.Active -> status.until?.let { getString(R.string.status_active_until, moment(it, now)) } ?: getString(R.string.status_active)
    is ScheduleStatus.Waiting -> status.nextStart?.let { getString(R.string.status_next, moment(it, now)) } ?: getString(R.string.status_waiting)
}

fun Context.targetsSummary(b: Blocking): String = targetsSummary(b.targets)

fun Context.targetsSummary(t: com.focuswall.engine.BlockTargets): String {
    val parts = buildList {
        if (t.apps.isNotEmpty()) add(resources.getQuantityString(R.plurals.count_apps, t.apps.size, t.apps.size))
        if (t.websites.isNotEmpty()) add(resources.getQuantityString(R.plurals.count_sites, t.websites.size, t.websites.size))
        if (t.keywords.isNotEmpty()) add(resources.getQuantityString(R.plurals.count_keywords, t.keywords.size, t.keywords.size))
        if (t.blockAdult) add(getString(R.string.summary_adult))
        if (t.blockUnsupportedBrowsers) add(getString(R.string.summary_browsers))
        if (t.newAppsSince != null) add(getString(R.string.summary_new_apps))
        if (t.blockPurchases) add(getString(R.string.summary_purchases))
    }
    val text = parts.joinToString(getString(R.string.list_separator))
    return when {
        t.mode == com.focuswall.engine.ListMode.ALLOWLIST && parts.isEmpty() -> getString(R.string.summary_allow_nothing)
        t.mode == com.focuswall.engine.ListMode.ALLOWLIST -> getString(R.string.summary_allow_only, text)
        parts.isEmpty() -> getString(R.string.summary_nothing)
        else -> text
    }
}

fun Context.reason(d: Decision.Block): String = getString(
    when (d.match) {
        MatchKind.APP -> R.string.reason_app
        MatchKind.WEBSITE -> R.string.reason_website
        MatchKind.KEYWORD -> R.string.reason_keyword
        MatchKind.ADULT -> R.string.reason_adult
        MatchKind.NOT_ALLOWED -> R.string.reason_not_allowed
        MatchKind.UNSUPPORTED_BROWSER -> R.string.reason_browser
        MatchKind.NEW_APP -> R.string.reason_new_app
        MatchKind.PURCHASE -> R.string.reason_purchase
        MatchKind.STRICT_SETTINGS -> R.string.reason_strict_settings
        MatchKind.STRICT_RESTART -> R.string.reason_strict_restart
    },
)

fun hoursLabel(millis: Long): Double = millis.toDouble() / HOUR
