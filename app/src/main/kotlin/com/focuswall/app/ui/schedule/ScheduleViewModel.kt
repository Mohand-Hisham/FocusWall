package com.focuswall.app.ui.schedule

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focuswall.app.core.Blocker
import com.focuswall.app.core.Surroundings
import com.focuswall.app.data.AppJson
import com.focuswall.app.data.InstalledApps
import com.focuswall.engine.Blocking
import com.focuswall.engine.Condition
import com.focuswall.engine.GeoPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class Draft(val blocking: Blocking, val original: Blocking?, val locked: Boolean) {
    val changed: Boolean get() = blocking != original
}

enum class SaveError { NAME, EMPTY, TIME, LOCKED }

@HiltViewModel
class ScheduleViewModel @Inject constructor(
    private val saved: SavedStateHandle,
    private val blocker: Blocker,
    private val surroundings: Surroundings,
    installed: InstalledApps,
    @ApplicationContext context: Context,
) : ViewModel() {
    private val id = saved.get<Long>("id") ?: 0
    private val _draft = MutableStateFlow<Draft?>(null)
    val draft = _draft.asStateFlow()

    init {
        viewModelScope.launch {
            val rules = blocker.ready()
            val original = rules.schedules.firstOrNull { it.id == id }
            // The draft survives process death while the person is in device settings granting a permission.
            val kept = saved.get<String>("draft")?.let { runCatching { AppJson.decodeFromString(Blocking.serializer(), it) }.getOrNull() }
            val start = kept ?: original ?: run {
                val template = Templates.find(saved.get<String>("template").orEmpty()) ?: Templates.all.first()
                val base = template.build(context)
                if (template.groups.isEmpty()) base else {
                    val apps = installed.launchable()
                    base.copy(targets = base.targets.copy(apps = template.groups.flatMap { it.members(context, apps) }.toSet()))
                }
            }
            _draft.value = Draft(start, original, original != null && blocker.isScheduleLocked(id))
        }
    }

    fun edit(change: (Blocking) -> Blocking) {
        val current = _draft.value ?: return
        val next = change(current.blocking)
        saved["draft"] = AppJson.encodeToString(Blocking.serializer(), next)
        _draft.value = current.copy(blocking = next)
    }

    /** Replaces the condition of the same kind, or adds it. */
    fun put(condition: Condition) = edit { b ->
        val exists = b.conditions.any { it::class == condition::class }
        b.copy(conditions = if (exists) b.conditions.map { if (it::class == condition::class) condition else it } else b.conditions + condition)
    }

    fun remove(condition: Condition) = edit { b -> b.copy(conditions = b.conditions - condition) }

    fun save(onError: (SaveError) -> Unit, onSaved: () -> Unit) {
        val b = _draft.value?.blocking ?: return
        val time = b.conditions.filterIsInstance<Condition.Time>().firstOrNull()
        when {
            b.name.isBlank() -> onError(SaveError.NAME)
            b.targets.isEmpty -> onError(SaveError.EMPTY)
            time != null && (time.days.isEmpty() || time.intervals.isEmpty()) -> onError(SaveError.TIME)
            else -> viewModelScope.launch {
                if (blocker.saveSchedule(b.copy(name = b.name.trim()))) onSaved() else onError(SaveError.LOCKED)
            }
        }
    }

    fun findLocation(onResult: (GeoPoint?) -> Unit) = surroundings.requestCurrent(onResult)

    /** Starts reading the Wi-Fi name once the permission is there, so the current network can be offered. */
    fun observeWifi() = surroundings.observe(needWifi = true, needLocation = blocker.locationNeeded())
    fun currentWifi(): String? = surroundings.currentSsid()
}
