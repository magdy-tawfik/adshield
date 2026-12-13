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
}
