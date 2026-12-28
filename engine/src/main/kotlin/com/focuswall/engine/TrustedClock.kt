package com.focuswall.engine

import kotlinx.serialization.Serializable

/**
 * Time that cannot be moved by changing the device clock.
 *
 * Within one boot it advances with the monotonic clock. Over a reboot the hardware clock is used, corrected by the
 * last known difference to trusted time, and it never goes backwards. When [guarded] is false (no Strict Mode) the
 * device clock is simply accepted, so legitimate corrections work.
 */
@Serializable
data class ClockAnchor(val trusted: Long, val wall: Long, val elapsed: Long, val bootCount: Int)

data class ClockReading(
    val wall: Long,
    val elapsed: Long,
    val bootCount: Int,
    /** Time from the network, when the system offers it. */
    val network: Long? = null,
)

object TrustedClock {
    fun read(anchor: ClockAnchor?, reading: ClockReading, guarded: Boolean): ClockAnchor {
        val trusted = when {
            reading.network != null -> reading.network
            anchor == null || !guarded -> reading.wall
            anchor.bootCount == reading.bootCount && reading.elapsed >= anchor.elapsed ->
                anchor.trusted + (reading.elapsed - anchor.elapsed)
            else -> maxOf(anchor.trusted, reading.wall - (anchor.wall - anchor.trusted))
        }
        return ClockAnchor(trusted, reading.wall, reading.elapsed, reading.bootCount)
    }
}
