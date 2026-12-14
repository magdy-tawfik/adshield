package com.magdytawfik.adshield.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.magdytawfik.adshield.R
import com.magdytawfik.adshield.data.StatsRepository
import com.magdytawfik.adshield.data.db.AppStatsEntity
import com.magdytawfik.adshield.data.db.BlockEventEntity
import com.magdytawfik.adshield.data.db.DailyStatsEntity
import com.magdytawfik.adshield.data.db.HostStatsEntity
import com.magdytawfik.adshield.ui.components.ShieldCard
import com.magdytawfik.adshield.ui.theme.adShieldColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class StatsViewModel @Inject constructor(
    private val stats: StatsRepository
) : ViewModel() {

    private val _summary = MutableStateFlow(Summary())
    val summary: StateFlow<Summary> = _summary.asStateFlow()

    val topApps = stats.topApps(8)
    val topHosts = stats.topHosts(8)
    val recent = stats.recentBlocked(120)

    data class Summary(
        val today: Int = 0,
        val week: Int = 0,
        val total: Int = 0,
        val series: List<DailyStatsEntity> = emptyList()
    )

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _summary.value = Summary(
                today = stats.blockedToday(),
                week = stats.blockedThisWeek(),
                total = stats.blockedTotal(),
                series = stats.dailySeries(7)
            )
        }
    }

    fun clearAll() {
        viewModelScope.launch {
            stats.clearAll()
            refresh()
        }
    }
}

@Composable
fun StatsScreen(
    onBack: () -> Unit,
    viewModel: StatsViewModel = hiltViewModel()
) {
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val apps by viewModel.topApps.collectAsStateWithLifecycle(initialValue = emptyList<AppStatsEntity>())
    val hosts by viewModel.topHosts.collectAsStateWithLifecycle(initialValue = emptyList<HostStatsEntity>())
    val events by viewModel.recent.collectAsStateWithLifecycle(initialValue = emptyList<BlockEventEntity>())
    val colors = adShieldColors

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("screen_stats")
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                Text(
                    text = stringResource(R.string.stats_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.stats_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted
                )
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("stats_chart"),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, colors.cardBorder)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = stringResource(R.string.stats_today, summary.today),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.stats_week, summary.week),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.muted
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    WeeklyBars(series = summary.series)
                }
            }
        }

        item {
            ShieldCard(
                title = stringResource(R.string.stats_apps_title),
                subtitle = stringResource(R.string.stats_apps_subtitle)
            ) {
                if (apps.isEmpty()) {
                    Text(
                        text = stringResource(R.string.stats_apps_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted
                    )
                } else {
                    val max = apps.maxOf { it.blockedCount }.coerceAtLeast(1)
                    for (app in apps) {
                        AppRow(
                            packageName = app.packageName,
                            count = app.blockedCount,
                            fraction = app.blockedCount / max.toFloat()
                        )
                    }
                }
            }
        }

        item {
            ShieldCard(
                title = stringResource(R.string.stats_hosts_title),
                subtitle = stringResource(R.string.stats_hosts_subtitle)
            ) {
                if (hosts.isEmpty()) {
                    Text(
                        text = stringResource(R.string.stats_hosts_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted
                    )
                } else {
                    for (host in hosts) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = host.host,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = host.blockedCount.toString(),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.muted
                            )
                        }
                    }
                }
            }
        }

        item {
            ShieldCard(
                title = stringResource(R.string.stats_log_title),
                subtitle = stringResource(R.string.stats_log_subtitle, events.size)
            ) {
                if (events.isEmpty()) {
                    Text(
                        text = stringResource(R.string.stats_log_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.muted
                    )
                } else {
                    for (event in events.take(40)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(colors.stopped)
                            )
                            Spacer(Modifier.size(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = event.host,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = event.packageName ?: stringResource(R.string.stats_unknown_app),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.muted
                                )
                            }
                            Text(
                                text = event.timestamp.timeOnly(),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted
                            )
                        }
                    }
                }
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { viewModel.clearAll() },
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = stringResource(R.string.stats_clear),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.stopped,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun AppRow(packageName: String, count: Int, fraction: Float) {
    val colors = adShieldColors
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = packageName,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = colors.muted
            )
        }
        Spacer(Modifier.height(6.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(6.dp)) {
            drawRoundRect(
                color = Color.Gray.copy(alpha = 0.18f),
                size = Size(size.width, size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
            )
            drawRoundRect(
                color = Color(0xFF5CE1A6),
                size = Size((size.width * fraction).coerceAtLeast(6f), size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
            )
        }
    }
}

/** Seven daily bars, drawn by hand: no chart library for one small graph. */
@Composable
private fun WeeklyBars(series: List<DailyStatsEntity>) {
    val colors = adShieldColors
    val byDay = series.associateBy { it.day }
    val formatter = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
    val values = (6 downTo 0).map { offset ->
        val day = formatter.format(java.util.Date(System.currentTimeMillis() - offset * 86_400_000L))
        byDay[day]?.blockedCount ?: 0
    }
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    Canvas(modifier = Modifier.fillMaxWidth().height(110.dp)) {
        val count = values.size.coerceAtLeast(1)
        val gap = size.width * 0.03f
        val barWidth = (size.width - gap * (count - 1)) / count
        values.forEachIndexed { index, value ->
            val height = (size.height - 8f) * (value / max.toFloat()).coerceIn(0.04f, 1f)
            val left = index * (barWidth + gap)
            drawRoundRect(
                color = if (value == 0) Color.Gray.copy(alpha = 0.16f) else Color(0xFFE0B355),
                topLeft = Offset(left, size.height - height),
                size = Size(barWidth, height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 3f)
            )
        }
    }
}

private fun Long.timeOnly(): String {
    val formatter = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
    return formatter.format(java.util.Date(this))
}
