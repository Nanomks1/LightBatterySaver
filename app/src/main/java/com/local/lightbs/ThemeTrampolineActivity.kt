package com.local.lightbs

import android.app.Activity
import android.os.Build
import android.os.Bundle
import java.util.concurrent.TimeUnit

class ThemeTrampolineActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        disableTransitions()
        super.onCreate(savedInstanceState)

        val modeName = intent?.getStringExtra(EXTRA_MODE)
        val mode = Core.ThemeMode.values().firstOrNull { it.name == modeName }
        val appCtx = applicationContext

        if (mode != null) {
            // Delay lets Quick Settings finish collapsing before SystemUI reloads uiMode.
            Core.exec.schedule({
                Core.setSystemTheme(appCtx, mode, requestIfNeeded = false)
                Core.requestTileRefresh(appCtx, ThemeTile::class.java)
            }, COLLAPSE_SETTLE_MS, TimeUnit.MILLISECONDS)
        }

        finish()
        disableTransitions()
    }

    override fun finish() {
        super.finish()
        disableTransitions()
    }

    private fun disableTransitions() {
        window?.setWindowAnimations(0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        const val EXTRA_MODE = "target_mode"
        private const val COLLAPSE_SETTLE_MS = 220L
    }
}
