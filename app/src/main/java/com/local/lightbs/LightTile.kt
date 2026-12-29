package com.local.lightbs

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class LightTile : TileService() {
    private var iconSun: Icon? = null
    private var iconMoon: Icon? = null

    override fun onStartListening() {
        val hasPerm = Core.hasPermission(this)
        val active = if (hasPerm) Core.isLightAllowed(this) else false
        applyTile(hasPerm = hasPerm, active = active, saverHint = false)
    }

    override fun onClick() {
        if (!Core.hasPermission(this)) {
            applyTile(hasPerm = false, active = false, saverHint = false)
            Core.openAppFromTile(this)
            return
        }
        val target = !Core.isLightAllowed(this)
        val result = Core.setLightAllowed(this, target, requestIfNeeded = false, notifyTile = false)
        val nowActive = if (result.ok) target else Core.isLightAllowed(this)
        val saverOn = result.ok && Core.isBatterySaverOn(this)
        applyTile(hasPerm = true, active = nowActive, saverHint = saverOn)
    }

    private fun applyTile(hasPerm: Boolean, active: Boolean, saverHint: Boolean) {
        val t = qsTile ?: return
        t.label = getString(R.string.tile_light_label)
        t.icon = if (active || !hasPerm) {
            iconSun ?: Icon.createWithResource(this, R.drawable.ic_tile_sun).also { iconSun = it }
        } else {
            iconMoon ?: Icon.createWithResource(this, R.drawable.ic_tile_moon).also { iconMoon = it }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            t.subtitle = when {
                !hasPerm -> getString(R.string.tile_light_open_app)
                saverHint -> getString(R.string.tile_light_toggle_saver)
                active -> getString(R.string.tile_light_allowed)
                else -> getString(R.string.tile_light_default)
            }
        }
        t.state = if (hasPerm && active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.updateTile()
    }
}