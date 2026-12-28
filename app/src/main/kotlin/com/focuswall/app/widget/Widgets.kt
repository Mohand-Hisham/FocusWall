package com.focuswall.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.focuswall.app.R
import com.focuswall.app.core.Blocker
import com.focuswall.app.core.localized
import com.focuswall.app.ui.MainActivity
import com.focuswall.app.ui.Routes
import com.focuswall.app.ui.common.duration
import com.focuswall.app.ui.common.moment
import com.focuswall.app.ui.theme.DarkColors
import com.focuswall.app.ui.theme.LightColors
import com.focuswall.engine.QuickPhase
import com.focuswall.engine.UsageKind
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun blocker(): Blocker
}

private fun blocker(context: Context): Blocker =
    EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java).blocker()

object Widgets {
    suspend fun updateAll(context: Context) {
        runCatching {
            QuickBlockWidget().updateAll(context)
            StrictModeWidget().updateAll(context)
            UsageWidget().updateAll(context)
        }
    }
}

/** Title, one line of state and an optional button. The content is computed before it is shown. */
private class WidgetText(val title: String, val main: String, val sub: String?, val route: String)

@Composable
private fun Frame(context: Context, text: WidgetText, button: @Composable () -> Unit = {}) {
    GlanceTheme(ColorProviders(LightColors, DarkColors)) {
        Column(
            GlanceModifier.fillMaxSize().appWidgetBackground().background(GlanceTheme.colors.widgetBackground).cornerRadius(16.dp).padding(14.dp)
                .clickable(
                    actionStartActivity(
                        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, text.route)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    ),
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text.title, style = TextStyle(GlanceTheme.colors.onSurfaceVariant, 13.sp), maxLines = 1)
            Text(text.main, style = TextStyle(GlanceTheme.colors.onSurface, 20.sp, FontWeight.Bold), maxLines = 2)
            if (text.sub != null) Text(text.sub, style = TextStyle(GlanceTheme.colors.onSurfaceVariant, 13.sp), maxLines = 2)
            button()
        }
    }
}

class QuickBlockWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = context.localized()
        val b = blocker(context)
        val quick = b.ready().quick
        val now = b.clock.now()
        val phase = quick.phase(now)
        val until = when (phase) {
            is QuickPhase.Focus -> phase.until
            is QuickPhase.Break -> phase.until
            QuickPhase.Idle -> null
        }
        val state = c.getString(
            when (phase) {
                is QuickPhase.Focus -> R.string.widget_blocking
                is QuickPhase.Break -> R.string.widget_break
                QuickPhase.Idle -> R.string.widget_idle
            },
        )
        val text = WidgetText(
            c.getString(R.string.quick_block), state, until?.let { c.getString(R.string.widget_until, c.moment(it, now)) },
            if (quick.targets.isEmpty) Routes.QUICK else Routes.HOME,
        )
        val label = c.getString(if (phase == QuickPhase.Idle) R.string.start_blocking else R.string.stop)
        provideContent {
            Frame(context, text) {
                if (!quick.targets.isEmpty) {
                    Spacer(GlanceModifier.height(8.dp))
                    Button(label, actionRunCallback<ToggleQuickBlock>())
                }
            }
        }
    }
}

class ToggleQuickBlock : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val b = blocker(context)
        val idle = b.ready().quick.phase(b.clock.now()) == QuickPhase.Idle
        // While Strict Mode holds, stopping is refused and the widget simply stays as it is.
        if (idle) b.startQuick() else b.stopQuick()
        QuickBlockWidget().update(context, glanceId)
    }
}

class StrictModeWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = context.localized()
        val b = blocker(context)
        val session = b.ready().strict
        val now = b.clock.now()
        val end = session?.unlockedUntil ?: session?.timerEndsAt ?: session?.capAt
        val state = when {
            session == null -> R.string.widget_strict_off
            session.unlockedUntil != null -> R.string.widget_strict_unlocked
            b.strictLocked() -> R.string.widget_strict_on
            else -> R.string.widget_strict_waiting
        }
        val text = WidgetText(
            c.getString(R.string.strict_mode), c.getString(state), end?.let { c.getString(R.string.widget_until, c.moment(it, now)) }, Routes.STRICT,
        )
        provideContent { Frame(context, text) }
    }
}

class UsageWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = context.localized()
        val b = blocker(context)
        val apps = b.engineContext(b.ready()).usageToday
            .filter { it.kind == UsageKind.APP && it.item != b.launcher && it.item != context.packageName }
        val top = apps.maxByOrNull { it.millis }?.takeIf { it.millis > 0 }
        val label = top?.let { t -> runCatching { context.packageManager.let { it.getApplicationInfo(t.item, 0).loadLabel(it).toString() } }.getOrDefault(t.item) }
        val text = WidgetText(
            c.getString(R.string.widget_today), c.duration(apps.sumOf { it.millis }),
            top?.let { c.getString(R.string.widget_top, label, c.duration(it.millis)) }, Routes.STATS,
        )
        provideContent { Frame(context, text) }
    }
}

class QuickBlockWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = QuickBlockWidget()
}

class StrictModeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = StrictModeWidget()
}

class UsageWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = UsageWidget()
}
