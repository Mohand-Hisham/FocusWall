package com.focuswall.app.service

import android.accessibilityservice.AccessibilityService
import android.content.res.Resources
import android.graphics.Rect
import android.os.Handler
import android.os.LocaleList
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.focuswall.app.R
import com.focuswall.app.core.Blocker
import com.focuswall.app.core.ScreenController
import com.focuswall.engine.BrowserRules
import com.focuswall.engine.ParsedUrl
import com.focuswall.engine.ScreenInfo
import com.focuswall.engine.ScreenRules
import com.focuswall.engine.Urls
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Sees which app is in front and, in supported browsers, what the address bar shows. Everything read here is used
 * for one decision and then dropped; only app names, website hosts and durations are ever saved.
 */
@AndroidEntryPoint
class WallAccessibilityService : AccessibilityService(), ScreenController {
    @Inject lateinit var blocker: Blocker
    private val handler = Handler(Looper.getMainLooper())
    private var front: String? = null
    private var scanQueued = false
    private var browserQueued = false
    private var labels: Pair<LocaleList, Set<String>>? = null

    private val scan = Runnable {
        scanQueued = false
        reportFront(null)
    }
    private val readBrowser = object : Runnable {
        override fun run() {
            browserQueued = false
            val pkg = front ?: return
            if (BrowserRules.forPackage(pkg) == null) return
            reportAddress(pkg)
            // Some browsers send no event when the address changes, so look again while one is in front.
            handler.removeCallbacks(this)
            handler.postDelayed(this, 2000)
        }
    }

    override fun onServiceConnected() {
        blocker.controller = this
        reportFront(null)
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        release()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }

    private fun release() {
        handler.removeCallbacksAndMessages(null)
        if (blocker.controller === this) blocker.controller = null
    }

    override fun onInterrupt() = Unit

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString()
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val cls = event.className?.toString()
                if (pkg != null && cls != null && guardSystemScreens(pkg, cls)) return
                reportFront(if (cls != null) pkg to cls else null)
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> if (!scanQueued) {
                scanQueued = true
                handler.postDelayed(scan, 150)
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> when {
                pkg == null -> Unit
                pkg == front && BrowserRules.forPackage(pkg) != null -> queueBrowser()
                pkg in ScreenRules.settingsPackages -> guardSystemScreens(pkg, "")
            }
        }
    }

    private fun queueBrowser() {
        if (browserQueued) return
        browserQueued = true
        handler.removeCallbacks(readBrowser)
        handler.postDelayed(readBrowser, 250)
    }

    private fun reportFront(event: Pair<String?, String>?) {
        val apps = runCatching { windows }.getOrDefault(emptyList())
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }
        val names = apps.mapNotNull { w -> w.root?.packageName?.toString()?.let { w to it } }
        val active = (names.firstOrNull { it.first.isActive || it.first.isFocused } ?: names.firstOrNull())?.second
            ?: event?.first ?: return
        front = active
        blocker.onScreen(active, event?.takeIf { it.first == active }?.second, names.map { it.second }.distinct())
        if (BrowserRules.forPackage(active) != null) queueBrowser()
    }

    // ---- Browser address ----

    private fun rootOf(pkg: String): AccessibilityNodeInfo? {
        rootInActiveWindow?.takeIf { it.packageName?.toString() == pkg }?.let { return it }
        return runCatching { windows }.getOrDefault(emptyList())
            .firstNotNullOfOrNull { w -> w.root?.takeIf { it.packageName?.toString() == pkg } }
    }

    private fun reportAddress(pkg: String) {
        val root = rootOf(pkg) ?: return
        val names = BrowserRules.resourceNames(pkg)
        for (name in names) {
            if (!name.contains(":id/")) continue
            val node = root.findAccessibilityNodeInfosByViewId(name)?.firstOrNull { it.isVisibleToUser } ?: continue
            return use(pkg, node)
        }
        val found = searchToolbar(root, names.toSet()) ?: return
        use(pkg, found)
    }

    private fun use(pkg: String, node: AccessibilityNodeInfo) {
        // While someone is typing, the text is not where the browser is.
        if (node.isFocused && node.isEditable) return
        blocker.onUrl(pkg, address(node))
    }

    private fun address(node: AccessibilityNodeInfo): ParsedUrl? {
        Urls.parse(node.text?.toString())?.let { return it }
        // Some toolbars put "example.com. Search or enter address" into the description.
        val description = node.contentDescription?.toString() ?: return null
        return Urls.parse(description.substringBefore(' ').trimEnd('.', ',', '،'))
    }

    /** Finds the address in toolbars without usable view ids. Never looks inside the web page. */
    private fun searchToolbar(root: AccessibilityNodeInfo, ids: Set<String>): AccessibilityNodeInfo? {
        val window = Rect().also(root::getBoundsInScreen)
        val queue = ArrayDeque(listOf(root))
        var guess: AccessibilityNodeInfo? = null
        var visited = 0
        val bounds = Rect()
        while (queue.isNotEmpty() && visited++ < 250) {
            val node = queue.removeFirst()
            if (node.className?.toString() in BrowserRules.pageContentClasses) continue
            if (node.isVisibleToUser) {
                if (node.viewIdResourceName in ids) return node
                if (guess == null && Urls.parse(node.text?.toString()) != null) {
                    node.getBoundsInScreen(bounds)
                    val nearTop = bounds.centerY() < window.top + window.height() * 0.2
                    val nearBottom = bounds.centerY() > window.bottom - window.height() * 0.2
                    if (nearTop || nearBottom) guess = node
                }
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return guess
    }

    // ---- Strict Mode on system screens ----

    /** Returns true when the screen was closed. */
    private fun guardSystemScreens(pkg: String, className: String): Boolean {
        val settings = pkg in ScreenRules.settingsPackages || pkg in ScreenRules.installerPackages
        val home = pkg == "com.android.systemui" || pkg == blocker.launcher || "launcher" in pkg
        if (!settings && !home) return false
        val options = blocker.strictOptions() ?: return false
        if (settings && (options.preventUninstall || options.blockSettings)) {
            val screen = describe(pkg, className) ?: return false
            if (ScreenRules.isOwnAppControl(screen, getString(R.string.app_name), controlLabels())) {
                blocker.presentStrictSettings(pkg)
                return true
            }
        }
        if (home && options.blockRecents) {
            val screen = describe(pkg, className) ?: ScreenInfo(pkg, className)
            if (ScreenRules.isRecents(screen, blocker.launcher)) {
                goHome()
                return true
            }
        }
        return false
    }

    /** The Settings app's own button labels, in the language of the phone rather than of this app. */
    private fun controlLabels(): Set<String> {
        val system = Resources.getSystem().configuration
        labels?.takeIf { it.first == system.locales }?.let { return it.second }
        val found = runCatching {
            val settings = createPackageContext(SETTINGS, 0).createConfigurationContext(system)
            ScreenRules.controlLabelResources.mapNotNull { name ->
                settings.resources.getIdentifier(name, "string", SETTINGS).takeIf { it != 0 }?.let(settings::getString)
            }.toSet()
        }.getOrDefault(emptySet())
        labels = system.locales to found
        return found
    }

    private fun describe(pkg: String, className: String): ScreenInfo? {
        val root = rootOf(pkg) ?: return null
        val texts = ArrayList<String>()
        val ids = HashSet<String>()
        val queue = ArrayDeque(listOf(root))
        var visited = 0
        while (queue.isNotEmpty() && visited++ < 200) {
            val node = queue.removeFirst()
            if (node.isVisibleToUser) {
                node.text?.let { texts += it.toString() }
                node.contentDescription?.let { texts += it.toString() }
                node.viewIdResourceName?.let(ids::add)
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return ScreenInfo(pkg, className, texts, ids)
    }

    // ---- ScreenController ----

    override fun goHome() {
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    override fun foregroundPackage(): String? = rootInActiveWindow?.packageName?.toString()

    override fun rescan() {
        handler.postDelayed(scan, 300)
    }

    private companion object {
        const val SETTINGS = "com.android.settings"
    }
}
