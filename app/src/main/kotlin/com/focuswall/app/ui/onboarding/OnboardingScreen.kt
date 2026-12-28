package com.focuswall.app.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.focuswall.app.R
import com.focuswall.app.ui.common.BrickWall
import com.focuswall.app.ui.common.Hint
import com.focuswall.app.ui.common.SectionTitle
import com.focuswall.app.ui.more.SettingsViewModel

@Composable
fun OnboardingScreen(model: SettingsViewModel = hiltViewModel(), onDone: () -> Unit) {
    OnboardingContent { model.finishOnboarding(onDone) }
}

@Composable
fun OnboardingContent(onStart: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(12.dp)) {
                BrickWall(
                    0.7f, Modifier.fillMaxWidth().height(160.dp), rows = 6, columns = 6,
                    brick = MaterialTheme.colorScheme.secondary, gap = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
                Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.welcome_text), style = MaterialTheme.typography.bodyLarge)
                SectionTitle(stringResource(R.string.welcome_private_title))
                Hint(stringResource(R.string.welcome_private_text))
                SectionTitle(stringResource(R.string.welcome_safe_title))
                Hint(stringResource(R.string.welcome_safe_text))
                SectionTitle(stringResource(R.string.welcome_permissions_title))
                Hint(stringResource(R.string.welcome_permissions_text))
            }
            Button(onStart, Modifier.fillMaxWidth().padding(24.dp, 8.dp, 24.dp, 16.dp)) { Text(stringResource(R.string.get_started)) }
        }
    }
}
