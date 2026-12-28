package com.focuswall.app.ui.more

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.os.LocaleListCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focuswall.app.R
import com.focuswall.app.data.ThemeChoice
import com.focuswall.app.service.AdminReceiver
import com.focuswall.app.ui.common.ChoiceRow
import com.focuswall.app.ui.common.Confirm
import com.focuswall.app.ui.common.Hint
import com.focuswall.app.ui.common.NumberRow
import com.focuswall.app.ui.common.Page
import com.focuswall.app.ui.common.Panel
import com.focuswall.app.ui.common.SectionTitle
import com.focuswall.app.ui.common.SwitchRow
import com.focuswall.app.ui.common.clockTime
import java.time.LocalDate

@Composable
fun SettingsScreen(onBack: () -> Unit, open: (String) -> Unit, model: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val current by model.settings.collectAsStateWithLifecycle()
    val strictActive by model.strictActive.collectAsStateWithLifecycle()
    val s = current ?: return
    fun toast(text: Int) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    fun refused(ok: Boolean) { if (!ok) toast(R.string.locked_by_strict) }

    var withUsage by rememberSaveable { mutableStateOf(true) }
    var restoring by remember { mutableStateOf<Uri?>(null) }
    var enablingLong by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var icon by remember { mutableStateOf(model.currentIcon()) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) model.export(uri, withUsage, ::toast)
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoring = it }

    Page(stringResource(R.string.settings), onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            Panel {
                SectionTitle(stringResource(R.string.language))
                val language = AppCompatDelegate.getApplicationLocales().toLanguageTags()
                for ((tag, name) in listOf("" to stringResource(R.string.system_default), "en" to "English", "ar" to "العربية")) {
                    ChoiceRow(name, language.substringBefore('-') == tag, {
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                    })
                }
            }
            Panel {
                SectionTitle(stringResource(R.string.theme))
                ChoiceRow(stringResource(R.string.system_default), s.theme == ThemeChoice.SYSTEM, { model.edit { it.copy(theme = ThemeChoice.SYSTEM) } })
                ChoiceRow(stringResource(R.string.light), s.theme == ThemeChoice.LIGHT, { model.edit { it.copy(theme = ThemeChoice.LIGHT) } })
                ChoiceRow(stringResource(R.string.dark), s.theme == ThemeChoice.DARK, { model.edit { it.copy(theme = ThemeChoice.DARK) } })
            }
            Panel {
                SectionTitle(stringResource(R.string.app_icon))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    for (option in LauncherIcon.entries) {
                        val chosen = option == icon
                        Surface(
                            { model.setIcon(option); icon = option }, Modifier.weight(1f).semantics { selected = chosen },
                            shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer,
                            border = if (chosen) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                        ) {
                            Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                val image = remember(option) { ContextCompat.getDrawable(context, option.preview)!!.toBitmap(144, 144).asImageBitmap() }
                                androidx.compose.foundation.Image(image, null, Modifier.size(48.dp))
                                Text(stringResource(option.label), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
                Hint(stringResource(R.string.icon_hint))
            }
            Panel {
                SectionTitle(stringResource(R.string.beginning_of_day))
                Hint(stringResource(R.string.beginning_of_day_hint, context.clockTime(s.dayStartHour * 60)))
                NumberRow(stringResource(R.string.hour), s.dayStartHour, 0..23) { v -> model.edit(::refused) { it.copy(dayStartHour = v) } }
            }
            Panel {
                SectionTitle(stringResource(R.string.strict_mode))
                SwitchRow(
                    stringResource(R.string.long_sessions), s.longStrictSessions,
                    { on -> if (on) enablingLong = true else model.edit(::refused) { it.copy(longStrictSessions = false) } },
                    stringResource(R.string.long_sessions_hint), enabled = !strictActive,
                )
            }
            Panel {
                SectionTitle(stringResource(R.string.backup))
                Hint(stringResource(R.string.backup_hint))
                SwitchRow(stringResource(R.string.include_stats), withUsage, { withUsage = it })
                OutlinedButton({ create.launch("focuswall-${LocalDate.now()}.json") }) { Text(stringResource(R.string.save_backup)) }
                OutlinedButton({ openFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, enabled = !strictActive) {
                    Text(stringResource(R.string.restore_backup))
                }
            }
            Panel {
                SectionTitle(stringResource(R.string.data))
                Hint(stringResource(R.string.data_hint))
                OutlinedButton({ clearing = true }) { Text(stringResource(R.string.clear_stats)) }
                OutlinedButton({
                    if (model.isLocked()) toast(R.string.locked_by_strict) else {
                        AdminReceiver.deactivate(context)
                        context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${context.packageName}")))
                    }
                }) { Text(stringResource(R.string.uninstall)) }
            }
        }
    }
    if (enablingLong) {
        Confirm(
            stringResource(R.string.long_sessions), stringResource(R.string.long_sessions_confirm), stringResource(R.string.enable),
            { enablingLong = false },
        ) { model.edit(::refused) { it.copy(longStrictSessions = true) } }
    }
    if (clearing) {
        Confirm(
            stringResource(R.string.clear_stats), stringResource(R.string.clear_stats_confirm), stringResource(R.string.delete),
            { clearing = false },
        ) { model.clearUsage(::toast) }
    }
    restoring?.let { uri ->
        Confirm(
            stringResource(R.string.restore_backup), stringResource(R.string.restore_confirm), stringResource(R.string.restore),
            { restoring = null },
        ) { model.import(uri, ::toast) }
    }
}
