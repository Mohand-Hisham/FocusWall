package com.focuswall.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.focuswall.app.R
import com.focuswall.app.ui.home.HomeScreen
import com.focuswall.app.ui.home.QuickBlockScreen
import com.focuswall.app.ui.more.ApproverScreen
import com.focuswall.app.ui.more.HealthScreen
import com.focuswall.app.ui.more.LessonScreen
import com.focuswall.app.ui.more.LessonsScreen
import com.focuswall.app.ui.more.MoreScreen
import com.focuswall.app.ui.more.SettingsScreen
import com.focuswall.app.ui.onboarding.OnboardingScreen
import com.focuswall.app.ui.schedule.ScheduleScreen
import com.focuswall.app.ui.stats.StatsScreen
import com.focuswall.app.ui.strict.StrictScreen
import kotlinx.coroutines.flow.MutableStateFlow

object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val STATS = "stats"
    const val STRICT = "strict"
    const val MORE = "more"
    const val QUICK = "quick"
    const val HEALTH = "health"
    const val LESSONS = "lessons"
    const val SETTINGS = "settings"
    const val APPROVER = "approver"
    fun schedule(id: Long = 0, template: String = "") = "schedule/$id?template=$template"
    fun lesson(index: Int) = "lesson/$index"
}

private data class Tab(val route: String, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, R.string.tab_block, Icons.Rounded.Shield),
    Tab(Routes.STATS, R.string.tab_stats, Icons.Rounded.BarChart),
    Tab(Routes.STRICT, R.string.tab_strict, Icons.Rounded.Lock),
    Tab(Routes.MORE, R.string.tab_more, Icons.Rounded.MoreHoriz),
)

@Composable
fun AppNavigation(onboardingDone: Boolean, requestedRoute: MutableStateFlow<String?>) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val back: () -> Unit = { nav.popBackStack() }
    fun openTab(target: String) = nav.navigate(target) {
        popUpTo(Routes.HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    LaunchedEffect(onboardingDone) {
        requestedRoute.collect { target ->
            if (target == null || !onboardingDone) return@collect
            requestedRoute.value = null
            if (tabs.any { it.route == target }) openTab(target) else nav.navigate(target) { launchSingleTop = true }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (tabs.any { it.route == route }) {
                NavigationBar {
                    for (tab in tabs) {
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = { openTab(tab.route) },
                            icon = { Icon(tab.icon, null) },
                            label = { Text(stringResource(tab.label)) },
                            colors = NavigationBarItemDefaults.colors(selectedTextColor = MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
            NavHost(nav, if (onboardingDone) Routes.HOME else Routes.ONBOARDING, Modifier.fillMaxSize()) {
                composable(Routes.ONBOARDING) {
                    OnboardingScreen {
                        nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
                        nav.navigate(Routes.HEALTH)
                    }
                }
                composable(Routes.HOME) { HomeScreen(nav::navigate) }
                composable(Routes.STATS) { StatsScreen(nav::navigate) }
                composable(Routes.STRICT) { StrictScreen(nav::navigate) }
                composable(Routes.MORE) { MoreScreen(nav::navigate) }
                composable(Routes.QUICK) { QuickBlockScreen(back) }
                composable(
                    "schedule/{id}?template={template}",
                    listOf(navArgument("id") { type = NavType.LongType }, navArgument("template") { defaultValue = "" }),
                ) { ScheduleScreen(back) }
                composable(Routes.HEALTH) { HealthScreen(back) }
                composable(Routes.LESSONS) { LessonsScreen(back, nav::navigate) }
                composable("lesson/{index}", listOf(navArgument("index") { type = NavType.IntType })) { e ->
                    LessonScreen(e.arguments!!.getInt("index"), back)
                }
                composable(Routes.SETTINGS) { SettingsScreen(back, nav::navigate) }
                composable(Routes.APPROVER) { ApproverScreen(back) }
            }
        }
    }
}
