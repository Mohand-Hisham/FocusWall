package com.focuswall.app.ui.block

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Browser
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focuswall.app.R
import com.focuswall.app.core.BlockActivityIntents
import com.focuswall.app.core.BlockEvent
import com.focuswall.app.core.Blocker
import com.focuswall.app.data.ThemeChoice
import com.focuswall.app.ui.common.BrickWall
import com.focuswall.app.ui.common.Hint
import com.focuswall.app.ui.common.condition
import com.focuswall.app.ui.common.countdown
import com.focuswall.app.ui.common.moment
import com.focuswall.app.ui.common.reason
import com.focuswall.app.ui.common.rememberTicker
import com.focuswall.app.ui.theme.FocusWallTheme
import com.focuswall.engine.HOUR
import com.focuswall.engine.QUICK_BLOCK_ID
import com.focuswall.engine.STRICT_MODE_ID
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Shown in place of a blocked app or page. */
@AndroidEntryPoint
class BlockActivity : AppCompatActivity() {
    @Inject lateinit var blocker: Blocker

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
        setContent {
            val rules by blocker.rules.collectAsStateWithLifecycle()
            val event by blocker.lastBlock.collectAsStateWithLifecycle()
            FocusWallTheme(rules?.settings?.theme ?: ThemeChoice.SYSTEM) {
                val current = event
                // After process death there is nothing to explain any more.
                if (current == null) SideEffect { finish() } else {
                    BlockPage(current, blocker.clock::now, ::goHome, { leavePage(current) }.takeIf { current.host != null })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        blocker.onBlockPageShown()
    }

    private fun goHome() {
        startActivity(BlockActivityIntents.home())
        finish()
    }

    /** Moves the browser off the blocked address; otherwise returning to it would show this page again. */
    private fun leavePage(event: BlockEvent) {
        event.host?.let(blocker::onLeavingPage)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(NEUTRAL_PAGE))
            .setPackage(event.pkg)
            // The same id lets browsers reuse the tab instead of opening another one.
            .putExtra(Browser.EXTRA_APPLICATION_ID, event.pkg)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { startActivity(intent) }.isFailure) startActivity(BlockActivityIntents.home())
        finish()
    }

    private companion object {
        const val NEUTRAL_PAGE = "https://example.com/"
    }
}

@Composable
fun BlockPage(event: BlockEvent, now: () -> Long, onHome: () -> Unit, onLeavePage: (() -> Unit)?) {
    val context = LocalContext.current
    rememberTicker()
    val time = now()
    val d = event.decision
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(16.dp)) {
            BrickWall(
                1f, Modifier.fillMaxWidth().height(180.dp),
                brick = MaterialTheme.colorScheme.secondary, gap = MaterialTheme.colorScheme.surfaceContainerHighest, rows = 7, columns = 6,
            )
            Text(
                stringResource(R.string.blocked_title, event.host ?: event.label), Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(context.reason(d), style = MaterialTheme.typography.bodyLarge)
            val source = when (d.sourceId) {
                QUICK_BLOCK_ID -> stringResource(R.string.quick_block)
                STRICT_MODE_ID -> stringResource(R.string.strict_mode)
                else -> d.sourceName
            }
            Text(stringResource(R.string.blocked_by, source), style = MaterialTheme.typography.titleMedium)
            d.conditions.forEach { Hint("• " + context.condition(it)) }
            val until = d.until
            when {
                until == null -> Text(stringResource(if (d.sourceId == QUICK_BLOCK_ID) R.string.until_stopped else R.string.until_conditions_change))
                until <= time -> Text(stringResource(R.string.block_over), style = MaterialTheme.typography.titleMedium)
                else -> {
                    Text(stringResource(R.string.blocked_until, context.moment(until, time)), style = MaterialTheme.typography.titleMedium)
                    if (until - time < 12 * HOUR) Text(context.countdown(until - time), style = MaterialTheme.typography.displaySmall)
                }
            }
            if (onLeavePage != null) Button(onLeavePage, Modifier.fillMaxWidth()) { Text(stringResource(R.string.leave_page)) }
            if (onLeavePage == null) Button(onHome, Modifier.fillMaxWidth()) { Text(stringResource(R.string.go_home)) }
            else OutlinedButton(onHome, Modifier.fillMaxWidth()) { Text(stringResource(R.string.go_home)) }
        }
    }
}
