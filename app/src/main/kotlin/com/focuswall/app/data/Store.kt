package com.focuswall.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.focuswall.engine.ClockAnchor
import com.focuswall.engine.Pairing
import com.focuswall.engine.QuickBlock
import com.focuswall.engine.StrictConfig
import com.focuswall.engine.StrictSession
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

val AppJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Serializable
enum class ThemeChoice { SYSTEM, LIGHT, DARK }

@Serializable
data class AppSettings(
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    val dayStartHour: Int = 0,
    /** Off in this release: every Strict Mode session then ends after 30 minutes at the latest. */
    val longStrictSessions: Boolean = false,
    val onboardingDone: Boolean = false,
    val accessibilityConsent: Boolean = false,
    val finishedLessons: Set<Int> = emptySet(),
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "focuswall",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

@Singleton
class Store @Inject constructor(@ApplicationContext context: Context) {
    private val data = context.dataStore

    /** One JSON document per key. An unreadable value counts as missing. */
    inner class Entry<T>(name: String, private val serializer: KSerializer<T>) {
        private val key = stringPreferencesKey(name)
        val flow: Flow<T?> = data.data.map { p -> decode(p[key]) }.distinctUntilChanged()

        private fun decode(text: String?): T? =
            text?.let { runCatching { AppJson.decodeFromString(serializer, it) }.getOrNull() }

        suspend fun get(): T? = flow.first()

        suspend fun set(value: T?) {
            data.edit { if (value == null) it.remove(key) else it[key] = AppJson.encodeToString(serializer, value) }
        }

        suspend fun update(change: (T?) -> T?) {
            data.edit { p ->
                val next = change(decode(p[key]))
                if (next == null) p.remove(key) else p[key] = AppJson.encodeToString(serializer, next)
            }
        }
    }

    val settings = Entry("settings", AppSettings.serializer())
    val quick = Entry("quick", QuickBlock.serializer())
    val strict = Entry("strict", StrictSession.serializer())
    /** Last Strict Mode setup without its secrets, to prefill the next one. */
    val strictDraft = Entry("strict_draft", StrictConfig.serializer())
    val clock = Entry("clock", ClockAnchor.serializer())
    /** The trusted person's confirmed pairing, so the next session needs no new QR code. */
    val approver = Entry("approver", Pairing.serializer())
    /** People for whom this phone produces approval codes. */
    val approvals = Entry("approvals", ListSerializer(Pairing.serializer()))
}
