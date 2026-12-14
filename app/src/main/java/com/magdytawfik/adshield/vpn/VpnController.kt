package com.magdytawfik.adshield.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import com.magdytawfik.adshield.data.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Starts, stops and restarts the tunnel, and answers "do we still need the system consent dialog".
 *
 * Every path that changes the tunnel goes through here so the saved "protection enabled" flag and
 * the running service can never disagree for long.
 */
@Singleton
class VpnController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository
) {

    /** Non-null when the system still needs the user to approve the VPN. */
    fun consentIntent(): Intent? = try {
        VpnService.prepare(context)
    } catch (error: Exception) {
        null
    }

    fun hasConsent(): Boolean = consentIntent() == null

    fun start() {
        val intent = Intent(context, AdShieldVpnService::class.java).setAction(AdShieldVpnService.ACTION_START)
        ContextCompat.startForegroundService(context, intent)
    }

    fun stop() {
        val intent = Intent(context, AdShieldVpnService::class.java).setAction(AdShieldVpnService.ACTION_STOP)
        runCatching { context.startService(intent) }
        VpnStatus.set(VpnStatus.State.STOPPED)
    }

    /** Re-establishes the tunnel after a change that the Builder has to apply (split tunneling). */
    fun restart() {
        val intent = Intent(context, AdShieldVpnService::class.java).setAction(AdShieldVpnService.ACTION_RESTART)
        ContextCompat.startForegroundService(context, intent)
    }

    fun isRunning(): Boolean = VpnStatus.snapshot.value.state == VpnStatus.State.RUNNING

    /** Waits, bounded, until the local filter reports it is really up. */
    suspend fun awaitRunning(timeoutMs: Long = 20_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val state = VpnStatus.snapshot.value.state
            if (state == VpnStatus.State.RUNNING) return true
            if (state == VpnStatus.State.ERROR) return false
            kotlinx.coroutines.delay(200)
        }
        return false
    }

    suspend fun awaitStopped(timeoutMs: Long = 10_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (VpnStatus.snapshot.value.state == VpnStatus.State.STOPPED) return true
            kotlinx.coroutines.delay(200)
        }
        return false
    }

    /**
     * Whether the device currently has a VPN network at all, whoever owns it.
     *
     * Used only to wait for our own service to release the slot; nothing here stops or touches a
     * VPN that is not ours. If one is still there after our service reports stopped, it belongs to
     * something else and the app says so instead of interfering.
     */
    fun anyVpnActive(): Boolean = try {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
        val network = manager?.activeNetwork ?: return false
        manager.getNetworkCapabilities(network)?.hasTransport(
            android.net.NetworkCapabilities.TRANSPORT_VPN
        ) == true
    } catch (error: Exception) {
        false
    }

    /** Bounded wait for the device to be free of any VPN network. */
    suspend fun awaitNoVpnNetwork(timeoutMs: Long = 8_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!anyVpnActive()) return true
            kotlinx.coroutines.delay(250)
        }
        return !anyVpnActive()
    }

    /** For a failure report: what the filter and the system consent state look like right now. */
    fun diagnostics(): String =
        "localState=${VpnStatus.snapshot.value.state} prepare=${consentIntent() != null} message=${VpnStatus.snapshot.value.message}" 
}
