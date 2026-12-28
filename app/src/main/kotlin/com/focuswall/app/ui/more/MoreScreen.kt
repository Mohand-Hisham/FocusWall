package com.focuswall.app.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.focuswall.app.BuildConfig
import com.focuswall.app.R
import com.focuswall.app.ui.Routes
import com.focuswall.app.ui.common.Hint
import com.focuswall.app.ui.common.LinkRow
import com.focuswall.app.ui.common.Page
import com.focuswall.app.ui.common.Panel
import com.focuswall.app.ui.common.SectionTitle

@Composable
fun MoreScreen(open: (String) -> Unit) {
    Page(stringResource(R.string.tab_more)) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            Panel {
                LinkRow(stringResource(R.string.health_title), Icons.Rounded.HealthAndSafety, { open(Routes.HEALTH) }, stringResource(R.string.health_hint))
                LinkRow(stringResource(R.string.lessons), Icons.AutoMirrored.Rounded.MenuBook, { open(Routes.LESSONS) }, stringResource(R.string.lessons_hint))
                LinkRow(stringResource(R.string.trusted_person), Icons.Rounded.Key, { open(Routes.APPROVER) }, stringResource(R.string.trusted_person_hint))
                LinkRow(stringResource(R.string.settings), Icons.Rounded.Settings, { open(Routes.SETTINGS) }, stringResource(R.string.settings_hint))
            }
            Panel {
                SectionTitle(stringResource(R.string.about))
                Hint(stringResource(R.string.about_text))
                Hint(stringResource(R.string.about_list))
                Hint(stringResource(R.string.version, BuildConfig.VERSION_NAME))
            }
        }
    }
}
