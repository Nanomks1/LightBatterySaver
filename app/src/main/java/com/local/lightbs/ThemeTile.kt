package com.local.lightbs

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class ThemeTile : TileService() {
    override fun onStartListening() {
        refresh()
    }

    override fun onClick() {
        val target = if (Core.isSystemDarkNow(this)) Core.ThemeMode.LIGHT else Core.ThemeMode.DARK
        Thread {
            Core.setSystemTheme(target, requestIfNeeded = false)
            try {
                Thread.sleep(150)
            } catch (_: InterruptedException) {
            }
            Handler(Looper.getMainLooper()).post { refresh() }
        }.start()
    }

    private fun refresh() {
        val t = qsTile ?: return
        val darkNow = Core.isSystemDarkNow(this)
        val ready = Core.isShizukuRunning() && Core.hasShizukuPermission()
        t.label = "System Theme"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            t.subtitle = when {
                !ready -> "Start Porter"
                darkNow -> "Dark"
                else -> "Light"
            }
        }
        t.state = if (darkNow) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.updateTile()
    }
}