package com.magdytawfik.adshield.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.magdytawfik.adshield.data.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Brings protection back after a reboot or an app update, but only when the user had it on and the
 * VPN consent is still granted. Without consent the app posts a notification that opens it instead
 * of failing silently.
 */
class BootReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface BootEntryPoint {
        fun settingsRepository(): SettingsRepository
        fun vpnController(): VpnController
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val pending = goAsync()
        val entryPoint = EntryPointAccessors.fromApplication(context, BootEntryPoint::class.java)
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val settings = entryPoint.settingsRepository().settings.first()
                if (!settings.startOnBoot || !settings.protectionEnabled) return@launch
                val controller = entryPoint.vpnController()
                if (controller.hasConsent()) {
                    controller.start()
                } else {
                    Notifications.stopped(context, revoked = false)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
