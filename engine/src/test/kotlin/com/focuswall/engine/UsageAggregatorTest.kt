package com.focuswall.engine

import com.focuswall.engine.UsageEvent.Type.*
import org.junit.Assert.assertEquals
import org.junit.Test

class UsageAggregatorTest {
    private val ten = at("2026-03-02T10:00")
    private fun e(min: Int, pkg: String, type: UsageEvent.Type) = UsageEvent(ten + min * MINUTE, pkg, type)
    private fun run(vararg e: UsageEvent, until: Int = 600) =
        UsageAggregator.aggregate(e.toList(), ten + until * MINUTE, UTC).associateBy { it.pkg to (it.hour - ten) / HOUR }

    @Test fun splitsTimeAtTheHour() {
        val r = run(e(50, "a", RESUMED), e(75, "a", PAUSED))
        assertEquals(10 * MINUTE, r["a" to 0L]!!.millis)
        assertEquals(15 * MINUTE, r["a" to 1L]!!.millis)
        assertEquals(1, r["a" to 0L]!!.launches)
        assertEquals(0, r["a" to 1L]!!.launches)
    }

    @Test fun movingBetweenScreensOfOneAppIsNotALaunch() {
        val r = run(e(0, "a", RESUMED), e(1, "a", PAUSED), e(1, "a", RESUMED), e(5, "b", RESUMED), e(6, "a", RESUMED), e(7, "a", PAUSED))
        assertEquals(2, r["a" to 0L]!!.launches)
        assertEquals(6 * MINUTE, r["a" to 0L]!!.millis)
        assertEquals(1 * MINUTE, r["b" to 0L]!!.millis)
    }

    @Test fun screenOffAndQueryEndCloseTheSession() {
        assertEquals(3 * MINUTE, run(e(0, "a", RESUMED), e(3, "", SCREEN_OFF))["a" to 0L]!!.millis)
        assertEquals(20 * MINUTE, run(e(0, "a", RESUMED), until = 20)["a" to 0L]!!.millis)
    }
}
