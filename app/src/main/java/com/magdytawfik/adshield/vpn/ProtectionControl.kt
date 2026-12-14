package com.magdytawfik.adshield.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat

/**
 * One place that turns protection on and off for the surfaces outside the app: the Quick Settings
 * tile and the home-screen widget. Both go through here so they cannot disagree with the service.
 */
object ProtectionControl {

    const val ACTION_STATE_CHANGED = "com.magdytawfik.adshield.action.PROTECTION_STATE_CHANGED"

    /** Non-null when the system still needs the user to approve the VPN. */
    fun consentIntent(context: Context): Intent? = try {
        VpnService.prepare(context)
    } catch (error: Exception) {
        null
    }

    fun isOn(): Boolean = when (VpnStatus.snapshot.value.state) {
        VpnStatus.State.RUNNING, VpnStatus.State.CONNECTING -> true
        else -> false
    }

    fun start(context: Context) {
        val intent = Intent(context, AdShieldVpnService::class.java)
            .setAction(AdShieldVpnService.ACTION_START)
        ContextCompat.startForegroundService(context, intent)
        notifyStateChanged(context)
    }

    fun stop(context: Context) {
        val intent = Intent(context, AdShieldVpnService::class.java)
            .setAction(AdShieldVpnService.ACTION_STOP)
        runCatching { context.startService(intent) }
        VpnStatus.set(VpnStatus.State.STOPPED)
        notifyStateChanged(context)
    }

    /** Flips protection and returns the new state. */
    fun toggle(context: Context): Boolean {
        if (isOn()) {
            stop(context)
            return false
        }
        start(context)
        return true
    }

    /** Tells the tile and the widget that the state changed, so both redraw. */
    fun notifyStateChanged(context: Context) {
        runCatching {
            context.sendBroadcast(
                Intent(ACTION_STATE_CHANGED).setPackage(context.packageName)
            )
        }
    }
}
