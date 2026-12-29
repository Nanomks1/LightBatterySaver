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

    private var iconSun: Icon? = null
    private var iconMoon: Icon? = null

    @Volatile
    private var stateLoaded = false
    @Volatile
    private var cachedHasPerm = false
    @Volatile
    private var cachedActive = false

    override fun onStartListening() {
        val appCtx = applicationContext
        Core.exec.execute {
            val hasPerm = Core.hasPermission(appCtx)
            val active = if (hasPerm) Core.isLightAllowed(appCtx) else false
            cachedHasPerm = hasPerm
            cachedActive = active
            stateLoaded = true
            mainHandler.post { applyTile(hasPerm, active, saverHint = false) }
        }
    }

    override fun onClick() {
        if (stateLoaded && !cachedHasPerm) {
            Core.openAppFromTile(this)
            return
        }
        if (!inFlight.compareAndSet(false, true)) return

        val appCtx = applicationContext
        val knownState = stateLoaded
        val optimisticTarget = !cachedActive
        if (knownState) {
            cachedActive = optimisticTarget
            applyTile(hasPerm = true, active = optimisticTarget, saverHint = false)
        }

        Core.exec.execute {
            try {
                val hasPerm = Core.hasPermission(appCtx)
                if (!hasPerm) {
                    cachedHasPerm = false
                    cachedActive = false
                    stateLoaded = true
                    mainHandler.post {
                        applyTile(hasPerm = false, active = false, saverHint = false)
                        Core.openAppFromTile(this)
                    }
                    return@execute
                }

                val target = if (knownState) optimisticTarget else !Core.isLightAllowed(appCtx)
                val result = Core.setLightAllowed(appCtx, target, requestIfNeeded = false, notifyTile = false)
                val nowActive = if (result.ok) target else Core.isLightAllowed(appCtx)
                val saverOn = result.ok && Core.isBatterySaverOn(appCtx)
                cachedHasPerm = true
                cachedActive = nowActive
                stateLoaded = true

                if (!knownState || nowActive != optimisticTarget || saverOn) {
                    mainHandler.post {
                        applyTile(hasPerm = true, active = nowActive, saverHint = saverOn)
                    }
                }
            } finally {
                inFlight.set(false)
            }
        }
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