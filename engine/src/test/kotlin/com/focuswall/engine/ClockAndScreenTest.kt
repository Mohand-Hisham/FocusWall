package com.focuswall.engine

import org.junit.Assert.*
import org.junit.Test

class ClockAndScreenTest {
    private val anchor = ClockAnchor(trusted = 1000, wall = 1000, elapsed = 500, bootCount = 1)

    @Test fun movingTheClockDoesNotMoveTrustedTime() {
        val ahead = TrustedClock.read(anchor, ClockReading(wall = 999_000, elapsed = 600, bootCount = 1), guarded = true)
        assertEquals(1100, ahead.trusted)
        val back = TrustedClock.read(ahead, ClockReading(wall = 5, elapsed = 700, bootCount = 1), guarded = true)
        assertEquals(1200, back.trusted)
    }

    @Test fun rebootKeepsTheKnownOffset() {
        val moved = TrustedClock.read(anchor, ClockReading(51_000, 1500, 1), guarded = true) // 49 s ahead of trusted 2000
        assertEquals(2000, moved.trusted)
        assertEquals(12_000, TrustedClock.read(moved, ClockReading(61_000, 10, 2), guarded = true).trusted)
        assertEquals("never backwards", 2000, TrustedClock.read(moved, ClockReading(3, 10, 2), guarded = true).trusted)
    }

    @Test fun withoutStrictModeTheDeviceClockCounts() {
        assertEquals(77, TrustedClock.read(anchor, ClockReading(77, 600, 1), guarded = false).trusted)
        assertEquals(77, TrustedClock.read(null, ClockReading(77, 600, 1), guarded = true).trusted)
    }

    @Test fun networkTimeWins() {
        assertEquals(4242, TrustedClock.read(anchor, ClockReading(9, 600, 1, network = 4242), guarded = true).trusted)
    }

    @Test fun ownSystemPagesAreRecognised() {
        fun s(pkg: String, cls: String, texts: List<String>, ids: Set<String> = emptySet()) =
            ScreenRules.isOwnAppControl(ScreenInfo(pkg, cls, texts, ids), "FocusWall")
        assertTrue(s("com.android.settings", "x.InstalledAppDetailsTop", listOf("FocusWall")))
        assertTrue(s("com.android.settings", "x.SubSettings", listOf("FocusWall"), setOf("com.android.settings:id/entity_header")))
        assertFalse(s("com.android.settings", "x.SubSettings", listOf("FocusWall", "Gmail"), setOf("android:id/title")))
        assertFalse(s("com.android.settings", "x.InstalledAppDetailsTop", listOf("Gmail")))
        assertTrue(s("com.google.android.packageinstaller", "x.UninstallerActivity", listOf("FocusWall")))
        assertFalse(s("com.google.android.packageinstaller", "x.PackageInstallerActivity", listOf("FocusWall", "Update")))
        // Android 16: no view ids and one class for all pages.
        assertTrue(s("com.android.settings", "com.android.settings.spa.SpaActivity", listOf("App info", "FocusWall", "Open", "Uninstall", "Force stop")))
        assertFalse(s("com.android.settings", "com.android.settings.spa.SpaActivity", listOf("All apps", "FocusWall", "Gmail")))
        assertFalse(s("com.android.settings", "com.android.settings.spa.SpaActivity", listOf("App info", "Gmail", "Uninstall", "Force stop")))
        val german = ScreenInfo("com.android.settings", "", listOf("FocusWall", "Beenden erzwingen"))
        assertFalse(ScreenRules.isOwnAppControl(german, "FocusWall"))
        assertTrue(ScreenRules.isOwnAppControl(german, "FocusWall", setOf("Beenden erzwingen")))
        assertFalse(s("com.whatsapp", "x.DeviceAdminAdd", listOf("FocusWall")))
    }

    @Test fun purchasesAndRecents() {
        assertTrue(ScreenRules.isPurchaseScreen("com.android.vending", "com.google.android.finsky.billing.acquire.SheetUiBuilderHostActivity"))
        assertFalse(ScreenRules.isPurchaseScreen("com.android.vending", "com.google.android.finsky.activities.MainActivity"))
        assertFalse(ScreenRules.isPurchaseScreen("game", "x.billing.Y"))
        assertTrue(ScreenRules.isRecents(ScreenInfo("com.android.systemui", "com.android.systemui.recents.RecentsActivity"), null))
        assertTrue(ScreenRules.isRecents(ScreenInfo("home", "x", viewIds = setOf("home:id/overview_panel")), "home"))
        assertFalse(ScreenRules.isRecents(ScreenInfo("com.recents.game", "recents"), "home"))
    }

    @Test fun browserRulesAreConsistent() {
        val all = BrowserRules.rules.flatMap { it.packages }
        assertEquals(all.size, all.toSet().size)
        assertTrue("com.android.chrome:id/url_bar" in BrowserRules.resourceNames("com.android.chrome"))
        assertTrue(BrowserRules.resourceNames("unknown").isEmpty())
    }
}
