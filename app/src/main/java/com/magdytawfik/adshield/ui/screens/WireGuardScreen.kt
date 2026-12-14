package com.magdytawfik.adshield.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.magdytawfik.adshield.R
import com.magdytawfik.adshield.ui.components.ShieldCard
import com.magdytawfik.adshield.ui.theme.adShieldColors
import com.magdytawfik.adshield.vpn.WireGuardTunnel

/**
 * Where the WireGuard config is pasted.
 *
 * The text is parsed by the WireGuard library before it is saved, so a broken config is refused
 * here instead of failing later with the tunnel half up. What is shown back afterwards is the peer
 * endpoint and the number of local addresses: never a key, and nothing that would end up in a
 * screenshot or a log.
 */
@Composable
fun WireGuardScreen(
    onBack: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val colors = adShieldColors
    var text by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // A .conf file from storage is how most people get one, so the screen accepts a file as well
    // as a paste. The contents go straight into the field and are never logged.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val read = runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.bufferedReader().use { reader -> reader.readText().take(64 * 1024) }
                }
            }.getOrNull()
            if (read.isNullOrBlank()) {
                problem = "مقدرتش أقرا الملف ده."
            } else {
                text = read
                problem = null
                saved = false
            }
        }
    }
    val savedSummary = remember(settings.wireGuardConfig) {
        if (settings.wireGuardConfig.isBlank()) null else WireGuardTunnel.summarize(settings.wireGuardConfig)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("screen_wireguard")
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.wg_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = stringResource(R.string.action_back),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .testTag("wg_back")
                    .clickable(onClick = onBack)
                    .padding(8.dp)
            )
        }
        Spacer(Modifier.height(14.dp))

        ShieldCard(title = stringResource(R.string.wg_paste_title), subtitle = stringResource(R.string.wg_paste_sub)) {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    problem = null
                    saved = false
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .testTag("wg_config_field"),
                textStyle = MaterialTheme.typography.bodyMedium,
                placeholder = {
                    Text(stringResource(R.string.wg_hint), style = MaterialTheme.typography.bodyMedium)
                }
            )
            Spacer(Modifier.height(10.dp))
            problem?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.stopped,
                    modifier = Modifier.testTag("wg_error")
                )
                Spacer(Modifier.height(8.dp))
            }
            if (saved) {
                Text(
                    text = stringResource(R.string.wg_saved),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.running,
                    modifier = Modifier.testTag("wg_saved")
                )
                Spacer(Modifier.height(8.dp))
            }
            OpenFileButton { picker.launch(arrayOf("*/*")) }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    val error = viewModel.saveWireGuardConfig(text)
                    problem = error
                    saved = error == null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("wg_save")
            ) {
                Text(stringResource(R.string.wg_save))
            }
        }

        Spacer(Modifier.height(14.dp))
        ShieldCard(title = stringResource(R.string.wg_stored_title)) {
            Text(
                text = savedSummary ?: stringResource(R.string.wg_none),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.wg_note),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** The secondary action: open a .conf file from storage. */
@Composable
private fun OpenFileButton(onClick: () -> Unit) {
    val colors = adShieldColors
    androidx.compose.material3.Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wg_pick_file")
            .clickable(onClick = onClick)
    ) {
        Text(
            text = stringResource(R.string.wg_open_file),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
        )
    }
}
