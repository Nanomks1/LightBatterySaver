package com.local.lightbs

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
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
        if (!Core.hasPermission(ctx)) {
            openApp()
            return
        }
        val target = !Core.isLightAllowed(ctx)
        Thread {
            Core.setLightAllowed(ctx, target, requestIfNeeded = false)
            Handler(Looper.getMainLooper()).post { refresh() }
        }.start()
    }

    private fun refresh() {
        val t = qsTile ?: return
        val hasPerm = Core.hasPermission(this)
        val active = Core.isLightAllowed(this)
        t.label = "Light in Saver"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            t.subtitle = when {
                !hasPerm -> "Open app"
                active -> "Allowed"
                else -> "Default"
            }
        }
        t.state = when {
            !hasPerm -> Tile.STATE_INACTIVE
            active -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        t.updateTile()
    }

    @Suppress("DEPRECATION")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pi)
        } else {
            startActivityAndCollapse(intent)
        }
    }
}