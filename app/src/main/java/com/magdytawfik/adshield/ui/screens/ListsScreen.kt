package com.magdytawfik.adshield.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.magdytawfik.adshield.R
import com.magdytawfik.adshield.data.AppSettings
import com.magdytawfik.adshield.data.SettingsRepository
import com.magdytawfik.adshield.lists.ListRepository
import com.magdytawfik.adshield.lists.ListSource
import com.magdytawfik.adshield.lists.ListSources
import com.magdytawfik.adshield.ui.theme.adShieldColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ListsViewModel @Inject constructor(
    private val repository: ListRepository,
    private val settings: SettingsRepository
) : ViewModel() {

    val state: StateFlow<ListRepository.ListState> = repository.state
    val settingsState: StateFlow<AppSettings> = settings.state

    private val _stats = MutableStateFlow<List<ListRepository.ListStat>>(emptyList())
    val stats: StateFlow<List<ListRepository.ListStat>> = _stats.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { _stats.value = repository.listStats() }
    }

    fun setEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch {
            val current = settings.current.enabledLists.ifEmpty { ListSources.defaultEnabledIds }
            val next = if (enabled) current + id else current - id
            settings.setEnabledLists(next)
            if (enabled && !repository.hasLocalList(id)) {
                // A big list that was never downloaded: fetch it now, then rebuild.
                repository.refreshList(id)
            }
            repository.rebuildSnapshot()
            refresh()
        }
    }

    fun updateAll() {
        viewModelScope.launch {
            repository.refreshAll(force = true)
            refresh()
        }
    }
}

@Composable
fun ListsScreen(
    onBack: () -> Unit,
    viewModel: ListsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val colors = adShieldColors
    val enabledIds = settings.enabledLists.ifEmpty { ListSources.defaultEnabledIds }
    val grouped = stats.groupBy { it.source.category }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("screen_lists")
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.lists_title),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.lists_subtitle, state.blockedDomains, state.loadedLists),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted
                    )
                }
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { viewModel.updateAll() },
                    contentAlignment = Alignment.Center
                ) {
                    if (state.updating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.action_refresh),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        state.lastError?.let { error ->
            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = colors.stopped.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.stopped,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        section(
            titleRes = R.string.lists_section_ads,
            subtitleRes = R.string.lists_section_ads_sub
        )
        items(grouped[ListSource.Category.ADS].orEmpty(), key = { it.source.id }) { stat ->
            ListCard(
                stat = stat,
                enabled = stat.source.id in enabledIds,
                downloaded = true,
                updating = state.updating
            ) { checked -> viewModel.setEnabled(stat.source.id, checked) }
        }

        section(
            titleRes = R.string.lists_section_trackers,
            subtitleRes = R.string.lists_section_trackers_sub
        )
        items(grouped[ListSource.Category.TRACKERS].orEmpty(), key = { it.source.id }) { stat ->
            ListCard(
                stat = stat,
                enabled = stat.source.id in enabledIds,
                downloaded = stat.domains > 0,
                updating = state.updating,
                accent = MaterialTheme.colorScheme.secondary
            ) { checked -> viewModel.setEnabled(stat.source.id, checked) }
        }

        section(
            titleRes = R.string.lists_section_annoyances,
            subtitleRes = R.string.lists_section_annoyances_sub
        )
        items(grouped[ListSource.Category.ANNOYANCES].orEmpty(), key = { it.source.id }) { stat ->
            ListCard(
                stat = stat,
                enabled = stat.source.id in enabledIds,
                downloaded = stat.domains > 0,
                updating = state.updating,
                accent = colors.stopped
            ) { checked -> viewModel.setEnabled(stat.source.id, checked) }
        }

        section(
            titleRes = R.string.lists_section_extended,
            subtitleRes = R.string.lists_section_extended_sub
        )
        items(grouped[ListSource.Category.EXTENDED].orEmpty(), key = { it.source.id }) { stat ->
            ListCard(
                stat = stat,
                enabled = stat.source.id in enabledIds,
                downloaded = stat.domains > 0,
                updating = state.updating
            ) { checked -> viewModel.setEnabled(stat.source.id, checked) }
        }

        section(
            titleRes = R.string.lists_section_adult,
            subtitleRes = R.string.lists_section_adult_sub
        )
        items(grouped[ListSource.Category.ADULT].orEmpty(), key = { it.source.id }) { stat ->
            ListCard(
                stat = stat,
                enabled = stat.source.id in enabledIds,
                downloaded = stat.domains > 0,
                updating = state.updating,
                accent = MaterialTheme.colorScheme.tertiary
            ) { checked -> viewModel.setEnabled(stat.source.id, checked) }
        }

        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.lists_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(titleRes: Int, subtitleRes: Int) {
    item {
        Column(modifier = Modifier.padding(top = 10.dp, bottom = 2.dp, start = 4.dp)) {
            Text(
                text = androidx.compose.ui.res.stringResource(titleRes),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = androidx.compose.ui.res.stringResource(subtitleRes),
                style = MaterialTheme.typography.bodyMedium,
                color = com.magdytawfik.adshield.ui.theme.adShieldColors.muted
            )
        }
    }
}

@Composable
private fun ListCard(
    stat: ListRepository.ListStat,
    enabled: Boolean,
    downloaded: Boolean,
    updating: Boolean,
    accent: Color = MaterialTheme.colorScheme.primary,
    onToggle: (Boolean) -> Unit
) {
    val colors = adShieldColors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("list_${stat.source.id}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, colors.cardBorder)
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            // A coloured spine instead of another generic card outline.
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(104.dp)
                    .background(if (enabled) accent else colors.cardBorder)
            )
            Column(modifier = Modifier.padding(16.dp).weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stat.source.nameAr,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stat.source.nameEn,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = onToggle,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = accent
                        )
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when {
                            stat.domains > 0 -> stringResource(R.string.lists_domains, stat.domains.compact())
                            enabled && updating -> stringResource(R.string.lists_downloading)
                            enabled -> stringResource(R.string.lists_waiting_download)
                            else -> stringResource(R.string.lists_not_downloaded)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (stat.domains > 0) colors.muted else accent
                    )
                    if (stat.domains > 0) {
                        Text(
                            text = stat.updatedAtMillis.formatDate(),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.muted
                        )
                    }
                }
            }
        }
    }
}
