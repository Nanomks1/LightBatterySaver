package com.local.lightbs

import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import java.util.concurrent.atomic.AtomicBoolean

class ThemeTile : TileService() {
    private val inFlight = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastKnownMode: Core.ThemeMode? = null

    override fun onStartListening() {
        lastKnownMode = Core.currentThemeMode(this)
        refresh(busy = false, blockedBySaver = false)
    }

    override fun onClick() {
        val ctx = applicationContext
        if (!Core.isShizukuRunning() || !Core.hasShizukuPermission()) {
            Core.openAppFromTile(this)
            return
        }
        if (!inFlight.compareAndSet(false, true)) return

        val currentDark = when (lastKnownMode ?: Core.currentThemeMode(ctx)) {
            Core.ThemeMode.DARK -> true
            Core.ThemeMode.LIGHT -> false
            else -> Core.isSystemDarkNow(ctx)
        }
        val target = if (currentDark) Core.ThemeMode.LIGHT else Core.ThemeMode.DARK

        refresh(busy = true, blockedBySaver = false)
        Thread {
            var blocked = false
            try {
                val res = Core.setSystemTheme(ctx, target, requestIfNeeded = false)
                if (res.ok) {
                    lastKnownMode = target
                    blocked = target == Core.ThemeMode.LIGHT && Core.isDarkModeForcedBySaver(ctx)
                }
            } finally {
                inFlight.set(false)
                mainHandler.post {
                    refresh(busy = false, blockedBySaver = blocked)
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    private fun refresh(busy: Boolean, blockedBySaver: Boolean) {
        val t = qsTile ?: return
        val ready = Core.isShizukuRunning() && Core.hasShizukuPermission()
        val effectiveDark = when {
            blockedBySaver -> true
            lastKnownMode == Core.ThemeMode.DARK -> true
            lastKnownMode == Core.ThemeMode.LIGHT -> false
            else -> Core.isSystemDarkNow(this)
        }

        t.label = getString(R.string.tile_theme_label)
        t.icon = Icon.createWithResource(this, if (effectiveDark) R.drawable.ic_moon else R.drawable.ic_sun)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            t.subtitle = when {
                busy -> getString(R.string.theme_switching)
                !ready -> getString(R.string.tile_theme_start_porter)
                blockedBySaver -> getString(R.string.tile_theme_blocked)
                effectiveDark -> getString(R.string.theme_dark)
                else -> getString(R.string.theme_light)
            }
        }
        t.state = if (ready && effectiveDark) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.updateTile()
    }
}