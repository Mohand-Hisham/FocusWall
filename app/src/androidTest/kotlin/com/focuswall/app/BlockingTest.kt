package com.focuswall.app

import android.app.UiAutomation
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.focuswall.app.ui.MainActivity
import com.focuswall.engine.BlockTargets
import com.focuswall.engine.Blocking
import com.focuswall.engine.Condition
import com.focuswall.engine.PinHash
import com.focuswall.engine.QuickBlock
import com.focuswall.engine.QuickMode
import com.focuswall.engine.StrictConfig
import com.focuswall.engine.UnlockGoal
import com.focuswall.engine.UnlockMethod
import com.focuswall.engine.UnlockProof
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.time.Instant

/** Runs on an emulator with the real accessibility service switched on. */
@RunWith(AndroidJUnit4::class)
class BlockingTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val blocker get() = (context.applicationContext as App).blocker
    private lateinit var device: UiDevice

    /** Emulators without hardware acceleration need far longer: pass "slowness" as a runner argument. */
    private val slowness = InstrumentationRegistry.getArguments().getString("slowness")?.toLong() ?: 1

    @Before fun enableService() {
        // Without this flag, UI tests switch every accessibility service off.
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        if (blocker.controller == null) {
            // Starting a test stops the app. Android reconnects the service only when the setting really changes.
            device.executeShellCommand("settings delete secure enabled_accessibility_services")
            Thread.sleep(1000 * slowness)
        }
        device.executeShellCommand("settings put secure enabled_accessibility_services ${context.packageName}/com.focuswall.app.service.WallAccessibilityService")
        device.executeShellCommand("settings put secure accessibility_enabled 1")
        runBlocking { blocker.ready() }
        waitFor("the accessibility service to connect") { blocker.controller != null }
        device.pressHome()
    }

    /** What was on screen when the test ended, for the log of a failed build. */
    private fun logScreen() {
        val xml = ByteArrayOutputStream().also { runCatching { device.dumpWindowHierarchy(it) } }.toString()
        Log.i("ScreenDump", "==== front ${device.currentPackageName}")
        Regex("<node[^>]*>").findAll(xml).map { it.value }.forEach { node ->
            fun value(name: String) = Regex(" $name=\"([^\"]*)\"").find(node)?.groupValues?.get(1).orEmpty()
            val seen = listOf("text", "content-desc", "resource-id").map(::value)
            if (seen.any { it.isNotEmpty() }) Log.i("ScreenDump", "${value("package")} ${value("class")} $seen")
        }
    }

    @After fun cleanUp() = runBlocking {
        logScreen()
        blocker.unlock(UnlockProof.Pin(PIN), UnlockGoal.End)
        blocker.stopQuick()
        device.pressHome()
        Unit
    }

    private fun waitFor(what: String, millis: Long = 20_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + millis * slowness
        while (!condition()) {
            assertTrue("Timed out waiting for $what. In front: ${device.currentPackageName}", System.currentTimeMillis() < end)
            Thread.sleep(200)
        }
    }

    private fun open(intent: Intent) =
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))

    private fun quick(targets: BlockTargets) = runBlocking {
        assertTrue(blocker.saveQuick { QuickBlock(targets, QuickMode.OPEN) })
        assertTrue(blocker.startQuick())
    }

    private fun wall(name: String) = By.text(context.getString(R.string.blocked_title, name))

    @Test fun mainScreenOpens() {
        open(Intent(context, MainActivity::class.java))
        assertNotNull(device.wait(Until.findObject(By.pkg(context.packageName)), 20_000 * slowness))
        waitFor("a first screen") { device.hasObject(By.text(context.getString(R.string.get_started))) || device.hasObject(By.text(context.getString(R.string.quick_block))) }
    }

    @Test fun blockedAppIsReplacedByTheWallAndOpensAgainAfterwards() {
        val launch = CANDIDATES.firstNotNullOf { context.packageManager.getLaunchIntentForPackage(it) }
        val pkg = launch.`package` ?: launch.component!!.packageName
        Log.i("BlockingTest", "Blocking $pkg")
        quick(BlockTargets(apps = setOf(pkg)))
        open(launch)
        waitFor("the block page") { device.currentPackageName == context.packageName }
        assertNotNull(device.wait(Until.findObject(By.textContains("behind the wall")), 10_000 * slowness))

        runBlocking { assertTrue(blocker.stopQuick()) }
        device.pressHome()
        open(launch)
        waitFor("$pkg to open") { device.currentPackageName == pkg }
        Thread.sleep(4000 * slowness)
        assertFalse(device.hasObject(By.textContains("behind the wall")))
    }

    @Test fun blockedWebsiteIsRecognisedInChrome() {
        assertNotNull("The emulator image must contain Chrome", context.packageManager.getLaunchIntentForPackage(CHROME))
        fun visit(url: String) = open(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(CHROME))
        quick(BlockTargets(websites = setOf("example.org")))
        visit("https://example.com/")
        waitFor("Chrome") { device.currentPackageName == CHROME }
        Thread.sleep(6000 * slowness)
        assertNull("example.com is not blocked", device.findObject(By.textContains("behind the wall")))
        visit("https://www.example.org/")
        assertNotNull(device.wait(Until.findObject(wall("example.org")) , 30_000 * slowness) ?: device.findObject(wall("www.example.org")))

        device.findObject(By.text(context.getString(R.string.leave_page))).click()
        waitFor("Chrome after leaving the page") { device.currentPackageName == CHROME }
        Thread.sleep(8000 * slowness)
        assertNull("The browser has left the blocked page", device.findObject(By.textContains("behind the wall")))
    }

    @Test fun strictModeProtectsItsSettingsPageUntilUnlocked() {
        val info = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        quick(BlockTargets(apps = setOf("com.example.none")))
        runBlocking {
            assertTrue(blocker.startStrict(StrictConfig(UnlockMethod.PIN, PinHash.create(PIN), preventUninstall = true)))
            assertFalse("Quick Block must stay on", blocker.stopQuick())
        }
        open(info)
        waitFor("the app info page to be closed") { device.hasObject(By.textContains("behind the wall")) }

        runBlocking {
            assertNotNull(blocker.unlock(UnlockProof.Pin("0000"), UnlockGoal.End).error)
            assertNull(blocker.unlock(UnlockProof.Pin(PIN), UnlockGoal.End).session)
        }
        device.pressHome()
        open(info)
        waitFor("the app info page") { device.currentPackageName == "com.android.settings" }
        Thread.sleep(4000 * slowness)
        assertTrue(device.currentPackageName == "com.android.settings")
    }

    @Test fun strictModeFollowsTheChosenDays() {
        val launch = CANDIDATES.firstNotNullOf { context.packageManager.getLaunchIntentForPackage(it) }
        val pkg = launch.`package` ?: launch.component!!.packageName
        val today = Instant.ofEpochMilli(blocker.clock.now()).atZone(blocker.clock.zone()).dayOfWeek.value
        // Two days from now, so that midnight cannot fall into this test.
        val other = (today + 1) % 7 + 1
        fun days(vararg d: Int) = listOf(Condition.Time(d.toSet(), listOf(Condition.Time.WHOLE_DAY)))
        val before = runBlocking { blocker.ready().schedules }
        val schedule = Blocking(name = "Days", targets = BlockTargets(apps = setOf(pkg)), conditions = days(other))
        runBlocking { assertTrue(blocker.saveSchedule(schedule)) }
        val saved = runBlocking { blocker.ready().schedules }.first { it !in before }
        try {
            runBlocking { assertTrue(blocker.startStrict(StrictConfig(UnlockMethod.SCHEDULES, scheduleIds = setOf(saved.id)))) }
            assertFalse("A free day locks nothing", blocker.strictLocked())
            open(launch)
            waitFor("$pkg to open on a free day") { device.currentPackageName == pkg }
            Thread.sleep(4000 * slowness)
            assertNull(device.findObject(By.textContains("behind the wall")))
            device.pressHome()

            // Allowed because nothing is locked yet. From here on today is a chosen day.
            runBlocking { assertTrue(blocker.saveSchedule(saved.copy(conditions = days(today, today % 7 + 1)))) }
            assertTrue(blocker.strictLocked())
            assertNull("No time limit", runBlocking { blocker.ready() }.strict!!.capAt)
            open(launch)
            waitFor("the block page on a chosen day") { device.hasObject(By.textContains("behind the wall")) }
            runBlocking {
                assertFalse("The days cannot be changed while locked", blocker.saveSchedule(saved))
                assertFalse(blocker.deleteSchedule(saved.id))
                assertNotNull(blocker.unlockWithSchedules().error)
            }
        } finally {
            runBlocking {
                blocker.editStrict { s, now -> s.copy(unlockedUntil = now + 60_000) }
                blocker.deleteSchedule(saved.id)
                blocker.unlockWithSchedules()
            }
        }
        assertNull(runBlocking { blocker.ready() }.strict)
    }

    private companion object {
        const val PIN = "4821"
        const val CHROME = "com.android.chrome"
        val CANDIDATES = listOf(
            "com.google.android.youtube", "com.google.android.apps.maps", "com.google.android.calendar",
            "com.android.calendar", "com.android.gallery3d", CHROME,
        )
    }
}
