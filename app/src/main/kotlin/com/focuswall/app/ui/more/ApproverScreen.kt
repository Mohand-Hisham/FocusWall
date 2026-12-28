package com.focuswall.app.ui.more

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focuswall.app.R
import com.focuswall.app.ui.common.Confirm
import com.focuswall.app.ui.common.Hint
import com.focuswall.app.ui.common.Page
import com.focuswall.app.ui.common.Panel
import com.focuswall.app.ui.common.SectionTitle
import com.focuswall.app.ui.common.rememberTicker
import com.focuswall.engine.Pairing
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

/** The trusted person's side: scan once, then read out codes whenever asked. Works without internet. */
@Composable
fun ApproverScreen(onBack: () -> Unit, model: SettingsViewModel = hiltViewModel()) {
    val people by model.approvals.collectAsStateWithLifecycle()
    var typed by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Pairing?>(null) }
    val prompt = stringResource(R.string.scan_prompt)
    val scan = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { invalid = !model.addApproval(it) }
    }
    val tick = rememberTicker()

    Page(stringResource(R.string.trusted_person), onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            Hint(stringResource(R.string.approver_intro))
            for (p in people) {
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name.ifBlank { stringResource(R.string.unnamed) }, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        IconButton({ removing = p }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
                    }
                    key(tick) {
                        Text(model.code(p).chunked(3).joinToString(" "), style = MaterialTheme.typography.displaySmall, fontFamily = FontFamily.Monospace)
                        val left = model.codeSecondsLeft()
                        LinearProgressIndicator({ left / 60f }, Modifier.fillMaxWidth(), drawStopIndicator = {})
                        Hint(stringResource(R.string.code_changes_in, left))
                    }
                }
            }
            Panel {
                SectionTitle(stringResource(R.string.pair_phone))
                Hint(stringResource(R.string.camera_why))
                Button({
                    scan.launch(
                        ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt(prompt).setBeepEnabled(false)
                            .setOrientationLocked(false),
                    )
                }) {
                    Icon(Icons.Rounded.QrCodeScanner, null)
                    Text(stringResource(R.string.scan_qr), Modifier.padding(start = 8.dp))
                }
                OutlinedTextField(
                    typed, { typed = it; invalid = false }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.or_type_key)) },
                    isError = invalid, supportingText = if (invalid) ({ Text(stringResource(R.string.invalid_key)) }) else null, singleLine = true,
                )
                OutlinedButton({ if (model.addApproval(typed)) typed = "" else invalid = true }, enabled = typed.isNotBlank()) {
                    Text(stringResource(R.string.add))
                }
            }
        }
    }
    removing?.let { p ->
        Confirm(
            stringResource(R.string.delete_title, p.name.ifBlank { stringResource(R.string.unnamed) }), stringResource(R.string.remove_approval_text),
            stringResource(R.string.delete), { removing = null },
        ) { model.removeApproval(p) }
    }
}
