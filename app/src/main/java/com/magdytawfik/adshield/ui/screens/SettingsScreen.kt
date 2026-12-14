package com.magdytawfik.adshield.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.magdytawfik.adshield.R
import com.magdytawfik.adshield.data.AppSettings
import com.magdytawfik.adshield.ui.components.ShieldCard
import com.magdytawfik.adshield.ui.theme.adShieldColors

@Composable
fun SettingsScreen(
    onOpenWhitelist: () -> Unit,
    onOpenAbout: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val settings by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = adShieldColors
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(viewModel.exportJson().toByteArray())
                }
            }
            statusMessage = context.getString(R.string.settings_exported)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (text == null) {
                statusMessage = context.getString(R.string.settings_import_failed)
            } else {
                viewModel.importJson(text) { ok ->
                    statusMessage = context.getString(
                        if (ok) R.string.settings_imported else R.string.settings_import_failed
                    )
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("screen_settings")
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.settings_title),
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(14.dp))

        ShieldCard(title = stringResource(R.string.settings_theme)) {
            SegmentedRow(
                options = listOf(
                    AppSettings.THEME_SYSTEM to stringResource(R.string.settings_theme_system),
                    AppSettings.THEME_DARK to stringResource(R.string.settings_theme_dark),
                    AppSettings.THEME_LIGHT to stringResource(R.string.settings_theme_light)
                ),
                selected = settings.themeMode,
                onSelect = { viewModel.setTheme(it) }
            )
        }

        Spacer(Modifier.height(12.dp))

        ShieldCard(
            title = stringResource(R.string.settings_upstream),
            subtitle = stringResource(R.string.settings_upstream_sub)
        ) {
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_doh),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.settings_doh_sub),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted
                    )
                }
                Text(
                    text = stringResource(R.string.settings_always_on),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            ToggleRow(
                title = stringResource(R.string.settings_plain_fallback),
                subtitle = stringResource(R.string.settings_plain_fallback_sub),
                checked = settings.allowPlainDns,
                onCheckedChange = { viewModel.setAllowPlainDns(it) }
            )

            Spacer(Modifier.height(10.dp))
            var dohInput by remember(settings.customDohUrl) {
                mutableStateOf(settings.customDohUrl)
            }
            var dohStatus by remember { mutableStateOf<String?>(null) }
            var dohOk by remember { mutableStateOf(true) }

            OutlinedTextField(
                value = dohInput,
                onValueChange = { dohInput = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_doh_field"),
                singleLine = true,
                label = { Text(stringResource(R.string.settings_custom_doh)) },
                placeholder = { Text(stringResource(R.string.settings_custom_doh_hint)) },
                textStyle = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(
                    text = stringResource(R.string.settings_doh_check),
                    modifier = Modifier.weight(1f),
                    filled = true,
                    onClick = {
                        dohStatus = null
                        viewModel.saveCustomDoh(dohInput) { ok, message ->
                            dohOk = ok
                            dohStatus = message
                        }
                    }
                )
                if (settings.customDohUrl.isNotBlank()) {
                    PillButton(
                        text = stringResource(R.string.settings_doh_clear),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            dohInput = ""
                            viewModel.saveCustomDoh("") { ok, message ->
                                dohOk = ok
                                dohStatus = message
                            }
                        }
                    )
                }
            }
            dohStatus?.let { message ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (dohOk) colors.running else colors.stopped
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        ShieldCard(
            title = stringResource(R.string.settings_per_app),
            subtitle = stringResource(R.string.settings_per_app_sub)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpenWhitelist() }
                    .padding(vertical = 8.dp)
                    .testTag("open_whitelist"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.settings_manage_apps),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = stringResource(R.string.action_open),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        ShieldCard(
            title = stringResource(R.string.settings_quick),
            subtitle = stringResource(R.string.settings_quick_sub)
        ) {
            PillButton(
                text = stringResource(R.string.settings_quick_tile),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        val statusBar = context.getSystemService(android.app.StatusBarManager::class.java)
                        runCatching {
                            statusBar?.requestAddTileService(
                                android.content.ComponentName(
                                    context,
                                    com.magdytawfik.adshield.vpn.AdShieldTileService::class.java
                                ),
                                context.getString(R.string.app_name),
                                android.graphics.drawable.Icon.createWithResource(
                                    context,
                                    R.drawable.ic_tile_shield
                                ),
                                java.util.concurrent.Executor { it.run() }
                            ) { result: Int ->
                                statusMessage = context.getString(
                                    if (result == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) {
                                        R.string.settings_quick_tile_added
                                    } else {
                                        R.string.settings_quick_tile_hint
                                    }
                                )
                            }
                        }
                    } else {
                        statusMessage = context.getString(R.string.settings_quick_old_android)
                    }
                }
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.settings_quick_widget_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted
            )
        }

        Spacer(Modifier.height(12.dp))

        ShieldCard(title = stringResource(R.string.settings_lists)) {
            SegmentedRow(
                options = listOf(
                    12 to "12h",
                    24 to "24h",
                    72 to "72h",
                    0 to stringResource(R.string.settings_manual)
                ),
                selected = settings.autoUpdateHours,
                onSelect = { viewModel.setAutoUpdateHours(it) }
            )
            Spacer(Modifier.height(6.dp))
            ToggleRow(
                title = stringResource(R.string.settings_wifi_only),
                subtitle = stringResource(R.string.settings_wifi_only_sub),
                checked = settings.wifiOnly,
                onCheckedChange = { viewModel.setWifiOnly(it) }
            )
            ToggleRow(
                title = stringResource(R.string.settings_start_on_boot),
                subtitle = stringResource(R.string.settings_start_on_boot_sub),
                checked = settings.startOnBoot,
                onCheckedChange = { viewModel.setStartOnBoot(it) }
            )
        }

        Spacer(Modifier.height(12.dp))

        ShieldCard(title = stringResource(R.string.settings_privacy)) {
            ToggleRow(
                title = stringResource(R.string.settings_detailed_log),
                subtitle = stringResource(R.string.settings_detailed_log_sub),
                checked = settings.detailedLog,
                onCheckedChange = { viewModel.setDetailedLog(it) }
            )
            SegmentedRow(
                options = listOf(
                    1 to stringResource(R.string.settings_day_1),
                    7 to stringResource(R.string.settings_day_7),
                    30 to stringResource(R.string.settings_day_30)
                ),
                selected = settings.retentionDays,
                onSelect = { viewModel.setRetention(it) }
            )
        }

        Spacer(Modifier.height(12.dp))

        ShieldCard(title = stringResource(R.string.settings_backup)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(
                    text = stringResource(R.string.settings_export),
                    modifier = Modifier.weight(1f),
                    onClick = { exportLauncher.launch("adshield-settings.json") }
                )
                PillButton(
                    text = stringResource(R.string.settings_import),
                    modifier = Modifier.weight(1f),
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) }
                )
            }
            statusMessage?.let { message ->
                Spacer(Modifier.height(10.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .testTag("open_about")
                .clickable { onOpenAbout() },
            color = MaterialTheme.colorScheme.surface,
            shape = MaterialTheme.shapes.large,
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.cardBorder)
        ) {
            Row(modifier = Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_about),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.settings_about_sub),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted
                    )
                }
                Text(
                    text = stringResource(R.string.action_open),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = adShieldColors
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted
            )
        }
        Spacer(Modifier.size(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun <T> SegmentedRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for ((value, label) in options) {
            val isSelected = value == selected
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(value) },
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp)
            ) {
                Box(modifier = Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() },
        color = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(14.dp)
    ) {
        Box(modifier = Modifier.padding(vertical = 13.dp), contentAlignment = Alignment.Center) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = if (filled) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}
