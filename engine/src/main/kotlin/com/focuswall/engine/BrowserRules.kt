package com.focuswall.engine

/**
 * All browser detection rules live in this file.
 *
 * [addressBarIds] are view ids without the package prefix, tried in order. When a browser update renames its
 * address bar, add the new id here. If no id matches, the app falls back to looking for address-like text in
 * the browser's own toolbar.
 */
data class BrowserRule(val packages: List<String>, val addressBarIds: List<String>)

object BrowserRules {
    private val chromium = listOf("url_bar", "location_bar_edit_text", "title_url", "omnibox_text")

    val rules: List<BrowserRule> = listOf(
        BrowserRule(listOf("com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary"), chromium),
        BrowserRule(
            listOf("com.brave.browser", "com.brave.browser_beta", "com.brave.browser_nightly", "com.vivaldi.browser",
                "org.bromite.bromite", "org.cromite.cromite", "com.kiwibrowser.browser", "org.chromium.chrome",
                "app.vanadium.browser", "com.ecosia.android"),
            chromium,
        ),
        BrowserRule(
            listOf("com.microsoft.emmx", "com.microsoft.emmx.beta", "com.microsoft.emmx.dev", "com.microsoft.emmx.canary"),
            chromium + "edge_url_bar",
        ),
        BrowserRule(
            listOf("com.sec.android.app.sbrowser", "com.sec.android.app.sbrowser.beta"),
            listOf("location_bar_edit_text", "custom_tab_toolbar_url_bar_text", "url_bar"),
        ),
        BrowserRule(
            listOf("org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.fennec_fdroid",
                "org.mozilla.focus", "org.mozilla.klar", "org.ironfoxoss.ironfox", "org.torproject.torbrowser"),
            listOf("mozac_browser_toolbar_url_view", "ADDRESSBAR_URL", "ADDRESSBAR_URL_BOX", "url_bar_title",
                "mozac_browser_toolbar_origin_view"),
        ),
        BrowserRule(
            listOf("com.opera.browser", "com.opera.browser.beta", "com.opera.gx"),
            listOf("url_field", "url_bar", "address_bar"),
        ),
        BrowserRule(listOf("com.opera.mini.native", "com.opera.mini.native.beta"), listOf("url_field", "url_bar")),
        BrowserRule(
            listOf("com.duckduckgo.mobile.android"),
            listOf("omnibarTextInput", "customTabDomain", "customTabDomainOnly"),
        ),
        BrowserRule(
            listOf("com.mi.globalbrowser", "com.android.browser"),
            listOf("url", "url_bar", "address_bar_text", "title"),
        ),
        BrowserRule(listOf("com.huawei.browser"), listOf("url_bar", "tv_url", "url_text")),
        BrowserRule(
            listOf("com.heytap.browser", "com.coloros.browser", "com.nearme.browser"),
            listOf("url_bar", "address_bar", "title"),
        ),
        BrowserRule(listOf("com.vivo.browser"), listOf("url_bar", "address_bar", "tv_title")),
        BrowserRule(listOf("com.yandex.browser", "com.yandex.browser.lite"), listOf("bro_omnibar_address_title_text", "bro_omnibox_collapsed_title")),
    )

    private val byPackage: Map<String, BrowserRule> = rules.flatMap { r -> r.packages.map { it to r } }.toMap()

    val supportedPackages: Set<String> = byPackage.keys

    fun forPackage(pkg: String): BrowserRule? = byPackage[pkg]

    /** Full resource names to look up. Compose toolbars expose a bare test tag, so that form is tried too. */
    fun resourceNames(pkg: String): List<String> =
        byPackage[pkg]?.addressBarIds.orEmpty().flatMap { listOf("$pkg:id/$it", it) }

    /** Class names that contain web page content; the fallback search never descends into them. */
    val pageContentClasses = setOf("android.webkit.WebView")
}
