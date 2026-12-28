package com.focuswall.app.ui.more

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.focuswall.app.R
import com.focuswall.app.core.Permissions
import com.focuswall.app.ui.common.Hint
import com.focuswall.app.ui.common.Page
import com.focuswall.app.ui.common.Panel
import com.focuswall.app.ui.common.SectionTitle
import com.focuswall.app.ui.common.rememberTicker

@Composable
fun HealthScreen(onBack: () -> Unit, model: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    rememberTicker() // permissions change outside the app, so look again every second
    var explaining by remember { mutableStateOf<Health?>(null) }
    val post = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) Health.NOTIFICATIONS_POST.open(context)
    }
    val location = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    val background = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun request(h: Health) {
        when {
            h == Health.NOTIFICATIONS_POST && Health.postPermission != null -> post.launch(Health.postPermission)
            h == Health.LOCATION && !Permissions.fineLocation(context) ->
                location.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            h == Health.LOCATION && Build.VERSION.SDK_INT >= 29 -> background.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            else -> h.open(context)
        }
    }

    Page(stringResource(R.string.health_title), onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            Hint(stringResource(R.string.health_intro))
            if (model.serviceStalled) {
                Panel(color = MaterialTheme.colorScheme.errorContainer) {
                    Text(stringResource(R.string.service_stalled), color = MaterialTheme.colorScheme.onErrorContainer)
                    OutlinedButton({ Health.ACCESSIBILITY.open(context) }) { Text(stringResource(R.string.set_up)) }
                }
            }
            if (Build.VERSION.SDK_INT >= 33 && Health.entries.any { it.restricted && !it.granted(context) }) RestrictedSettingsHelp()
            for (h in Health.entries) HealthRow(h, h.granted(context)) { explaining = h }
            Vendor.current()?.let { VendorPanel(it) }
            var all by remember { mutableStateOf(false) }
            TextButton({ all = !all }) { Text(stringResource(R.string.other_phones)) }
            if (all) Vendor.entries.filter { it != Vendor.current() }.forEach { VendorPanel(it) }
        }
    }

    explaining?.let { h ->
        if (h == Health.ACCESSIBILITY) {
            AccessibilityConsent({ explaining = null }) {
                explaining = null
                model.agreeToAccessibility()
                request(h)
            }
        } else {
            AlertDialog(
                onDismissRequest = { explaining = null },
                title = { Text(stringResource(h.title)) },
                text = { Text(stringResource(h.why)) },
                confirmButton = { Button({ explaining = null; request(h) }) { Text(stringResource(R.string.continue_label)) } },
                dismissButton = { TextButton({ explaining = null }) { Text(stringResource(R.string.not_now)) } },
            )
        }
    }
}

/** The person has to tick the box; closing the dialog is never taken as agreement. */
@Composable
fun AccessibilityConsent(onDecline: () -> Unit, onAgree: () -> Unit) {
    var agreed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDecline,
        title = { Text(stringResource(R.string.consent_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.consent_uses))
                Text(stringResource(R.string.consent_reads))
                Text(stringResource(R.string.consent_never))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(agreed, { agreed = it })
                    Text(stringResource(R.string.consent_checkbox))
                }
                Hint(stringResource(R.string.consent_next))
            }
        },
        confirmButton = { Button(onAgree, enabled = agreed) { Text(stringResource(R.string.agree)) } },
        dismissButton = { TextButton(onDecline) { Text(stringResource(R.string.decline)) } },
    )
}

@Composable
private fun RestrictedSettingsHelp() {
    val context = LocalContext.current
    Panel(color = MaterialTheme.colorScheme.tertiaryContainer) {
        Text(stringResource(R.string.restricted_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
        Text(stringResource(R.string.restricted_steps), color = MaterialTheme.colorScheme.onTertiaryContainer)
        OutlinedButton({ context.startActivity(Health.appInfo(context)) }) { Text(stringResource(R.string.open_app_info)) }
    }
}

@Composable
private fun HealthRow(h: Health, granted: Boolean, onFix: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when {
                    granted -> Icons.Rounded.CheckCircle
                    h.required -> Icons.Rounded.Error
                    else -> Icons.Rounded.RadioButtonUnchecked
                },
                null,
                tint = when {
                    granted -> MaterialTheme.colorScheme.primary
                    h.required -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.outline
                },
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(h.title), style = MaterialTheme.typography.titleMedium)
                Hint(stringResource(if (granted) R.string.granted else if (h.required) R.string.needed else R.string.optional))
            }
            if (!granted) Button(onFix) { Text(stringResource(R.string.set_up)) }
        }
        if (!granted) Hint(stringResource(h.why))
    }
}

@Composable
private fun VendorPanel(vendor: Vendor) {
    val context = LocalContext.current
    Panel {
        SectionTitle(stringResource(vendor.title))
        Hint(stringResource(vendor.steps))
        if (vendor == Vendor.current()) OutlinedButton({ vendor.open(context) }) { Text(stringResource(R.string.open_phone_settings)) }
    }
}
