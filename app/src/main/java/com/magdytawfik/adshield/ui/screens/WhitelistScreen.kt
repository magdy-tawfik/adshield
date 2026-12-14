package com.magdytawfik.adshield.ui.screens

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.magdytawfik.adshield.R
import com.magdytawfik.adshield.data.AppSettings
import com.magdytawfik.adshield.data.SettingsRepository
import com.magdytawfik.adshield.filter.DomainSet
import com.magdytawfik.adshield.filter.FilterEngine
import com.magdytawfik.adshield.ui.components.ShieldCard
import com.magdytawfik.adshield.ui.theme.adShieldColors
import com.magdytawfik.adshield.vpn.VpnController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** One installed app, with the pieces the picker needs and nothing else. */
data class InstalledApp(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val icon: android.graphics.Bitmap?
)

@HiltViewModel
class WhitelistViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val engine: FilterEngine,
    private val vpn: VpnController
) : ViewModel() {

    val state: StateFlow<AppSettings> = settings.state

    private val _apps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val apps: StateFlow<List<InstalledApp>> = _apps.asStateFlow()

    private val _loadingApps = MutableStateFlow(true)
    val loadingApps: StateFlow<Boolean> = _loadingApps.asStateFlow()

    init {
        loadApps()
    }

    private fun loadApps() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val manager = context.packageManager
                manager.getInstalledApplications(0)
                    .filter { it.packageName != context.packageName }
                    .mapNotNull { info ->
                        runCatching {
                            InstalledApp(
                                packageName = info.packageName,
                                label = manager.getApplicationLabel(info).toString(),
                                isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                                icon = manager.getApplicationIcon(info.packageName)
                                    .toBitmap(96, 96)
                            )
                        }.getOrNull()
                    }
                    .sortedBy { it.label }
            }
            _apps.value = loaded
            _loadingApps.value = false
        }
    }

    fun addDomain(raw: String) {
        val normalized = DomainSet.normalize(raw) ?: return
        viewModelScope.launch {
            val next = settings.current.whitelistDomains + normalized
            settings.setWhitelist(next)
            engine.setUserWhitelist(next)
        }
    }

    fun removeDomain(domain: String) {
        viewModelScope.launch {
            val next = settings.current.whitelistDomains - domain
            settings.setWhitelist(next)
            engine.setUserWhitelist(next)
        }
    }

    fun setSplitMode(mode: String) {
        viewModelScope.launch {
            settings.setSplitMode(mode)
            if (vpn.isRunning()) vpn.restart()
        }
    }

    fun toggleApp(packageName: String, selected: Boolean) {
        viewModelScope.launch {
            val current = settings.current.splitPackages
            val next = if (selected) current + packageName else current - packageName
            settings.setSplitPackages(next)
            if (vpn.isRunning()) vpn.restart()
        }
    }
}

@Composable
fun WhitelistScreen(
    onBack: () -> Unit,
    viewModel: WhitelistViewModel = hiltViewModel()
) {
    val settings by viewModel.state.collectAsStateWithLifecycle()
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val loading by viewModel.loadingApps.collectAsStateWithLifecycle()
    val colors = adShieldColors
    var tab by remember { mutableStateOf(0) }
    var domainInput by remember { mutableStateOf("") }
    var appQuery by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("screen_whitelist")
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.whitelist_title),
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = stringResource(R.string.whitelist_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.muted
        )
        Spacer(Modifier.height(14.dp))
        SegmentedRow(
            options = listOf(
                0 to stringResource(R.string.whitelist_domains),
                1 to stringResource(R.string.whitelist_apps)
            ),
            selected = tab,
            onSelect = { tab = it }
        )
        Spacer(Modifier.height(14.dp))

        if (tab == 0) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextField(
                            value = domainInput,
                            onValueChange = { domainInput = it },
                            placeholder = { Text(stringResource(R.string.whitelist_add_hint)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                                unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                                focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                                unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent
                            )
                        )
                        Text(
                            text = stringResource(R.string.action_add),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    viewModel.addDomain(domainInput)
                                    domainInput = ""
                                }
                                .padding(8.dp)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (settings.whitelistDomains.isEmpty()) {
                    Text(
                        text = stringResource(R.string.whitelist_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(settings.whitelistDomains.toList().sorted()) { domain ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = androidx.compose.foundation.BorderStroke(1.dp, colors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = domain,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = stringResource(R.string.action_remove),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.stopped,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { viewModel.removeDomain(domain) }
                                            .padding(6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                ShieldCard(
                    title = stringResource(R.string.split_title),
                    subtitle = stringResource(R.string.split_subtitle)
                ) {
                    SegmentedRow(
                        options = listOf(
                            AppSettings.SPLIT_ALL_EXCEPT to stringResource(R.string.split_all_except),
                            AppSettings.SPLIT_ONLY to stringResource(R.string.split_only)
                        ),
                        selected = settings.splitMode,
                        onSelect = { viewModel.setSplitMode(it) }
                    )
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextField(
                        value = appQuery,
                        onValueChange = { appQuery = it },
                        placeholder = { Text(stringResource(R.string.split_search)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                            unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent
                        )
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (loading) {
                    Text(
                        text = stringResource(R.string.split_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted
                    )
                } else {
                    val filtered = apps.filter {
                        appQuery.isBlank() ||
                            it.label.contains(appQuery, ignoreCase = true) ||
                            it.packageName.contains(appQuery, ignoreCase = true)
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(filtered, key = { it.packageName }) { app ->
                            val selected = app.packageName in settings.splitPackages
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { viewModel.toggleApp(app.packageName, !selected) }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                app.icon?.let { bitmap ->
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                } ?: Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                )
                                Spacer(Modifier.size(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = app.packageName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Checkbox(checked = selected, onCheckedChange = { viewModel.toggleApp(app.packageName, it) })
                            }
                        }
                    }
                }
            }
        }
    }
}
