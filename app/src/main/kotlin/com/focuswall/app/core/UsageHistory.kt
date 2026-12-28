package com.focuswall.app.core

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import com.focuswall.app.data.UsageRow
import com.focuswall.engine.DAY
import com.focuswall.engine.UsageAggregator
import com.focuswall.engine.UsageEvent
import com.focuswall.engine.UsageKind
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** Reads the system's usage events. They reach back about a week. */
@Singleton
class UsageHistory @Inject constructor(@ApplicationContext private val context: Context) {
    fun read(now: Long, zone: ZoneId): List<UsageRow> {
        if (!Permissions.usageAccess(context)) return emptyList()
        return UsageAggregator.aggregate(events(now - 8 * DAY, now), now, zone)
            .filter { it.pkg != context.packageName }
            .map { UsageRow(it.hour, UsageKind.APP, it.pkg, it.millis, it.launches) }
    }

    /** The app most recently brought to the front, for use without the accessibility service. */
    fun foreground(now: Long): Pair<String, String?>? {
        val events = context.getSystemService(UsageStatsManager::class.java).queryEvents(now - 10_000, now) ?: return null
        val event = UsageEvents.Event()
        var result: Pair<String, String?>? = null
        while (events.getNextEvent(event)) {
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) result = event.packageName to event.className
        }
        return result
    }

    private fun events(from: Long, to: Long): List<UsageEvent> {
        val events = context.getSystemService(UsageStatsManager::class.java).queryEvents(from, to) ?: return emptyList()
        val event = UsageEvents.Event()
        val result = ArrayList<UsageEvent>()
        while (events.getNextEvent(event)) {
            val type = when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> UsageEvent.Type.RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED -> UsageEvent.Type.PAUSED
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.DEVICE_SHUTDOWN -> UsageEvent.Type.SCREEN_OFF
                else -> continue
            }
            result += UsageEvent(event.timeStamp, event.packageName.orEmpty(), type)
        }
        return result
    }
}
