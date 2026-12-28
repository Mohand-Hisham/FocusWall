package com.focuswall.engine

import java.time.LocalDateTime
import java.time.ZoneId

val CAIRO: ZoneId = ZoneId.of("Africa/Cairo")
val UTC: ZoneId = ZoneId.of("UTC")

/** 2026-03-02 is a Monday. */
fun at(text: String, zone: ZoneId = UTC): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

fun app(pkg: String, phase: Phase = Phase.LAUNCH) = Subject.App(pkg, phase)
fun web(url: String, browser: String = "com.android.chrome") = Subject.Web(browser, Urls.parse(url)!!, Phase.LAUNCH)

fun ctx(now: Long = at("2026-03-02T10:00"), today: List<UsageEntry> = emptyList(), hour: List<UsageEntry> = emptyList()) =
    EngineContext(now = now, zone = UTC, usageToday = today, usageThisHour = hour)

fun schedule(vararg conditions: Condition, targets: BlockTargets = BlockTargets(apps = setOf("game")), id: Long = 1) =
    Blocking(id = id, name = "S$id", targets = targets, conditions = conditions.toList())

fun usage(item: String, minutes: Int, launches: Int = 0, kind: UsageKind = UsageKind.APP) =
    UsageEntry(kind, item, minutes * MINUTE, launches)
