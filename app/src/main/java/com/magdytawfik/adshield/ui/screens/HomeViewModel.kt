package com.magdytawfik.adshield.ui.screens

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.magdytawfik.adshield.data.AppSettings
import com.magdytawfik.adshield.data.SettingsRepository
import com.magdytawfik.adshield.data.StatsRepository
import com.magdytawfik.adshield.lists.ListRepository
import com.magdytawfik.adshield.vpn.VpnController
import com.magdytawfik.adshield.vpn.VpnStatus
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

    private val _weekBlocked = MutableStateFlow(0)
    val weekBlocked: StateFlow<Int> = _weekBlocked.asStateFlow()

    init {
        refreshTotals()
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
        if (granted) startNow()
    }

    private fun startNow() {
        vpn.start()
        viewModelScope.launch { settings.setProtectionEnabled(true) }
    }

    fun refreshLists() {
        viewModelScope.launch { lists.refreshAll(force = true) }
    }
}
