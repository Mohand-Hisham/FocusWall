package com.focuswall.app.core

import com.focuswall.app.data.UsageDao
import com.focuswall.app.data.UsageRow
import com.focuswall.engine.UsageEntry
import com.focuswall.engine.UsageKind
import javax.inject.Inject
import javax.inject.Singleton

/** Today's counters in memory, so limits react at once. The database receives them in small batches. */
@Singleton
class UsageLedger @Inject constructor(private val dao: UsageDao) {
    private data class Key(val hour: Long, val kind: UsageKind, val item: String)
    private class Counts(var millis: Long = 0, var launches: Int = 0, var blocked: Int = 0)

    private val counts = HashMap<Key, Counts>()
    private val pending = HashMap<Key, Counts>()

    @Synchronized
    fun add(hour: Long, kind: UsageKind, item: String, millis: Long = 0, launches: Int = 0, blocked: Int = 0) {
        val key = Key(hour, kind, item)
        for (map in listOf(counts, pending)) {
            val c = map.getOrPut(key) { Counts() }
            c.millis += millis
            c.launches += launches
            c.blocked += blocked
        }
    }

    @Synchronized
    fun entries(fromHour: Long): List<UsageEntry> {
        val sums = HashMap<Pair<UsageKind, String>, Counts>()
        for ((key, c) in counts) {
            if (key.hour < fromHour) continue
            val sum = sums.getOrPut(key.kind to key.item) { Counts() }
            sum.millis += c.millis
            sum.launches += c.launches
        }
        return sums.map { (key, c) -> UsageEntry(key.first, key.second, c.millis, c.launches) }
    }

    @Synchronized
    private fun takePending(): List<UsageRow> =
        pending.map { (k, c) -> UsageRow(k.hour, k.kind, k.item, c.millis, c.launches, c.blocked) }.also { pending.clear() }

    suspend fun flush() {
        val rows = takePending()
        if (rows.isNotEmpty()) dao.addAll(rows)
    }

    suspend fun reload(from: Long) {
        flush()
        val rows = dao.between(from, Long.MAX_VALUE)
        synchronized(this) {
            counts.clear()
            for (r in rows) counts[Key(r.hour, r.kind, r.item)] = Counts(r.millis, r.launches, r.blocked)
            // Anything recorded while the database was being read is still pending.
            for ((k, p) in pending) counts.getOrPut(k) { Counts() }.let {
                it.millis += p.millis
                it.launches += p.launches
                it.blocked += p.blocked
            }
        }
    }
}
