package com.focuswall.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.focuswall.app.core.BlockEvent
import com.focuswall.app.data.InstalledApp
import com.focuswall.app.data.ThemeChoice
import com.focuswall.app.ui.block.BlockPage
import com.focuswall.app.ui.common.LengthPicker
import com.focuswall.app.ui.common.Page
import com.focuswall.app.ui.common.Panel
import com.focuswall.app.ui.common.length
import com.focuswall.app.ui.common.locale
import com.focuswall.app.ui.home.HomeActions
import com.focuswall.app.ui.home.HomeContent
import com.focuswall.app.ui.home.HomeState
import com.focuswall.app.ui.home.Limit
import com.focuswall.app.ui.home.QuickBlockContent
import com.focuswall.app.ui.home.ScheduleItem
import com.focuswall.app.ui.more.Health
import com.focuswall.app.ui.more.LessonsContent
import com.focuswall.app.ui.onboarding.OnboardingContent
import com.focuswall.app.ui.schedule.Draft
import com.focuswall.app.ui.schedule.ScheduleContent
import com.focuswall.app.ui.schedule.TargetsPickerContent
import com.focuswall.app.ui.schedule.Templates
import com.focuswall.app.ui.stats.StatsContent
import com.focuswall.app.ui.stats.StatsItem
import com.focuswall.app.ui.stats.StatsQuery
import com.focuswall.app.ui.stats.StatsState
import com.focuswall.app.ui.stats.Totals
import com.focuswall.app.ui.strict.FollowedSchedule
import com.focuswall.app.ui.theme.FocusWallTheme
import com.focuswall.engine.BlockTargets
import com.focuswall.engine.Blocking
import com.focuswall.engine.Condition
import com.focuswall.engine.Decision
import com.focuswall.engine.Interval
import com.focuswall.engine.MINUTE
import com.focuswall.engine.MatchKind
import com.focuswall.engine.Period
import com.focuswall.engine.QuickBlock
import com.focuswall.engine.QuickMode
import com.focuswall.engine.ScheduleStatus
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws every main screen in both languages. With SCREENSHOTS=dir set, the pictures are saved for review. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [36], qualifiers = "w400dp-h860dp-xhdpi")
class ScreensTest(private val language: String, private val theme: ThemeChoice) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun parameters() = listOf(arrayOf<Any>("en", ThemeChoice.LIGHT), arrayOf<Any>("ar", ThemeChoice.DARK))
    }

    private val now = 1_772_445_600_000L // 2026-03-02 10:00 UTC
    private val text get() = rule.activity

    private fun show(name: String, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("+$language")
        rule.activityRule.scenario.recreate()
        rule.setContent { FocusWallTheme(theme, content) }
        rule.waitForIdle()
        rule.onRoot().assertIsDisplayed()
        val dir = System.getenv("SCREENSHOTS") ?: return
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        File(dir).mkdirs()
        File(dir, "$name-$language.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val work = Blocking(
        1, "Work", "work", targets = BlockTargets(apps = setOf("a", "b", "c"), websites = setOf("reddit.com"), blockAdult = true),
        conditions = listOf(Condition.Time(setOf(1, 2, 3, 4, 5), listOf(Interval(540, 1020))), Condition.Wifi(setOf("Office"))),
    )
    private val limit = Blocking(2, "Social", "limit", targets = BlockTargets(apps = setOf("a")), conditions = listOf(Condition.Usage(30, Period.DAILY)))

    private fun home(running: Boolean): HomeState {
        val quick = QuickBlock(BlockTargets(apps = setOf("a", "b")), QuickMode.POMODORO)
        val shown = if (running) quick.start(now - 10 * MINUTE) else quick
        return HomeState(
            now, shown, shown.phase(now), false,
            listOf(
                ScheduleItem(work, ScheduleStatus.Active(now + 7 * 60 * MINUTE), false, emptyList()),
                ScheduleItem(limit, ScheduleStatus.Waiting(null), true, listOf(Limit(12 * MINUTE, 30 * MINUTE, false))),
            ),
            false, if (running) emptyList() else listOf(Health.ACCESSIBILITY, Health.USAGE),
        )
    }

    @Test fun homeIdle() = show("home-idle") { HomeContent(home(false), {}, HomeActions()) }

    @Test fun homeRunningCanBeStopped() {
        var stopped = false
        show("home-running") { HomeContent(home(true), {}, HomeActions(toggleQuick = { stopped = true })) }
        rule.onNodeWithText(text.getString(R.string.stop)).performClick()
        assertTrue(stopped)
    }

    @Test fun quickBlock() {
        var saved = QuickBlock(mode = QuickMode.TIMER)
        show("quick") { QuickBlockContent(saved, {}, {}) { saved = it(saved) } }
        rule.onNodeWithText(text.getString(R.string.mode_pomodoro)).performScrollTo().performClick()
        assertEquals(QuickMode.POMODORO, saved.mode)
    }

    @Test fun schedule() = show("schedule") { ScheduleContent(Draft(work, work, true), {}, {}, {}, {}, {}, {}) }

    @Test fun strictDaysCanBePicked() {
        var b by mutableStateOf(work.copy(conditions = emptyList(), enabled = false))
        val now = now
        show("strict-days") {
            Page("Strict Mode") { p ->
                Column(Modifier.padding(p).padding(16.dp)) { Panel { FollowedSchedule(b, now, { b = b.toggleDay(it) }, { b = b.copy(enabled = true) }, {}) } }
            }
        }
        rule.onNodeWithText(text.getString(R.string.no_free_days)).assertIsDisplayed()
        rule.onNodeWithText(text.getString(R.string.switch_on)).performClick()
        val friday = DayOfWeek.FRIDAY.getDisplayName(TextStyle.SHORT, text.locale)
        rule.onNodeWithText(friday).performClick()
        assertTrue(b.enabled)
        assertEquals(setOf(1, 2, 3, 4, 6, 7), b.days)
        rule.onNodeWithText(text.getString(R.string.free_days, friday)).assertIsDisplayed()
    }

    @Test fun timerTakesAnyLength() {
        var minutes by mutableIntStateOf(90)
        show("timer") {
            Page("Strict Mode") { p -> Column(Modifier.padding(p).padding(16.dp)) { Panel { LengthPicker(minutes) { minutes = it } } } }
        }
        rule.onNodeWithText(text.length(120)).performClick()
        assertEquals(120, minutes)
        rule.onNodeWithText(text.length(7 * 1440)).performClick()
        assertEquals(7 * 1440, minutes)
    }

    @Test fun picker() {
        var chosen = BlockTargets(websites = setOf("reddit.com"))
        val apps = listOf(InstalledApp("com.a", "Alpha", false), InstalledApp("com.b", "Beta", false))
        show("picker") { TargetsPickerContent(chosen, apps, { chosen = it }, {}) }
        rule.onNodeWithText("Beta").performClick()
        assertEquals(setOf("com.b"), chosen.apps)
        rule.onNodeWithText(text.getString(R.string.tab_websites)).performClick()
        rule.onNodeWithText("reddit.com").assertIsDisplayed()
        rule.onNodeWithText(text.getString(R.string.tab_options)).performClick()
        rule.onNodeWithText(text.getString(R.string.mode_allowlist)).assertIsDisplayed()
    }

    @Test fun stats() {
        val items = listOf(StatsItem("com.a", "Alpha", Totals(95 * MINUTE, 12, 3)), StatsItem("com.b", "Beta", Totals(20 * MINUTE, 4, 0)))
        val bars = List(24) { if (it in 7..22) (it * 7 % 40) * MINUTE else 0L }
        show("stats") {
            StatsContent(StatsState(StatsQuery(), LocalDate.of(2026, 3, 2), 0, Totals(115 * MINUTE, 16, 3), bars, items, true), {}, {})
        }
        rule.onAllNodesWithText("Alpha")[0].assertExists()
    }

    @Test fun blockPage() {
        val decision = Decision.Block(1, "Work", MatchKind.WEBSITE, work.conditions, now + 83 * MINUTE)
        show("block") { BlockPage(BlockEvent(decision, "com.android.chrome", "Chrome", "reddit.com", now), { now }, {}, {}) }
        rule.onNodeWithText(text.getString(R.string.leave_page)).performScrollTo().assertIsDisplayed()
    }

    @Test fun lessons() = show("lessons") { LessonsContent(setOf(0), {}, {}) }

    @Test fun onboarding() = show("onboarding") { OnboardingContent {} }

    @Test fun everyTemplateBuildsAndLessonsAreComplete() {
        assertEquals(Templates.all.size, Templates.all.map { it.key }.toSet().size)
        for (t in Templates.all) assertNotNull(t.build(ApplicationProvider.getApplicationContext()))
        val sizes = listOf(R.array.lesson_titles, R.array.lesson_bodies, R.array.lesson_steps).map { RuntimeEnvironment.getApplication().resources.getStringArray(it).size }
        assertEquals(1, sizes.toSet().size)
    }
}
