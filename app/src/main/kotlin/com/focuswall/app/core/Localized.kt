package com.focuswall.app.core

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate

/** Text outside activities follows the language chosen in the app, also before Android 13. */
fun Context.localized(): Context {
    val locale = AppCompatDelegate.getApplicationLocales()[0] ?: return this
    return createConfigurationContext(Configuration(resources.configuration).apply { setLocale(locale) })
}
