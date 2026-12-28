package com.focuswall.app.ui.schedule

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.hilt.navigation.compose.hiltViewModel
import com.focuswall.app.R
import com.focuswall.app.data.InstalledApp
import com.focuswall.app.data.InstalledApps
import com.focuswall.app.ui.common.AppIcon
import com.focuswall.app.ui.common.ChoiceRow
import com.focuswall.app.ui.common.Hint
import com.focuswall.app.ui.common.Page
import com.focuswall.app.ui.common.Panel
import com.focuswall.app.ui.common.SectionTitle
import com.focuswall.app.ui.common.SwitchRow
import com.focuswall.engine.BlockTargets
import com.focuswall.engine.ListMode
import com.focuswall.engine.Urls
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class AppsViewModel @Inject constructor(private val installed: InstalledApps) : ViewModel() {
    suspend fun load(): List<InstalledApp> = installed.launchable()
}

/** Chooses apps, websites, keywords and options. Every change is reported at once. */
@Composable
fun TargetsPicker(targets: BlockTargets, onChange: (BlockTargets) -> Unit, model: AppsViewModel = hiltViewModel(), onDone: () -> Unit) {
    val apps by produceState<List<InstalledApp>?>(null) { value = model.load() }
    TargetsPickerContent(targets, apps, onChange, onDone)
}

@Composable
fun TargetsPickerContent(targets: BlockTargets, apps: List<InstalledApp>?, onChange: (BlockTargets) -> Unit, onDone: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val allow = targets.mode == ListMode.ALLOWLIST
    Page(
        stringResource(if (allow) R.string.what_to_allow else R.string.what_to_block), onDone,
        actions = { TextButton(onDone) { Text(stringResource(R.string.done)) } },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            PrimaryTabRow(tab) {
                val titles = listOf(R.string.tab_apps, R.string.tab_websites, R.string.tab_keywords, R.string.tab_options)
                titles.forEachIndexed { i, title ->
                    Tab(tab == i, { tab = i }, text = { Text(stringResource(title), maxLines = 1) })
                }
            }
            when (tab) {
                0 -> AppsTab(targets, apps, onChange)
                1 -> EntriesTab(
                    targets.websites, stringResource(if (allow) R.string.websites_allow_hint else R.string.websites_hint),
                    stringResource(R.string.website_label), stringResource(R.string.website_error), Urls::normalizeWebsite, KeyboardType.Uri,
                ) { onChange(targets.copy(websites = it)) }
                2 -> EntriesTab(
                    targets.keywords, stringResource(if (allow) R.string.keywords_allow_hint else R.string.keywords_hint),
                    stringResource(R.string.keyword_label), stringResource(R.string.keyword_error), Urls::normalizeKeyword, KeyboardType.Text,
                ) { onChange(targets.copy(keywords = it)) }
                3 -> OptionsTab(targets, onChange)
            }
        }
    }
}

@Composable
private fun AppsTab(targets: BlockTargets, apps: List<InstalledApp>?, onChange: (BlockTargets) -> Unit) {
    val context: Context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    // Chosen apps come first, in the order they had when the list was opened, so rows do not jump while tapping.
    val initial = remember { targets.apps }
    val shown = remember(apps, query) {
        apps.orEmpty().filter { query.isBlank() || it.label.contains(query.trim(), true) || it.pkg.contains(query.trim(), true) }
            .sortedByDescending { it.pkg in initial }
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(16.dp, 12.dp, 16.dp, 4.dp), singleLine = true,
            placeholder = { Text(stringResource(R.string.search_apps)) }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            for (group in AppGroup.entries) {
                val members = remember(apps) { group.members(context, apps.orEmpty()) }
                if (members.isEmpty()) continue
                val all = targets.apps.containsAll(members)
                FilterChip(
                    all, { onChange(targets.copy(apps = if (all) targets.apps - members else targets.apps + members)) },
                    { Text(stringResource(group.label)) },
                )
            }
        }
        if (apps == null) Hint(stringResource(R.string.loading_apps), Modifier.padding(16.dp))
        if (apps != null && shown.isEmpty()) Hint(stringResource(R.string.no_apps_found), Modifier.padding(16.dp))
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(shown, key = { it.pkg }) { app ->
                val checked = app.pkg in targets.apps
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .clickable(role = Role.Checkbox) {
                            onChange(targets.copy(apps = if (checked) targets.apps - app.pkg else targets.apps + app.pkg))
                        }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(app.pkg)
                    Spacer(Modifier.width(16.dp))
                    Text(app.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Checkbox(checked, null)
                }
            }
        }
    }
}

@Composable
private fun EntriesTab(
    entries: Set<String>, hint: String, label: String, error: String, normalize: (String) -> String?, keyboard: KeyboardType,
    onChange: (Set<String>) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    fun add() {
        // Several entries can be pasted at once, one per line or separated by commas.
        val parts = text.split('\n', ',', '،').filter { it.isNotBlank() }
        if (parts.isEmpty()) return
        val good = parts.mapNotNull(normalize)
        invalid = good.size < parts.size
        if (good.isNotEmpty()) onChange(entries + good)
        text = parts.filter { normalize(it) == null }.joinToString(", ")
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            Hint(hint)
            OutlinedTextField(
                text, { text = it; invalid = false }, Modifier.fillMaxWidth().padding(vertical = 8.dp),
                label = { Text(label) }, isError = invalid, supportingText = if (invalid) ({ Text(error) }) else null,
                keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onDone = { add() }), singleLine = true,
                trailingIcon = { IconButton(::add) { Icon(Icons.Rounded.Add, stringResource(R.string.add)) } },
            )
        }
        items(entries.sorted(), key = { it }) { entry ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(entry, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                IconButton({ onChange(entries - entry) }) { Icon(Icons.Rounded.Close, stringResource(R.string.remove_entry, entry)) }
            }
        }
    }
}

@Composable
private fun OptionsTab(t: BlockTargets, onChange: (BlockTargets) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Panel {
            SectionTitle(stringResource(R.string.list_mode))
            ChoiceRow(
                stringResource(R.string.mode_blocklist), t.mode == ListMode.BLOCKLIST,
                { onChange(t.copy(mode = ListMode.BLOCKLIST)) }, stringResource(R.string.mode_blocklist_hint),
            )
            ChoiceRow(
                stringResource(R.string.mode_allowlist), t.mode == ListMode.ALLOWLIST,
                { onChange(t.copy(mode = ListMode.ALLOWLIST)) }, stringResource(R.string.mode_allowlist_hint),
            )
        }
        Panel {
            SectionTitle(stringResource(R.string.also_block))
            SwitchRow(
                stringResource(R.string.option_adult), t.blockAdult, { onChange(t.copy(blockAdult = it)) },
                stringResource(R.string.option_adult_hint),
            )
            SwitchRow(
                stringResource(R.string.option_browsers), t.blockUnsupportedBrowsers,
                { onChange(t.copy(blockUnsupportedBrowsers = it)) }, stringResource(R.string.option_browsers_hint),
            )
            SwitchRow(
                stringResource(R.string.option_new_apps), t.newAppsSince != null,
                { onChange(t.copy(newAppsSince = if (it) System.currentTimeMillis() else null)) }, stringResource(R.string.option_new_apps_hint),
            )
            SwitchRow(
                stringResource(R.string.option_purchases), t.blockPurchases, { onChange(t.copy(blockPurchases = it)) },
                stringResource(R.string.option_purchases_hint),
            )
        }
    }
}
