package com.magdytawfik.adshield.vpn

import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.magdytawfik.adshield.R

/**
 * The protection switch in the Quick Settings panel: one tap turns the tunnel on or off and the
 * tile itself shows which state it is in.
 */
class AdShieldTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        if (ProtectionControl.isOn()) {
            ProtectionControl.stop(this)
        } else {
            val consent = ProtectionControl.consentIntent(this)
            if (consent != null) {
                // First time on this device: the system has to ask, and the tile is the only
                // surface here, so open that prompt instead of failing silently.
                consent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startActivityAndCollapse(
                        android.app.PendingIntent.getActivity(
                            this,
                            0,
                            consent,
                            android.app.PendingIntent.FLAG_IMMUTABLE or
                                android.app.PendingIntent.FLAG_UPDATE_CURRENT
                        )
                    )
                } else {
                    @Suppress("DEPRECATION")
                    startActivityAndCollapse(consent)
                }
            } else {
                ProtectionControl.start(this)
            }
        }
        refresh()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val on = ProtectionControl.isOn()
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.app_name)
        tile.subtitle = getString(if (on) R.string.tile_on else R.string.tile_off)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_shield)
        tile.updateTile()
    }
}
