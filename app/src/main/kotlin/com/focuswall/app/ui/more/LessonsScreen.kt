package com.focuswall.app.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focuswall.app.R
import com.focuswall.app.ui.Routes
import com.focuswall.app.ui.common.Hint
import com.focuswall.app.ui.common.Page
import com.focuswall.app.ui.common.Panel
import com.focuswall.app.ui.common.SectionTitle

@Composable
fun LessonsScreen(onBack: () -> Unit, open: (String) -> Unit, model: SettingsViewModel = hiltViewModel()) {
    val settings by model.settings.collectAsStateWithLifecycle()
    LessonsContent(settings?.finishedLessons.orEmpty(), onBack, open)
}

@Composable
fun LessonsContent(finished: Set<Int>, onBack: () -> Unit, open: (String) -> Unit) {
    val titles = stringArrayResource(R.array.lesson_titles)
    Page(stringResource(R.string.lessons), onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            Arrangement.spacedBy(8.dp),
        ) {
            Hint(stringResource(R.string.lessons_progress, finished.size, titles.size))
            titles.forEachIndexed { i, title ->
                Panel(onClick = { open(Routes.lesson(i)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        if (i in finished) Icon(Icons.Rounded.CheckCircle, stringResource(R.string.finished), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
fun LessonScreen(index: Int, onBack: () -> Unit, model: SettingsViewModel = hiltViewModel()) {
    val titles = stringArrayResource(R.array.lesson_titles)
    val bodies = stringArrayResource(R.array.lesson_bodies)
    val steps = stringArrayResource(R.array.lesson_steps)
    val i = index.coerceIn(titles.indices)
    Page(stringResource(R.string.lessons), onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            Arrangement.spacedBy(16.dp),
        ) {
            Text(titles[i], style = MaterialTheme.typography.headlineMedium)
            Text(bodies[i], style = MaterialTheme.typography.bodyLarge)
            Panel(color = MaterialTheme.colorScheme.primaryContainer) {
                SectionTitle(stringResource(R.string.try_today))
                Text(steps[i])
            }
            Button({ model.finishLesson(i); onBack() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.mark_finished)) }
        }
    }
}
