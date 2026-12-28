package com.focuswall.app.ui.more

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import com.focuswall.app.R
import com.focuswall.app.core.Permissions
import com.focuswall.app.core.Rules
import com.focuswall.engine.Condition

/** Everything the app may need from the system, with the reason shown before it is requested. */
enum class Health(@StringRes val title: Int, @StringRes val why: Int, val required: Boolean, val restricted: Boolean = false) {
    ACCESSIBILITY(R.string.perm_accessibility, R.string.perm_accessibility_why, required = true, restricted = true),
    USAGE(R.string.perm_usage, R.string.perm_usage_why, required = true),
    BATTERY(R.string.perm_battery, R.string.perm_battery_why, required = true),
    NOTIFICATIONS_POST(R.string.perm_post, R.string.perm_post_why, required = false),
    NOTIFICATION_ACCESS(R.string.perm_listener, R.string.perm_listener_why, required = false, restricted = true),
    OVERLAY(R.string.perm_overlay, R.string.perm_overlay_why, required = false),
    LOCATION(R.string.perm_location, R.string.perm_location_why, required = false),
    ;

    fun granted(c: Context): Boolean = when (this) {
        ACCESSIBILITY -> Permissions.accessibility(c)
        USAGE -> Permissions.usageAccess(c)
        BATTERY -> Permissions.batteryUnrestricted(c)
        NOTIFICATIONS_POST -> Permissions.postNotifications(c)
        NOTIFICATION_ACCESS -> Permissions.notificationAccess(c)
        OVERLAY -> Permissions.overlay(c)
        LOCATION -> Permissions.backgroundLocation(c)
    }

    fun open(c: Context) {
        val self = Uri.parse("package:${c.packageName}")
        val options = when (this) {
            ACCESSIBILITY -> listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            USAGE -> listOf(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, self), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            BATTERY -> listOf(
                @Suppress("BatteryLife") Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, self),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            )
            NOTIFICATIONS_POST -> listOf(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))
            NOTIFICATION_ACCESS -> listOf(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            OVERLAY -> listOf(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, self), Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            LOCATION -> listOf(appInfo(c))
        }
        launchFirst(c, options + appInfo(c))
    }

    companion object {
        fun appInfo(c: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}"))

        fun launchFirst(c: Context, intents: List<Intent>): Boolean = intents.any {
            try {
                c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }

        /** What is missing for the current rules to work as configured. */
        fun missing(c: Context, rules: Rules): List<Health> {
            val active = rules.schedules.filter { it.enabled }
            val needed = buildSet {
                addAll(entries.filter { it.required })
                if (rules.quick.blockNotifications || active.any { it.blockNotifications }) add(NOTIFICATION_ACCESS)
                if (active.any { s -> s.conditions.any { it is Condition.Location || it is Condition.Wifi } }) add(LOCATION)
            }
            return entries.filter { it in needed && !it.granted(c) }
        }

        val postPermission: String? = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.POST_NOTIFICATIONS else null
    }
}

/** Steps for phones whose makers stop background apps on their own. */
enum class Vendor(val names: List<String>, @StringRes val title: Int, @StringRes val steps: Int, val screens: List<Pair<String, String>>) {
    SAMSUNG(
        listOf("samsung"), R.string.vendor_samsung, R.string.vendor_samsung_steps,
        listOf("com.samsung.android.lool" to "com.samsung.android.sm.battery.ui.BatteryActivity"),
    ),
    XIAOMI(
        listOf("xiaomi", "redmi", "poco"), R.string.vendor_xiaomi, R.string.vendor_xiaomi_steps,
        listOf("com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity"),
    ),
    OPPO(
        listOf("oppo", "oneplus"), R.string.vendor_oppo, R.string.vendor_oppo_steps,
        listOf(
            "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
            "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
        ),
    ),
    VIVO(
        listOf("vivo", "iqoo"), R.string.vendor_vivo, R.string.vendor_vivo_steps,
        listOf(
            "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
            "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
        ),
    ),
    REALME(
        listOf("realme"), R.string.vendor_realme, R.string.vendor_realme_steps,
        listOf("com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity"),
    ),
    HUAWEI(
        listOf("huawei", "honor"), R.string.vendor_huawei, R.string.vendor_huawei_steps,
        listOf(
            "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
            "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
        ),
    ),
    ;

    fun open(c: Context) = Health.launchFirst(
        c, screens.map { (pkg, cls) -> Intent().setComponent(ComponentName(pkg, cls)) } + Health.appInfo(c),
    )

    companion object {
        fun current(): Vendor? {
            val maker = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase()
            // Realme phones may also name OPPO as the maker, so check the more specific entries first.
            return listOf(REALME, SAMSUNG, XIAOMI, OPPO, VIVO, HUAWEI).firstOrNull { v -> v.names.any { it in maker } }
        }
    }
}
