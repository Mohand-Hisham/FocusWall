package com.focuswall.app.data

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import com.focuswall.engine.ScreenRules
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class InstalledApp(val pkg: String, val label: String, val system: Boolean)

/** Facts about installed packages that blocking decisions depend on. */
data class PackageFacts(
    val protectedApps: Set<String> = emptySet(),
    val essentialApps: Set<String> = emptySet(),
    val browsers: Set<String> = emptySet(),
    val installTimes: Map<String, Long> = emptyMap(),
    val launcher: String? = null,
)

@Singleton
class InstalledApps @Inject constructor(@ApplicationContext private val context: Context) {
    private val pm: PackageManager get() = context.packageManager

    /** Apps a person can open, sorted by name. */
    suspend fun launchable(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val hidden = facts().protectedApps
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName !in hidden }
            .map {
                val info = it.applicationInfo
                InstalledApp(it.packageName, info.loadLabel(pm).toString(), info.flags and ApplicationInfo.FLAG_SYSTEM != 0)
            }
            .sortedBy { it.label.lowercase() }
    }

    fun label(pkg: String): String =
        runCatching { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() }.getOrDefault(pkg)

    suspend fun facts(): PackageFacts = withContext(Dispatchers.IO) {
        val launcher = resolve(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
            ?.takeIf { it != "com.android.settings" && it != "android" }
        val telecom = context.getSystemService(TelecomManager::class.java)
        val keyboards = context.getSystemService(InputMethodManager::class.java)
            ?.let { runCatching { it.enabledInputMethodList.map { m -> m.packageName } }.getOrNull() }.orEmpty()
        val protectedApps = buildSet {
            add(context.packageName)
            addAll(ALWAYS_PROTECTED)
            addAll(ScreenRules.installerPackages)
            launcher?.let(::add)
            addAll(keyboards)
            telecom?.defaultDialerPackage?.let(::add)
            resolve(Intent(Intent.ACTION_DIAL))?.takeIf { it != "android" }?.let(::add)
            if (Build.VERSION.SDK_INT >= 29) {
                telecom?.systemDialerPackage?.let(::add)
                resolve(Intent("android.telephony.action.EMERGENCY_ASSISTANCE"))?.let(::add)
            }
        }
        val essential = buildSet {
            addAll(ScreenRules.settingsPackages)
            addAll(ESSENTIAL)
            // An alarm must be able to ring and be dismissed.
            resolve(Intent(AlarmClock.ACTION_SHOW_ALARMS))?.let(::add)
        }
        // No app claims this address in particular, so whatever answers opens every website.
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://any-website.invalid")).addCategory(Intent.CATEGORY_BROWSABLE)
        val browsers = pm.queryIntentActivities(web, PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }.toSet()
        val times = pm.getInstalledPackages(0)
            .filter { (it.applicationInfo?.flags ?: 0) and ApplicationInfo.FLAG_SYSTEM == 0 }
            .associate { it.packageName to it.firstInstallTime }
        PackageFacts(protectedApps, essential, browsers, times, launcher)
    }

    private fun resolve(intent: Intent): String? =
        pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName

    private companion object {
        val ALWAYS_PROTECTED = setOf(
            "com.android.systemui", "com.android.phone", "com.android.server.telecom", "com.android.incallui",
            "com.samsung.android.incallui", "com.google.android.dialer", "com.samsung.android.dialer",
            "com.android.emergency", "com.google.android.apps.safetyhub", "com.android.cellbroadcastreceiver",
            "com.google.android.cellbroadcastreceiver", "com.android.cellbroadcastreceiver.module",
            "com.google.android.permissioncontroller", "com.android.permissioncontroller",
        )
        val ESSENTIAL = setOf(
            "android", "com.google.android.gms", "com.android.documentsui", "com.google.android.documentsui",
            "com.android.intentresolver", "com.android.credentialmanager",
        )
    }
}
