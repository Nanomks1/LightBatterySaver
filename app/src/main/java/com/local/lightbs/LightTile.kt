package com.local.lightbs

import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import java.util.concurrent.atomic.AtomicBoolean

class LightTile : TileService() {
    private val inFlight = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onStartListening() {
        refresh(busy = false)
    }

    override fun onClick() {
        val ctx = applicationContext
        if (!Core.hasPermission(ctx)) {
            Core.openAppFromTile(this)
            return
        }
        if (!inFlight.compareAndSet(false, true)) return

        val target = !Core.isLightAllowed(ctx)
        refresh(busy = true)
        Thread {
            try {
                Core.setLightAllowed(ctx, target, requestIfNeeded = false)
            } finally {
                inFlight.set(false)
                mainHandler.post { refresh(busy = false) }
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    private fun refresh(busy: Boolean) {
        val t = qsTile ?: return
        val hasPerm = Core.hasPermission(this)
        val active = Core.isLightAllowed(this)
        t.label = getString(R.string.tile_light_label)
        t.icon = Icon.createWithResource(this, if (active || !hasPerm) R.drawable.ic_sun else R.drawable.ic_moon)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            t.subtitle = when {
                busy -> getString(R.string.tile_light_updating)
                !hasPerm -> getString(R.string.tile_light_open_app)
                active -> getString(R.string.tile_light_allowed)
                else -> getString(R.string.tile_light_default)
            }
        }
        t.state = when {
            !hasPerm -> Tile.STATE_INACTIVE
            active -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        t.updateTile()
    }
}