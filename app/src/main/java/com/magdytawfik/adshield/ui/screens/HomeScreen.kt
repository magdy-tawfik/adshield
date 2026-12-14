package com.magdytawfik.adshield.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.magdytawfik.adshield.R
import com.magdytawfik.adshield.data.AppSettings
import com.magdytawfik.adshield.ui.components.IconBadge
import com.magdytawfik.adshield.ui.components.KeyValueRow
import com.magdytawfik.adshield.ui.components.MetricBlock
import com.magdytawfik.adshield.ui.components.ShieldCard
import com.magdytawfik.adshield.ui.components.ShieldGauge
import com.magdytawfik.adshield.ui.components.StatusPill
import com.magdytawfik.adshield.ui.theme.adShieldColors
import com.magdytawfik.adshield.vpn.VpnStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    onOpenLists: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenWireGuard: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val vpnState by viewModel.vpnState.collectAsStateWithLifecycle()
    val listState by viewModel.listState.collectAsStateWithLifecycle()
    val todayBlocked by viewModel.todayBlocked.collectAsStateWithLifecycle()
    val weekBlocked by viewModel.weekBlocked.collectAsStateWithLifecycle()
    val consentRequest by viewModel.consentRequest.collectAsStateWithLifecycle()
    val colors = adShieldColors

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.onConsentResult(result.resultCode == android.app.Activity.RESULT_OK)
    }

    LaunchedEffect(Unit) { viewModel.refreshTotals() }

    LaunchedEffect(consentRequest) {
        consentRequest?.let { launcher.launch(it) }
    }

    val running = vpnState.state == VpnStatus.State.RUNNING
    val tunnelMode = settings.tunnelMode
    val wireGuard by viewModel.wireGuardState.collectAsStateWithLifecycle()
    val modeError by viewModel.modeError.collectAsStateWithLifecycle()
    val needsConfig by viewModel.needsConfig.collectAsStateWithLifecycle()
    val traffic by viewModel.traffic.collectAsStateWithLifecycle()
    val wgUp = wireGuard.state == com.magdytawfik.adshield.vpn.WireGuardTunnel.State.UP
    val modeRunning = if (tunnelMode == AppSettings.TUNNEL_VPN) wgUp else running
    val statusColor = when (vpnState.state) {
        VpnStatus.State.RUNNING -> colors.running
        VpnStatus.State.CONNECTING -> colors.warning
        VpnStatus.State.ERROR -> colors.stopped
        VpnStatus.State.STOPPED -> colors.stopped
    }
    val statusText = when (vpnState.state) {
        VpnStatus.State.RUNNING -> stringResource(R.string.status_running)
        VpnStatus.State.CONNECTING -> stringResource(R.string.status_connecting)
        VpnStatus.State.ERROR -> stringResource(R.string.status_error)
        VpnStatus.State.STOPPED -> stringResource(R.string.status_stopped)
    }

    // The tunnel comes up before the compiled lists finish building. Calling that "protection is
    // on" would be a claim the app cannot back yet, so the gap has its own state.
    val rulesReady = listState.blockedDomains > 0
    val modeStatus = when {
        tunnelMode == AppSettings.TUNNEL_LOCAL && running && !rulesReady ->
            stringResource(R.string.status_loading_rules)
        tunnelMode == AppSettings.TUNNEL_VPN && wgUp &&
            traffic != com.magdytawfik.adshield.vpn.WireGuardTunnel.Traffic.FLOWING ->
            stringResource(R.string.vpn_waiting_traffic)
        tunnelMode == AppSettings.TUNNEL_VPN && wgUp -> stringResource(R.string.vpn_state_up)
        tunnelMode == AppSettings.TUNNEL_VPN &&
            wireGuard.state == com.magdytawfik.adshield.vpn.WireGuardTunnel.State.CONNECTING ->
            stringResource(R.string.status_connecting)
        tunnelMode == AppSettings.TUNNEL_VPN -> stringResource(R.string.vpn_state_down)
        else -> statusText
    }

    // The dial fills as today's count approaches a soft target, so the number has a shape.
    val gaugeProgress = (todayBlocked / 600f).coerceIn(0.05f, 1f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("screen_home")
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_wordmark),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.home_tagline),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted
                )
            }
            StatusPill(text = statusText, color = statusColor)
        }

        // The resolver names the endpoint it could not reach, so a broken custom server is
        // visible instead of looking like "ads are suddenly getting through".
        vpnState.resolverFailure?.let { failure ->
            Spacer(Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.stopped.copy(alpha = 0.12f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("resolver_warning")
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = stringResource(R.string.home_resolver_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.stopped
                    )
                    Text(
                        text = failure,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.stopped
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(286.dp)
                .testTag("gauge")
                .clip(RoundedCornerShape(34.dp))
                .clickable { viewModel.toggleProtection() },
            contentAlignment = Alignment.Center
        ) {
            ShieldGauge(
                progress = if (running) gaugeProgress else 0f,
                active = running,
                primaryText = todayBlocked.toString(),
                secondaryText = stringResource(R.string.home_blocked_today),
                modifier = Modifier.fillMaxSize()
            )
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(if (running) R.string.home_tap_to_stop else R.string.home_tap_to_start),
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.cardBorder)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricBlock(
                    value = weekBlocked.toString(),
                    label = stringResource(R.string.home_week),
                    modifier = Modifier.weight(1f)
                )
                MetricBlock(
                    value = vpnState.queriesTotal.toString(),
                    label = stringResource(R.string.home_queries),
                    modifier = Modifier.weight(1f)
                )
                MetricBlock(
                    value = listState.blockedDomains.compact(),
                    label = stringResource(R.string.home_domains),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // The VPN as a tool with its own switch. It is the same tunnel the dial controls, but
        // named: he asked for a VPN button, and hiding it inside the dial made it look like the
        // app had none. The note is part of the card on purpose -- a switch labelled VPN that does
        // not say what it does would let him believe his traffic is hidden, and it is not.
        // Two modes, named apart at the label level: local protection filters DNS on the phone,
        // VPN mode is a WireGuard tunnel the user brings a config for. Only one can hold the
        // system VPN slot, so the card switches between them instead of stacking them.
        ShieldCard(modifier = Modifier.testTag("vpn_card")) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconBadge(
                    icon = Icons.Filled.Lock,
                    tint = if (modeRunning) colors.running else colors.muted
                )
                Spacer(Modifier.size(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.vpn_card_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = modeStatus,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (modeRunning) colors.running else colors.muted
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                ModeOption(
                    label = stringResource(R.string.mode_local),
                    selected = tunnelMode == AppSettings.TUNNEL_LOCAL,
                    tag = "mode_local",
                    modifier = Modifier.weight(1f)
                ) { viewModel.setTunnelMode(AppSettings.TUNNEL_LOCAL) }
                Spacer(Modifier.size(8.dp))
                ModeOption(
                    label = stringResource(R.string.mode_vpn),
                    selected = tunnelMode == AppSettings.TUNNEL_VPN,
                    tag = "mode_vpn",
                    modifier = Modifier.weight(1f)
                ) { viewModel.setTunnelMode(AppSettings.TUNNEL_VPN) }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(
                    if (tunnelMode == AppSettings.TUNNEL_VPN) R.string.vpn_note_vpn else R.string.vpn_card_note
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.muted
            )
            if (needsConfig || (tunnelMode == AppSettings.TUNNEL_VPN && settings.wireGuardConfig.isBlank())) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.vpn_missing_config),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.warning
                )
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    modifier = Modifier
                        .testTag("open_wireguard")
                        .clickable { onOpenWireGuard() }
                ) {
                    Text(
                        text = stringResource(R.string.vpn_import_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
            val problem = modeError ?: wireGuard.message
            if (problem != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = problem,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.stopped
                )
            }
        }

        ShieldCard(
            title = stringResource(R.string.home_lists_title),
            subtitle = stringResource(
                R.string.home_lists_subtitle,
                listState.loadedLists,
                listState.blockedDomains.compact()
            ),
            trailing = {
                if (listState.updating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { viewModel.refreshLists() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.action_refresh),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        ) {
            KeyValueRow(
                label = stringResource(R.string.home_last_update),
                value = listState.lastUpdateMillis.formatDate()
            )
            KeyValueRow(
                label = stringResource(R.string.home_rules),
                value = listState.rules.compact()
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.home_open_lists),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onOpenLists() }
                    .padding(vertical = 6.dp),
                textAlign = TextAlign.Start
            )
        }

        Spacer(Modifier.height(14.dp))

        ShieldCard(
            title = stringResource(R.string.home_apps_title),
            subtitle = stringResource(R.string.home_apps_subtitle)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpenStats() }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.home_apps_link),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.home_apps_link_sub),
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

        Spacer(Modifier.height(18.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.cardBorder)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricBlock(
                    value = weekBlocked.toString(),
                    label = stringResource(R.string.home_week),
                    modifier = Modifier.weight(1f)
                )
                MetricBlock(
                    value = vpnState.queriesTotal.toString(),
                    label = stringResource(R.string.home_queries),
                    modifier = Modifier.weight(1f)
                )
                MetricBlock(
                    value = listState.blockedDomains.compact(),
                    label = stringResource(R.string.home_domains),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        ShieldCard(
            title = stringResource(R.string.home_lists_title),
            subtitle = stringResource(
                R.string.home_lists_subtitle,
                listState.loadedLists,
                listState.blockedDomains.compact()
            ),
            trailing = {
                if (listState.updating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { viewModel.refreshLists() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.action_refresh),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        ) {
            KeyValueRow(
                label = stringResource(R.string.home_last_update),
                value = listState.lastUpdateMillis.formatDate()
            )
            KeyValueRow(
                label = stringResource(R.string.home_rules),
                value = listState.rules.compact()
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.home_open_lists),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onOpenLists() }
                    .padding(vertical = 6.dp),
                textAlign = TextAlign.Start
            )
        }

        Spacer(Modifier.height(14.dp))

        ShieldCard(
            title = stringResource(R.string.home_apps_title),
            subtitle = stringResource(R.string.home_apps_subtitle)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpenStats() }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.home_apps_link),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.home_apps_link_sub),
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

        Spacer(Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.home_footer),
            style = MaterialTheme.typography.labelSmall,
            color = colors.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(24.dp))
    }
}

internal fun Int.compact(): String = when {
    this >= 1_000_000 -> String.format(Locale.US, "%.1fM", this / 1_000_000f)
    this >= 1_000 -> String.format(Locale.US, "%.0fk", this / 1_000f)
    else -> this.toString()
}

internal fun Long.formatDate(): String {
    if (this <= 0L) return "—"
    val formatter = SimpleDateFormat("d MMM · HH:mm", Locale("ar"))
    return formatter.format(Date(this))
}

/** One half of the mode selector: a tappable surface that shows which mode is active. */
@Composable
private fun ModeOption(
    label: String,
    selected: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = adShieldColors
    Surface(
        modifier = modifier
            .testTag(tag)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.small,
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else colors.cardBorder
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.primary else colors.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp)
        )
    }
}
