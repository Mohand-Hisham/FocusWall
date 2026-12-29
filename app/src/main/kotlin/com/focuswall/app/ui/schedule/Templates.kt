package com.focuswall.app.ui.schedule

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.annotation.StringRes
import com.focuswall.app.R
import com.focuswall.app.data.InstalledApp
import com.focuswall.app.ui.common.locale
import com.focuswall.engine.BlockTargets
import com.focuswall.engine.Blocking
import com.focuswall.engine.Condition
import com.focuswall.engine.Interval
import com.focuswall.engine.ListMode
import com.focuswall.engine.Period
import java.time.DayOfWeek
import java.time.temporal.WeekFields

enum class AppGroup(@StringRes val label: Int, val category: Int) {
    SOCIAL(R.string.group_social, ApplicationInfo.CATEGORY_SOCIAL),
    GAMES(R.string.group_games, ApplicationInfo.CATEGORY_GAME),
    VIDEO(R.string.group_video, ApplicationInfo.CATEGORY_VIDEO),
    ;

    /** Relies on the category each app declares, so apps without one have to be chosen by hand. */
    fun members(context: Context, apps: List<InstalledApp>): Set<String> = apps.filter {
        runCatching { context.packageManager.getApplicationInfo(it.pkg, 0).category }.getOrDefault(-1) == category
    }.map { it.pkg }.toSet()
}

class Template(
    val key: String,
    val icon: String,
    @StringRes val title: Int,
    @StringRes val description: Int,
    val groups: List<AppGroup> = emptyList(),
    val build: (Context) -> Blocking,
)

object Templates {
    private val everyDay = (1..7).toSet()
    private val social = listOf(AppGroup.SOCIAL, AppGroup.VIDEO)
    private val all3 = AppGroup.entries.toList()

    /** Sunday to Thursday where the week starts on Saturday or Sunday in Arabic-speaking regions, else Monday to Friday. */
    private fun workDays(context: Context): Set<Int> {
        val first = WeekFields.of(context.locale).firstDayOfWeek
        val sundayWeek = first == DayOfWeek.SATURDAY || (context.locale.language == "ar" && first == DayOfWeek.SUNDAY)
        return if (sundayWeek) setOf(7, 1, 2, 3, 4) else setOf(1, 2, 3, 4, 5)
    }

    private fun time(days: Set<Int>, from: Int, to: Int) = Condition.Time(days, listOf(Interval(from, to)))

    val all = listOf(
        Template("blank", "shield", R.string.template_blank, R.string.template_blank_hint) { Blocking(name = "") },
        Template("days", "shield", R.string.template_days, R.string.template_days_hint) {
            Blocking(name = it.getString(R.string.template_days), conditions = listOf(Condition.Time(workDays(it), listOf(Condition.Time.WHOLE_DAY))))
        },
        Template("work", "work", R.string.template_work, R.string.template_work_hint, all3) {
            Blocking(name = it.getString(R.string.template_work), icon = "work", conditions = listOf(time(workDays(it), 9 * 60, 17 * 60)))
        },
        Template("study", "school", R.string.template_study, R.string.template_study_hint) {
            Blocking(
                name = it.getString(R.string.template_study), icon = "school", targets = BlockTargets(mode = ListMode.ALLOWLIST),
                conditions = listOf(time(everyDay, 17 * 60, 20 * 60)), blockNotifications = true,
            )
        },
        Template("sleep", "sleep", R.string.template_sleep, R.string.template_sleep_hint, all3) {
            Blocking(
                name = it.getString(R.string.template_sleep), icon = "sleep",
                conditions = listOf(time(everyDay, 22 * 60 + 30, 6 * 60 + 30)), blockNotifications = true,
            )
        },
        Template("limit", "limit", R.string.template_limit, R.string.template_limit_hint, social) {
            Blocking(name = it.getString(R.string.template_limit), icon = "limit", conditions = listOf(Condition.Usage(30, Period.DAILY)))
        },
        Template("count", "count", R.string.template_count, R.string.template_count_hint, listOf(AppGroup.SOCIAL)) {
            Blocking(name = it.getString(R.string.template_count), icon = "count", conditions = listOf(Condition.Launches(10, Period.DAILY)))
        },
        Template("games", "games", R.string.template_games, R.string.template_games_hint, listOf(AppGroup.GAMES)) {
            Blocking(
                name = it.getString(R.string.template_games), icon = "games",
                targets = BlockTargets(blockPurchases = true), conditions = listOf(Condition.Usage(15, Period.HOURLY)),
            )
        },
        Template("adult", "shield", R.string.template_adult, R.string.template_adult_hint) {
            Blocking(name = it.getString(R.string.template_adult), targets = BlockTargets(blockAdult = true, blockUnsupportedBrowsers = true))
        },
    )

    fun find(key: String): Template? = all.firstOrNull { it.key == key }
}
