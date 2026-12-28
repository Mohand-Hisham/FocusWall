package com.focuswall.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focuswall.app.core.Blocker
import com.focuswall.app.ui.theme.FocusWallTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject lateinit var blocker: Blocker
    private val requestedRoute = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) requestedRoute.value = intent.getStringExtra(EXTRA_ROUTE)
        setContent {
            val rules by blocker.rules.collectAsStateWithLifecycle()
            val current = rules ?: return@setContent
            FocusWallTheme(current.settings.theme) {
                AppNavigation(current.settings.onboardingDone, requestedRoute)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requestedRoute.value = intent.getStringExtra(EXTRA_ROUTE)
    }

    override fun onResume() {
        super.onResume()
        // Permissions may have changed while the person was in device settings.
        blocker.refresh()
    }

    companion object {
        const val EXTRA_ROUTE = "route"
    }
}
