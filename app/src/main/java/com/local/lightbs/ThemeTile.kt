package com.local.lightbs

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import java.util.concurrent.atomic.AtomicBoolean

class ThemeTile : TileService() {
    private val inFlight = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var cachedReady = false
    @Volatile
    private var lastKnownMode: Core.ThemeMode? = null
    @Volatile
    private var cachedForcedDarkBySaver = false
    @Volatile
    private var cachedDarkNow = false
    @Volatile
    private var lastTapMs = 0L

    override fun onStartListening() {
        val appCtx = applicationContext
        Core.exec.execute {
            val ready = Core.isShizukuRunning() && Core.hasShizukuPermission()
            val mode = Core.currentThemeMode(appCtx)
            val forcedDark = Core.isDarkModeForcedBySaver(appCtx)
            val darkNow = Core.isSystemDarkNow(appCtx)
            cachedReady = ready
            lastKnownMode = mode
            cachedForcedDarkBySaver = forcedDark
            cachedDarkNow = darkNow
            val blocked = mode == Core.ThemeMode.LIGHT && forcedDark
            val dark = isEffectiveDark(mode, blocked, darkNow)
            mainHandler.post { applyTile(ready, dark, busy = false, blockedBySaver = blocked) }
        }
    }

    override fun onClick() {
        if (!cachedReady) {
            Core.openAppFromTile(this)
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastTapMs < TAP_COOLDOWN_MS) return
        lastTapMs = now

        val blockedCurrent = lastKnownMode == Core.ThemeMode.LIGHT && cachedForcedDarkBySaver
        val currentDark = isEffectiveDark(lastKnownMode, blockedCurrent, cachedDarkNow)
        val target = if (currentDark) Core.ThemeMode.LIGHT else Core.ThemeMode.DARK

        // Skip the trampoline on lockscreen to avoid waking or flashing an activity.
        if (isLocked) {
            if (!inFlight.compareAndSet(false, true)) return
            val appCtx = applicationContext
            applyTile(ready = true, dark = currentDark, busy = true, blockedBySaver = false)
            Core.exec.execute {
                try {
                    val res = Core.setSystemTheme(appCtx, target, requestIfNeeded = false)
                    val forcedDark = Core.isDarkModeForcedBySaver(appCtx)
                    val darkNow = Core.isSystemDarkNow(appCtx)
                    cachedForcedDarkBySaver = forcedDark
                    cachedDarkNow = darkNow
                    val blocked = res.ok && target == Core.ThemeMode.LIGHT && forcedDark
                    if (res.ok) lastKnownMode = target
                    val effectiveDark = isEffectiveDark(lastKnownMode, blocked, darkNow)
                    mainHandler.post { applyTile(ready = true, dark = effectiveDark, busy = false, blockedBySaver = blocked) }
                } finally {
                    inFlight.set(false)
                }
            }
            return
        }

        val blockedNext = target == Core.ThemeMode.LIGHT && cachedForcedDarkBySaver
        lastKnownMode = target
        cachedDarkNow = isEffectiveDark(target, blockedNext, cachedDarkNow)
        applyTile(ready = true, dark = cachedDarkNow, busy = true, blockedBySaver = blockedNext)
        launchTrampoline(target)
    }

    @Suppress("DEPRECATION")
    private fun launchTrampoline(target: Core.ThemeMode) {
        val intent = Intent(this, ThemeTrampolineActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            putExtra(ThemeTrampolineActivity.EXTRA_MODE, target.name)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                TRAMPOLINE_REQ_CODE,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pi)
        } else {
            startActivityAndCollapse(intent)
        }
    }

    private fun isEffectiveDark(mode: Core.ThemeMode?, blockedBySaver: Boolean, fallbackDark: Boolean): Boolean = when {
        blockedBySaver -> true
        mode == Core.ThemeMode.DARK -> true
        mode == Core.ThemeMode.LIGHT -> false
        else -> fallbackDark
    }

    private fun applyTile(ready: Boolean, dark: Boolean, busy: Boolean, blockedBySaver: Boolean) {
        val t = qsTile ?: return
        t.label = getString(R.string.tile_theme_label)
        t.icon = Icon.createWithResource(this, if (dark) R.drawable.ic_moon else R.drawable.ic_sun)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            t.subtitle = when {
                busy -> getString(R.string.theme_switching)
                !ready -> getString(R.string.tile_theme_start_porter)
                blockedBySaver -> getString(R.string.tile_theme_blocked)
                dark -> getString(R.string.theme_dark)
                else -> getString(R.string.theme_light)
            }
        }
        t.state = if (ready && dark) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.updateTile()
    }

    companion object {
        private const val TRAMPOLINE_REQ_CODE = 201
        private const val TAP_COOLDOWN_MS = 600L
    }
}