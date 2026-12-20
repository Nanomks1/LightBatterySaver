package com.local.lightbs

import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class LightTile : TileService() {

    override fun onStartListening() {
        refresh()
    }

    override fun onClick() {
        val ctx = applicationContext
        val target = !Core.isActive(ctx)
        Thread {
            Core.set(ctx, target)
            Handler(Looper.getMainLooper()).post { refresh() }
        }.start()
    }

    private fun refresh() {
        val t = qsTile ?: return
        t.label = "Light in Saver"
        t.state = if (Core.isActive(this)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.updateTile()
    }
}
