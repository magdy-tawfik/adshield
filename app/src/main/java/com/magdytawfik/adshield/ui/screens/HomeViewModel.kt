package com.magdytawfik.adshield.ui.screens

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.magdytawfik.adshield.data.AppSettings
import com.magdytawfik.adshield.data.SettingsRepository
import com.magdytawfik.adshield.data.StatsRepository
import com.magdytawfik.adshield.lists.ListRepository
import com.magdytawfik.adshield.vpn.VpnController
import com.magdytawfik.adshield.vpn.VpnStatus
import com.magdytawfik.adshield.vpn.WireGuardTunnel
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val settings: SettingsRepository,
    private val stats: StatsRepository,
    private val lists: ListRepository,
    private val vpn: VpnController
) : ViewModel() {

    val settingsState: StateFlow<AppSettings> = settings.state
    val vpnState: StateFlow<VpnStatus.Snapshot> = VpnStatus.snapshot
    val listState: StateFlow<ListRepository.ListState> = lists.state

    val todayBlocked: StateFlow<Int> = stats.todayBlocked
    val liveBlocked: StateFlow<Long> = stats.liveBlocked

    private val _consentRequest = MutableStateFlow<Intent?>(null)
    val consentRequest: StateFlow<Intent?> = _consentRequest.asStateFlow()

    val wireGuardState: StateFlow<WireGuardTunnel.Snapshot> = WireGuardTunnel.snapshot

    private val _modeError = MutableStateFlow<String?>(null)
    val modeError: StateFlow<String?> = _modeError.asStateFlow()

    /**
     * True after the user asked for VPN mode without a config. The mode itself stays local, so
     * protection keeps running, but the card has to offer the import path instead of leaving the
     * request unanswered.
     */
    private val _traffic = MutableStateFlow(WireGuardTunnel.Traffic.UNKNOWN)
    val traffic: StateFlow<WireGuardTunnel.Traffic> = _traffic.asStateFlow()

    private val _needsConfig = MutableStateFlow(false)
    val needsConfig: StateFlow<Boolean> = _needsConfig.asStateFlow()

    /** Which mode the user asked for while the system consent dialog was in the way. */
    private var pendingMode: String? = null

    private val _weekBlocked = MutableStateFlow(0)
    val weekBlocked: StateFlow<Int> = _weekBlocked.asStateFlow()

    init {
        refreshTotals()
        // "Up" is the library's claim. Whether any byte has come back is the evidence, so it is
        // polled while the tunnel is up and the card shows the difference.
        viewModelScope.launch {
            while (true) {
                _traffic.value = if (WireGuardTunnel.snapshot.value.state == WireGuardTunnel.State.UP) {
                    WireGuardTunnel.traffic()
                } else {
                    WireGuardTunnel.Traffic.UNKNOWN
                }
                kotlinx.coroutines.delay(2_000)
            }
        }
    }

    /**
     * Puts local protection back after a failed switch, and says whether it worked.
     *
     * It calls start() directly and never asks for consent again: a rollback must not pop a
     * consent dialog, and it must not displace whatever VPN is holding the slot. If our own
     * service cannot start because something else is there, this returns false and the card says so.
     */
    private suspend fun restoreLocalProtection(): Boolean {
        vpn.start()
        val up = vpn.awaitRunning()
        settings.setProtectionEnabled(up)
        settings.setTunnelMode(AppSettings.TUNNEL_LOCAL)
        return up
    }

    fun refreshTotals() {
        viewModelScope.launch {
            _weekBlocked.value = stats.blockedThisWeek()
            stats.refreshToday()
        }
    }

    /** One tap on the dial: stop when running, otherwise ask for VPN consent and start. */
    fun toggleProtection() {
        if (vpnState.value.state == VpnStatus.State.RUNNING) {
            vpn.stop()
            viewModelScope.launch { settings.setProtectionEnabled(false) }
            return
        }
        val consent = vpn.consentIntent()
        if (consent != null) {
            _consentRequest.value = consent
        } else {
            startNow()
        }
    }

    fun onConsentResult(granted: Boolean) {
        _consentRequest.value = null
        val mode = pendingMode
        pendingMode = null
        if (!granted) {
            _modeError.value = appContext.getString(com.magdytawfik.adshield.R.string.vpn_error_permission)
            return
        }
        if (mode != null) applyMode(mode) else startNow()
    }

    /**
     * Switches between local protection and the WireGuard tunnel. Only one can hold the system's
     * VPN slot, so the other is always stopped first, and a mode that cannot run is refused with a
     * message instead of being left half on.
     */
    fun setTunnelMode(mode: String) {
        _modeError.value = null
        if (mode == AppSettings.TUNNEL_LOCAL) _needsConfig.value = false
        val consent = vpn.consentIntent()
        if (consent != null) {
            pendingMode = mode
            _consentRequest.value = consent
            return
        }
        applyMode(mode)
    }

    private fun applyMode(mode: String) {
        viewModelScope.launch {
            if (mode == AppSettings.TUNNEL_VPN) {
                val config = settings.current.wireGuardConfig
                if (config.isBlank()) {
                    // The card renders the missing-config banner and the import button from this
                    // flag, so setting an error message as well printed the same sentence twice.
                    _needsConfig.value = true
                    _modeError.value = null
                    return@launch
                }
                _needsConfig.value = false
                vpn.stop()
                vpn.awaitStopped()
                settings.setProtectionEnabled(false)
                // Our own service is stopped. If a VPN network is still present we cannot tell
                // who owns it from here, so the message stays neutral, nothing is stopped, and no
                // consent is requested. It is a wait-and-report, not an accusation.
                if (!vpn.awaitNoVpnNetwork()) {
                    val restored = restoreLocalProtection()
                    _modeError.value = appContext.getString(
                        if (restored) com.magdytawfik.adshield.R.string.vpn_other_active
                        else com.magdytawfik.adshield.R.string.vpn_restore_failed
                    )
                    return@launch
                }
                val connected = WireGuardTunnel.connect(appContext, config)
                if (!connected) {
                    val restored = restoreLocalProtection()
                    _modeError.value = appContext.getString(
                        if (restored) com.magdytawfik.adshield.R.string.vpn_failed_restored
                        else com.magdytawfik.adshield.R.string.vpn_restore_failed
                    )
                    return@launch
                }
            } else {
                // One VPN slot on the device. The tunnel has to be fully down before the filter can
                // take it, so this waits for that with a bound instead of assuming a sleep is
                // enough, and it does not claim protection until the filter says it is up.
                WireGuardTunnel.disconnect()
                if (!WireGuardTunnel.awaitDown() || !vpn.awaitNoVpnNetwork()) {
                    _modeError.value = appContext.getString(com.magdytawfik.adshield.R.string.vpn_slot_busy)
                    return@launch
                }
                vpn.start()
                val up = vpn.awaitRunning()
                settings.setProtectionEnabled(up)
                if (!up) {
                    _modeError.value = appContext.getString(com.magdytawfik.adshield.R.string.vpn_local_failed)
                    return@launch
                }
            }
            settings.setTunnelMode(mode)
        }
    }

    /** Returns null when the config parsed and was saved, otherwise the reason it was refused. */
    fun saveWireGuardConfig(text: String): String? {
        val problem = WireGuardTunnel.validate(text)
        if (problem != null) return problem
        viewModelScope.launch { settings.setWireGuardConfig(text) }
        _needsConfig.value = false
        _modeError.value = null
        return null
    }

    private fun startNow() {
        vpn.start()
        viewModelScope.launch { settings.setProtectionEnabled(true) }
    }

    fun refreshLists() {
        viewModelScope.launch { lists.refreshAll(force = true) }
    }
}
