package com.focuswall.engine

/** What is known about the window in front. Used for one decision and never stored. */
data class ScreenInfo(
    val pkg: String,
    val className: String,
    val texts: List<String> = emptyList(),
    val viewIds: Set<String> = emptySet(),
)

/** Recognises system screens that matter to blocking: purchases, recent apps, and this app's own system pages. */
object ScreenRules {
    val settingsPackages = setOf(
        "com.android.settings",
        "com.android.settings.intelligence",
        "com.google.android.settings.intelligence",
        "com.samsung.android.settings",
        "com.samsung.accessibility",
        "com.samsung.android.lool",
        "com.samsung.android.sm",
        "com.miui.securitycenter",
        "com.miui.securitycore",
        "com.coloros.safecenter",
        "com.coloros.phonemanager",
        "com.oplus.safecenter",
        "com.oplus.battery",
        "com.oppo.safe",
        "com.realme.securitycheck",
        "com.iqoo.secure",
        "com.vivo.permissionmanager",
        "com.vivo.abe",
        "com.huawei.systemmanager",
        "com.hihonor.systemmanager",
        "com.transsion.phonemaster",
    )

    /** These show the uninstall and update dialogs. */
    val installerPackages = setOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.miui.global.packageinstaller",
    )

    private val sensitiveClassHints = listOf(
        "installedappdetails", "appinfo", "applicationdetail", "appdetails", "deviceadmin", "accessibilitydetails",
        "toggleaccessibility", "applicationsdetails", "usageaccessdetails", "notificationaccessdetails",
    )

    private val sensitiveIds = setOf(
        "force_stop_button", "uninstall_button", "right_button", "left_button", "button1", "button2", "button3",
        "entity_header", "entity_header_title", "admin_name", "action_button", "main_switch_bar", "switch_bar",
        "switch_widget", "am_detail_label", "app_detail", "forcestop", "uninstall",
    )

    /**
     * True for a system page that can stop, uninstall or switch off this app. A plain app list also shows the
     * app's name, so the name alone is not enough. Newer Android versions draw app info without view ids and under
     * a general class name; there the page is known by its buttons, with [controls] as the phone's own labels.
     */
    fun isOwnAppControl(screen: ScreenInfo, appLabel: String, controls: Set<String> = emptySet()): Boolean {
        if (screen.texts.none { it.contains(appLabel, ignoreCase = true) }) return false
        val cls = screen.className.lowercase()
        if (screen.pkg in installerPackages) {
            // Updating the app must stay possible, so only the uninstall flow counts.
            return "uninstall" in cls || screen.texts.any { t -> uninstallWords.any { t.contains(it, ignoreCase = true) } }
        }
        if (screen.pkg !in settingsPackages) return false
        if (sensitiveClassHints.any { it in cls }) return true
        if (screen.viewIds.any { it.substringAfterLast('/') in sensitiveIds }) return true
        return screen.texts.any { t -> (controls + controlWords).any { t.trim().equals(it, ignoreCase = true) } }
    }

    /** String resources of the Settings app that label the buttons on an app info page. */
    val controlLabelResources = listOf("force_stop", "uninstall_text")
    private val controlWords = setOf("Force stop", "Uninstall", "فرض الإيقاف", "إيقاف إجباري", "إلغاء التثبيت")

    private val uninstallWords = listOf("uninstall", "إلغاء التثبيت", "إلغاء تثبيت", "إزالة التطبيق")

    /** The Play Store, Galaxy Store and similar purchase sheets, identified by their activity names. */
    fun isPurchaseScreen(pkg: String, className: String): Boolean {
        val cls = className.lowercase()
        return when (pkg) {
            "com.android.vending" -> ".billing." in cls || "acquire" in cls || "purchase" in cls
            "com.sec.android.app.samsungapps", "com.sec.android.iap", "com.samsung.android.iap" ->
                ".iap." in cls || "payment" in cls || "billing" in cls
            "com.huawei.hwid", "com.huawei.hms", "com.huawei.appmarket" -> ".iap." in cls || "pay" in cls
            else -> false
        }
    }

    private val recentsIds = setOf("overview_panel", "recents_view", "recents_container", "recent_apps_view", "overview_actions_view")

    fun isRecents(screen: ScreenInfo, launcher: String?): Boolean {
        val cls = screen.className.lowercase()
        val candidate = screen.pkg == "com.android.systemui" || screen.pkg == launcher ||
            "launcher" in screen.pkg || "quickstep" in cls
        if (!candidate) return false
        return "recents" in cls || "recentapps" in cls || screen.viewIds.any { it.substringAfterLast('/') in recentsIds }
    }
}
