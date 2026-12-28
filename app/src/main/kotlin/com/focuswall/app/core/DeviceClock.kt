package com.focuswall.app.core

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import com.focuswall.app.data.Store
import com.focuswall.engine.ClockAnchor
import com.focuswall.engine.ClockReading
import com.focuswall.engine.TrustedClock
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** The time source for every decision. While [guarded], changing the device clock or time zone has no effect. */
@Singleton
class DeviceClock @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: Store,
) {
    @Volatile private var anchor: ClockAnchor? = null
    @Volatile private var frozenZone: ZoneId? = null
    @Volatile var guarded = false
        private set

    private val bootCount = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    fun now(): Long =
        if (guarded) TrustedClock.read(anchor, reading(withNetwork = false), true).trusted else System.currentTimeMillis()

    fun zone(): ZoneId {
        val automatic = Settings.Global.getInt(context.contentResolver, Settings.Global.AUTO_TIME_ZONE, 1) == 1
        return frozenZone?.takeIf { guarded && !automatic } ?: ZoneId.systemDefault()
    }

    suspend fun restore(guarded: Boolean, zoneId: String?) {
        anchor = store.clock.get()
        apply(guarded, zoneId)
    }

    suspend fun setGuard(guarded: Boolean, zoneId: String?) {
        // Trust the device clock once more at the moment Strict Mode starts.
        if (guarded && !this.guarded) anchor = TrustedClock.read(null, reading(withNetwork = true), false)
        apply(guarded, zoneId)
    }

    private suspend fun apply(guarded: Boolean, zoneId: String?) {
        this.guarded = guarded
        frozenZone = zoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() }
        sync()
    }

    /** Saves the relation between trusted and device time, so it survives process death and reboots. */
    suspend fun sync() {
        val next = TrustedClock.read(anchor, reading(withNetwork = guarded), guarded)
        anchor = next
        store.clock.set(next)
    }

    private fun reading(withNetwork: Boolean): ClockReading {
        val network = if (withNetwork && Build.VERSION.SDK_INT >= 33) {
            runCatching { SystemClock.currentNetworkTimeClock().millis() }.getOrNull()
        } else {
            null
        }
        return ClockReading(System.currentTimeMillis(), SystemClock.elapsedRealtime(), bootCount, network)
    }
}
