package com.focuswall.app.ui.more

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focuswall.app.R
import com.focuswall.app.core.Blocker
import com.focuswall.app.data.AppJson
import com.focuswall.app.data.AppSettings
import com.focuswall.app.data.Backup
import com.focuswall.app.data.Store
import com.focuswall.engine.ApprovalCodes
import com.focuswall.engine.Pairing
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Launcher icons. Each is an activity-alias in the manifest; exactly one is enabled. */
enum class LauncherIcon(val alias: String, @StringRes val label: Int, @DrawableRes val preview: Int) {
    WALL("IconWall", R.string.icon_wall, R.mipmap.ic_launcher),
    NIGHT("IconNight", R.string.icon_night, R.mipmap.ic_launcher_night),
    SAND("IconSand", R.string.icon_sand, R.mipmap.ic_launcher_sand),
    GATE("IconGate", R.string.icon_gate, R.mipmap.ic_launcher_gate),
    ;

    fun component(c: Context) = ComponentName(c.packageName, "com.focuswall.app.$alias")
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val blocker: Blocker,
    private val store: Store,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val settings = blocker.rules.map { it?.settings }.stateIn(viewModelScope, SharingStarted.Eagerly, blocker.rules.value?.settings)
    val strictActive = blocker.rules.map { it?.strict != null }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val approvals = store.approvals.flow.map { it.orEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val serviceStalled: Boolean get() = blocker.serviceStalled

    fun edit(onResult: (Boolean) -> Unit = {}, change: (AppSettings) -> AppSettings) {
        viewModelScope.launch { onResult(blocker.saveSettings(change)) }
    }

    fun finishOnboarding(onDone: () -> Unit) {
        viewModelScope.launch {
            blocker.saveSettings { it.copy(onboardingDone = true) }
            onDone()
        }
    }

    fun agreeToAccessibility() = edit { it.copy(accessibilityConsent = true) }
    fun finishLesson(index: Int) = edit { it.copy(finishedLessons = it.finishedLessons + index) }

    fun isLocked() = blocker.strictLocked()

    // ---- Icon ----

    fun currentIcon(): LauncherIcon = LauncherIcon.entries.firstOrNull {
        val state = context.packageManager.getComponentEnabledSetting(it.component(context))
        state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    } ?: LauncherIcon.WALL

    fun setIcon(icon: LauncherIcon) {
        val pm = context.packageManager
        // Enable the new one first, so the launcher never sees the app without an icon.
        for (i in LauncherIcon.entries.sortedByDescending { it == icon }) {
            pm.setComponentEnabledSetting(
                i.component(context),
                if (i == icon) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }

    // ---- Backup ----

    fun export(uri: Uri, withUsage: Boolean, onResult: (Int) -> Unit) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val text = AppJson.encodeToString(Backup.serializer(), blocker.createBackup(withUsage))
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                }.isSuccess
            }
            onResult(if (ok) R.string.backup_saved else R.string.backup_failed)
        }
    }

    fun import(uri: Uri, onResult: (Int) -> Unit) {
        viewModelScope.launch {
            val backup = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull()
                    ?.let(Backup::parse)
            }
            onResult(
                when {
                    backup == null -> R.string.restore_unreadable
                    blocker.restore(backup) -> R.string.restore_done
                    else -> R.string.locked_by_strict
                },
            )
        }
    }

    fun clearUsage(onResult: (Int) -> Unit) {
        viewModelScope.launch { onResult(if (blocker.clearUsage()) R.string.stats_cleared else R.string.locked_by_strict) }
    }

    // ---- Trusted person ----

    fun addApproval(text: String): Boolean {
        val pairing = Pairing.parse(text.trim())
            ?: text.trim().takeIf(Pairing::isValidSecret)?.let { Pairing(it.filterNot { c -> c.isWhitespace() || c == '-' }.uppercase(), "") }
            ?: return false
        viewModelScope.launch { store.approvals.update { list -> list.orEmpty().filter { it.secret != pairing.secret } + pairing } }
        return true
    }

    fun removeApproval(p: Pairing) {
        viewModelScope.launch { store.approvals.update { list -> list.orEmpty() - p } }
    }

    fun code(p: Pairing): String = ApprovalCodes.code(p.secret, ApprovalCodes.step(blocker.clock.now()))
    fun codeSecondsLeft(): Int = ((ApprovalCodes.STEP - blocker.clock.now() % ApprovalCodes.STEP) / 1000).toInt()
}
