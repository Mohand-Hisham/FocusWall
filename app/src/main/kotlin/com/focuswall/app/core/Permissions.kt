package com.focuswall.app.core

import android.Manifest
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.focuswall.app.service.AdminReceiver
import com.focuswall.app.service.WallAccessibilityService

object Permissions {
    private fun granted(c: Context, permission: String) =
        ContextCompat.checkSelfPermission(c, permission) == PackageManager.PERMISSION_GRANTED

    fun accessibility(c: Context): Boolean {
        val own = ComponentName(c, WallAccessibilityService::class.java)
        return Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it) == own }
    }

    fun usageAccess(c: Context): Boolean {
        val ops = c.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        return if (mode == AppOpsManager.MODE_DEFAULT) granted(c, Manifest.permission.PACKAGE_USAGE_STATS) else mode == AppOpsManager.MODE_ALLOWED
    }

    fun notificationAccess(c: Context): Boolean = c.packageName in NotificationManagerCompat.getEnabledListenerPackages(c)

    fun overlay(c: Context): Boolean = Settings.canDrawOverlays(c)

    fun postNotifications(c: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || granted(c, Manifest.permission.POST_NOTIFICATIONS)

    fun fineLocation(c: Context): Boolean = granted(c, Manifest.permission.ACCESS_FINE_LOCATION)

    fun backgroundLocation(c: Context): Boolean =
        fineLocation(c) && (Build.VERSION.SDK_INT < 29 || granted(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION))

    fun batteryUnrestricted(c: Context): Boolean =
        c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

    fun deviceAdmin(c: Context): Boolean =
        c.getSystemService(DevicePolicyManager::class.java).isAdminActive(AdminReceiver.component(c))
}
