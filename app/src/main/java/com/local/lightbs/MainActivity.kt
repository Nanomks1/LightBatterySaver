package com.local.lightbs

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import rikka.shizuku.Shizuku
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : Activity() {
    private lateinit var statusPill: TextView
    private lateinit var saverBadge: TextView
    private lateinit var rawValueText: TextView
    private lateinit var msgText: TextView
    private lateinit var heroIcon: ImageView
    private lateinit var lightRow: SwitchRow
    private lateinit var brightnessRow: SwitchRow
    private lateinit var themeStateText: TextView
    private lateinit var themeConflictText: TextView
    private lateinit var openSaverBtn: TextView
    private lateinit var adbContainer: LinearLayout
    private lateinit var shizukuText: TextView
    private lateinit var themeButtons: Map<Core.ThemeMode, TextView>

    private lateinit var permReadyBg: Drawable
    private lateinit var permNeededBg: Drawable
    private lateinit var saverOnBg: Drawable
    private lateinit var saverOffBg: Drawable
    private lateinit var msgInfoBg: Drawable
    private lateinit var msgWarnBg: Drawable
    private lateinit var segmentSelectedBgs: Map<Core.ThemeMode, Drawable>
    private lateinit var segmentIdleBgs: Map<Core.ThemeMode, Drawable>

    private val mainHandler = Handler(Looper.getMainLooper())
    private val actionInFlight = AtomicBoolean(false)
    private val refreshQueued = AtomicBoolean(false)

    private var lastSnapshot: Core.UiSnapshot? = null
    private var lastMsg = ""
    private var lastMsgWarning = false
    private var renderedMsg = ""
    private var renderedMsgWarning = false
    private var renderedThemeMode: Core.ThemeMode? = null
    private var lastDarkNow: Boolean? = null
    private var pendingAction: (() -> Unit)? = null
    private var pendingToken = 0L

    private val refreshRunnable = Runnable {
        refreshQueued.set(false)
        val appCtx = applicationContext
        Core.exec.execute {
            val snap = Core.loadSnapshot(appCtx)
            mainHandler.post {
                if (!isFinishing && !isDestroyed) applySnapshot(snap)
            }
        }
    }

    private data class SwitchRow(
        val container: LinearLayout,
        val toggle: Switch,
        val title: String,
        val subtitle: String
    )

    private val permListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode != Core.SHIZUKU_REQ_CODE) return@OnRequestPermissionResultListener
        val action = pendingAction
        pendingAction = null
        Core.clearBinderCache()
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            val appCtx = applicationContext
            runAsync {
                val grantMsg = if (!Core.hasPermission(appCtx)) {
                    Core.grantViaShizuku(appCtx, false)
                } else {
                    ""
                }
                if (action != null) {
                    action()
                } else {
                    postMessage(grantMsg.ifEmpty { appCtx.getString(R.string.msg_shizuku_approved) }, isWarning = false)
                }
            }
        } else {
            postMessage(getString(R.string.msg_shizuku_denied), isWarning = true)
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        Core.clearBinderCache()
        scheduleRefresh(0L)
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        pendingAction = null
        Core.clearBinderCache()
        scheduleRefresh(0L)
    }

    private val constantsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            scheduleRefresh(OBSERVER_DEBOUNCE_MS)
        }
    }

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            scheduleRefresh(0L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState != null) {
            lastMsg = savedInstanceState.getString(KEY_LAST_MSG, "")
            lastMsgWarning = savedInstanceState.getBoolean(KEY_LAST_MSG_WARNING, false)
        }

        permReadyBg = UiHelpers.rounded(this, c(R.color.success_soft), 99)
        permNeededBg = UiHelpers.rounded(this, c(R.color.danger_soft), 99)
        saverOnBg = UiHelpers.rounded(this, c(R.color.accent_soft), 99)
        saverOffBg = UiHelpers.rounded(this, c(R.color.btn_secondary_bg), 99)
        msgInfoBg = UiHelpers.rounded(this, c(R.color.accent_soft), 10)
        msgWarnBg = UiHelpers.rounded(this, c(R.color.danger_soft), 10)

        val root = ScrollView(this).apply {
            setBackgroundColor(c(R.color.bg))
            isVerticalScrollBarEnabled = false
            isFillViewport = true
            clipToPadding = false
        }

        val frame = FrameLayout(this)
        val content = UiHelpers.MaxWidthLinearLayout(dp(600), this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(20)
            setPaddingRelative(pad, dp(24), pad, dp(32))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val iconWrap = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = UiHelpers.rounded(this@MainActivity, c(R.color.accent_soft), 12)
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        }
        val initialDark = Core.isSystemDarkNow(this)
        lastDarkNow = initialDark
        heroIcon = ImageView(this).apply {
            setImageResource(if (initialDark) R.drawable.ic_moon else R.drawable.ic_sun)
            setColorFilter(c(R.color.accent))
            contentDescription = getString(if (initialDark) R.string.icon_desc_dark else R.string.icon_desc_light)
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
        }
        iconWrap.addView(heroIcon)

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(14)
            }
        }
        titleCol.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 24f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(c(R.color.text_primary))
        })
        titleCol.addView(TextView(this).apply {
            text = getString(R.string.app_subtitle)
            textSize = 13.5f
            setLineSpacing(0f, 1.4f)
            setTextColor(c(R.color.text_secondary))
        })

        header.addView(iconWrap)
        header.addView(titleCol)
        content.addView(header)
        content.addView(UiHelpers.space(this, 20))

        val badgesWrap = UiHelpers.WrapRowLayout(this, dp(8), dp(8))
        statusPill = makeBadge()
        saverBadge = makeBadge()
        badgesWrap.addView(statusPill)
        badgesWrap.addView(saverBadge)
        content.addView(badgesWrap)
        content.addView(UiHelpers.space(this, 10))

        shizukuText = TextView(this).apply {
            textSize = 13f
            setLineSpacing(0f, 1.4f)
            setTextColor(c(R.color.text_secondary))
        }
        content.addView(shizukuText)
        content.addView(UiHelpers.space(this, 6))

        val rawRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val rawLabel = TextView(this).apply {
            text = getString(R.string.raw_constants_label)
            textSize = 12f
            setTextColor(c(R.color.text_secondary))
        }
        rawValueText = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            textDirection = View.TEXT_DIRECTION_LTR
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setLineSpacing(0f, 1.35f)
            setTextIsSelectable(true)
            setTextColor(c(R.color.text_secondary))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(2) }
        }
        rawRow.addView(rawLabel)
        rawRow.addView(rawValueText)
        content.addView(rawRow)

        msgText = TextView(this).apply {
            textSize = 13f
            setLineSpacing(0f, 1.4f)
            visibility = View.GONE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setPaddingRelative(dp(12), dp(10), dp(12), dp(10))
        }
        content.addView(
            msgText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        )

        adbContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = UiHelpers.rounded(this@MainActivity, c(R.color.btn_secondary_bg), 10)
            setPaddingRelative(dp(12), dp(12), dp(12), dp(8))
        }
        val adbCmd = "adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"
        adbContainer.addView(TextView(this).apply {
            text = getString(R.string.adb_hint)
            textSize = 12.5f
            setLineSpacing(0f, 1.4f)
            setTextColor(c(R.color.text_secondary))
        })
        adbContainer.addView(
            TextView(this).apply {
                text = adbCmd
                textSize = 12f
                typeface = Typeface.MONOSPACE
                textDirection = View.TEXT_DIRECTION_LTR
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                setLineSpacing(0f, 1.35f)
                setTextIsSelectable(true)
                setTextColor(c(R.color.text_primary))
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        )
        adbContainer.addView(
            UiHelpers.makeActionButton(this, getString(R.string.action_copy_adb), R.color.accent_text, R.color.accent_soft) {
                copyAdbCommand(adbCmd)
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        )
        content.addView(
            adbContainer,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        )

        openSaverBtn = UiHelpers.makeActionButton(
            this,
            getString(R.string.action_open_saver_settings),
            R.color.accent_text,
            R.color.accent_soft
        ) {
            openBatterySaverSettings()
        }.apply { visibility = View.GONE }
        content.addView(
            openSaverBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        )

        content.addView(UiHelpers.space(this, 20))

        val policyCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPaddingRelative(dp(16), dp(16), dp(16), dp(8))
            background = GradientDrawable().apply {
                setColor(c(R.color.card))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), c(R.color.card_stroke))
            }
        }
        policyCard.addView(sectionTitle(getString(R.string.section_policy)))
        policyCard.addView(UiHelpers.space(this, 6))

        lightRow = addSwitchRow(
            policyCard,
            getString(R.string.switch_light_title),
            getString(R.string.switch_light_sub)
        ) { target ->
            val appCtx = applicationContext
            executePolicyChange { Core.setLightAllowed(appCtx, target) }
        }
        policyCard.addView(UiHelpers.divider(this))

        brightnessRow = addSwitchRow(
            policyCard,
            getString(R.string.switch_brightness_title),
            getString(R.string.switch_brightness_sub)
        ) { target ->
            val appCtx = applicationContext
            executePolicyChange {
                Core.setFlag(appCtx, Core.FLAG_BRIGHTNESS_DISABLED, if (target) "true" else null)
            }
        }
        content.addView(policyCard)

        content.addView(UiHelpers.space(this, 24))

        content.addView(sectionTitle(getString(R.string.section_theme)))
        content.addView(UiHelpers.space(this, 4))
        themeStateText = TextView(this).apply {
            textSize = 13f
            setLineSpacing(0f, 1.4f)
            setTextColor(c(R.color.text_secondary))
        }
        content.addView(themeStateText)

        themeConflictText = TextView(this).apply {
            text = getString(R.string.theme_conflict_warning)
            textSize = 12.5f
            setLineSpacing(0f, 1.4f)
            setTextColor(c(R.color.danger))
            background = UiHelpers.rounded(this@MainActivity, c(R.color.danger_soft), 10)
            setPaddingRelative(dp(12), dp(8), dp(12), dp(8))
            visibility = View.GONE
        }
        content.addView(
            themeConflictText,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        )
        content.addView(UiHelpers.space(this, 12))

        val segmentTrack = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPaddingRelative(dp(4), dp(4), dp(4), dp(4))
            background = UiHelpers.rounded(this@MainActivity, c(R.color.segment_track), 10)
        }
        val btnMap = LinkedHashMap<Core.ThemeMode, TextView>()
        val selectedBgs = LinkedHashMap<Core.ThemeMode, Drawable>()
        val idleBgs = LinkedHashMap<Core.ThemeMode, Drawable>()
        val modes = Core.ThemeMode.values()
        modes.forEachIndexed { idx, mode ->
            val selBg = UiHelpers.segmentDrawable(this, selected = true)
            val idleBg = UiHelpers.segmentDrawable(this, selected = false)
            selectedBgs[mode] = selBg
            idleBgs[mode] = idleBg
            val btn = makeSegmentButton(getString(mode.labelRes), idleBg) { switchTheme(mode) }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx < modes.lastIndex) marginEnd = dp(4)
            }
            segmentTrack.addView(btn, lp)
            btnMap[mode] = btn
        }
        themeButtons = btnMap
        segmentSelectedBgs = selectedBgs
        segmentIdleBgs = idleBgs
        content.addView(segmentTrack)

        content.addView(UiHelpers.space(this, 28))

        content.addView(
            UiHelpers.makeActionButton(
                this,
                getString(R.string.action_reset),
                R.color.danger,
                R.color.danger_soft,
                textSizeSp = 14f,
                padH = 16,
                padV = 12
            ) { confirmReset() }
        )
        content.addView(UiHelpers.space(this, 16))
        content.addView(makeVersionFooter())

        val contentLp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_HORIZONTAL
        )
        frame.addView(content, contentLp)
        root.addView(frame)
        setContentView(root)

        applyInsets(root)
        applySystemBars()

        try {
            Shizuku.addRequestPermissionResultListener(permListener)
            Shizuku.addBinderReceivedListener(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
        } catch (_: Throwable) {
        }
    }

    override fun onStart() {
        super.onStart()
        try {
            contentResolver.registerContentObserver(Core.constantsUri, false, constantsObserver)
        } catch (_: Throwable) {
        }
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(powerReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(powerReceiver, filter)
        }
        applySystemBars()
        scheduleRefresh(0L)
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(powerReceiver)
        } catch (_: Throwable) {
        }
    }

    override fun onStop() {
        mainHandler.removeCallbacks(refreshRunnable)
        refreshQueued.set(false)
        try {
            contentResolver.unregisterContentObserver(constantsObserver)
        } catch (_: Throwable) {
        }
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_LAST_MSG, lastMsg)
        outState.putBoolean(KEY_LAST_MSG_WARNING, lastMsgWarning)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(refreshRunnable)
        try {
            Shizuku.removeRequestPermissionResultListener(permListener)
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }

    private fun scheduleRefresh(delayMs: Long) {
        if (delayMs > 0L) {
            mainHandler.removeCallbacks(refreshRunnable)
            refreshQueued.set(true)
            mainHandler.postDelayed(refreshRunnable, delayMs)
        } else if (refreshQueued.compareAndSet(false, true)) {
            mainHandler.post(refreshRunnable)
        }
    }

    private fun executePolicyChange(op: () -> Core.ActionResult) {
        val token = ++pendingToken
        val action = {
            if (token == pendingToken) {
                val res = op()
                postMessage(res.message, isWarning = res.isWarning || !res.ok)
            }
        }
        val snap = lastSnapshot
        pendingAction = if (snap != null && !snap.hasPermission && snap.shizukuRunning && !snap.shizukuApproved) {
            action
        } else {
            null
        }
        if (!runAsync(action)) {
            lastSnapshot?.let { applySnapshot(it) } ?: scheduleRefresh(0L)
        }
    }

    private fun switchTheme(mode: Core.ThemeMode) {
        val token = ++pendingToken
        val appCtx = applicationContext
        val action = {
            if (token == pendingToken) {
                val res = Core.setSystemTheme(appCtx, mode)
                postMessage(res.message, isWarning = res.isWarning || !res.ok)
            }
        }
        val snap = lastSnapshot
        pendingAction = if (snap != null && snap.shizukuRunning && snap.shizukuApproved.not()) {
            action
        } else {
            null
        }
        if (runAsync(action)) {
            if (snap != null && snap.shizukuRunning && snap.shizukuApproved) {
                updateThemeSegments(mode)
            }
        } else {
            lastSnapshot?.let { applySnapshot(it) } ?: scheduleRefresh(0L)
        }
    }

    private fun confirmReset() {
        val appCtx = applicationContext
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.reset_confirm_title)
            .setMessage(R.string.reset_confirm_body)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.reset_confirm_positive) { _, _ ->
                executePolicyChange { Core.resetAll(appCtx) }
            }
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(c(R.color.danger))
    }

    private fun runAsync(block: () -> Unit): Boolean {
        if (!actionInFlight.compareAndSet(false, true)) return false
        Core.exec.execute {
            try {
                block()
            } finally {
                actionInFlight.set(false)
            }
        }
        return true
    }

    private fun postMessage(msg: String, isWarning: Boolean) {
        val appCtx = applicationContext
        Core.exec.execute {
            val snap = Core.loadSnapshot(appCtx)
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                lastMsg = msg
                lastMsgWarning = isWarning
                applySnapshot(snap)
            }
        }
    }

    private fun applySnapshot(snap: Core.UiSnapshot) {
        val prev = lastSnapshot
        lastSnapshot = snap

        if (prev == null || prev.hasPermission != snap.hasPermission) {
            statusPill.text = getString(if (snap.hasPermission) R.string.badge_perm_ready else R.string.badge_perm_needed)
            statusPill.setTextColor(c(if (snap.hasPermission) R.color.success else R.color.danger))
            statusPill.background = if (snap.hasPermission) permReadyBg else permNeededBg
            adbContainer.visibility = if (snap.hasPermission) View.GONE else View.VISIBLE
        }

        if (prev == null || prev.saverOn != snap.saverOn) {
            saverBadge.text = getString(if (snap.saverOn) R.string.badge_saver_on else R.string.badge_saver_off)
            saverBadge.setTextColor(c(if (snap.saverOn) R.color.accent_text else R.color.btn_secondary_text))
            saverBadge.background = if (snap.saverOn) saverOnBg else saverOffBg
            openSaverBtn.visibility = if (snap.saverOn) View.VISIBLE else View.GONE
        }

        if (prev == null || prev.shizukuRunning != snap.shizukuRunning || prev.shizukuApproved != snap.shizukuApproved) {
            shizukuText.text = when {
                snap.shizukuRunning && snap.shizukuApproved -> getString(R.string.shizuku_connected)
                snap.shizukuRunning -> getString(R.string.shizuku_pending)
                else -> getString(R.string.shizuku_stopped)
            }
        }

        if (prev == null || prev.rawConstants != snap.rawConstants) {
            rawValueText.text = when {
                snap.rawConstants == null -> getString(R.string.msg_read_denied)
                snap.rawConstants.isEmpty() -> getString(R.string.raw_constants_empty)
                else -> snap.rawConstants
            }
        }

        if (prev == null || prev.lightAllowed != snap.lightAllowed) {
            setSwitchState(lightRow, snap.lightAllowed)
        }
        if (prev == null || prev.brightnessManual != snap.brightnessManual) {
            setSwitchState(brightnessRow, snap.brightnessManual)
        }

        if (prev == null || prev.darkNow != snap.darkNow || prev.themeLabel != snap.themeLabel) {
            val nowLabel = getString(if (snap.darkNow) R.string.theme_dark else R.string.theme_light)
            themeStateText.text = getString(R.string.theme_summary, nowLabel, snap.themeLabel)
        }

        if (prev == null || prev.forcedDarkBySaver != snap.forcedDarkBySaver) {
            themeConflictText.visibility = if (snap.forcedDarkBySaver) View.VISIBLE else View.GONE
        }

        if (prev == null || renderedThemeMode != snap.themeMode) {
            updateThemeSegments(snap.themeMode)
        }

        updateHeroIcon(snap.darkNow)

        if (renderedMsg != lastMsg || renderedMsgWarning != lastMsgWarning) {
            renderedMsg = lastMsg
            renderedMsgWarning = lastMsgWarning
            if (lastMsg.isNotEmpty()) {
                msgText.text = lastMsg
                msgText.setTextColor(c(if (lastMsgWarning) R.color.danger else R.color.accent_text))
                msgText.background = if (lastMsgWarning) msgWarnBg else msgInfoBg
                if (msgText.visibility != View.VISIBLE) msgText.visibility = View.VISIBLE
            } else if (msgText.visibility != View.GONE) {
                msgText.visibility = View.GONE
            }
        }
    }

    private fun updateHeroIcon(darkNow: Boolean) {
        if (lastDarkNow == darkNow) return
        lastDarkNow = darkNow
        val resId = if (darkNow) R.drawable.ic_moon else R.drawable.ic_sun
        heroIcon.contentDescription = getString(if (darkNow) R.string.icon_desc_dark else R.string.icon_desc_light)

        heroIcon.animate().cancel()
        if (!UiHelpers.animationsEnabled()) {
            heroIcon.alpha = 1f
            heroIcon.setImageResource(resId)
            return
        }
        heroIcon.animate()
            .alpha(0f)
            .setDuration(150)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                heroIcon.setImageResource(resId)
                heroIcon.animate()
                    .alpha(1f)
                    .setDuration(150)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            }
            .start()
    }

    private fun applyInsets(view: View) {
        view.setOnApplyWindowInsetsListener { v, insets ->
            val left: Int
            val top: Int
            val right: Int
            val bottom: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                left = bars.left
                top = bars.top
                right = bars.right
                bottom = bars.bottom
            } else {
                @Suppress("DEPRECATION")
                left = insets.systemWindowInsetLeft
                @Suppress("DEPRECATION")
                top = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                right = insets.systemWindowInsetRight
                @Suppress("DEPRECATION")
                bottom = insets.systemWindowInsetBottom
            }
            v.setPadding(left, top, right, bottom)
            insets
        }
        view.requestApplyInsets()
    }

    private fun applySystemBars() {
        try {
            val dark = Core.isSystemDarkNow(this)
            window.statusBarColor = c(R.color.bg)
            window.navigationBarColor = c(R.color.bg)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                window.insetsController?.setSystemBarsAppearance(if (dark) 0 else mask, mask)
            } else {
                @Suppress("DEPRECATION")
                var flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    @Suppress("DEPRECATION")
                    flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                }
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = if (dark) 0 else flags
            }
        } catch (_: Throwable) {
        }
    }

    private fun updateThemeSegments(activeMode: Core.ThemeMode?) {
        renderedThemeMode = activeMode
        themeButtons.forEach { (mode, btn) ->
            val selected = mode == activeMode
            btn.isSelected = selected
            btn.setTextColor(c(if (selected) R.color.segment_active_text else R.color.text_secondary))
            btn.background = if (selected) segmentSelectedBgs[mode] else segmentIdleBgs[mode]
        }
    }

    private fun sectionTitle(label: String): TextView = TextView(this).apply {
        text = label
        textSize = 16f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(c(R.color.text_primary))
    }

    private fun makeBadge(): TextView = TextView(this).apply {
        textSize = 12f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPaddingRelative(dp(10), dp(5), dp(10), dp(5))
    }

    private fun addSwitchRow(
        parent: LinearLayout,
        title: String,
        subtitle: String,
        onToggle: (Boolean) -> Unit
    ): SwitchRow {
        val sw = Switch(this).apply {
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            isFocusable = true
            isClickable = true
            setPaddingRelative(dp(4), dp(10), dp(4), dp(10))
            background = UiHelpers.focusableRipple(this@MainActivity, Color.TRANSPARENT, 10)
        }

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(12)
            }
        }
        textCol.addView(TextView(this).apply {
            text = title
            textSize = 15f
            setLineSpacing(0f, 1.35f)
            setTextColor(c(R.color.text_primary))
        })
        textCol.addView(TextView(this).apply {
            text = subtitle
            textSize = 12.5f
            setLineSpacing(0f, 1.4f)
            setTextColor(c(R.color.text_secondary))
        })

        row.addView(textCol)
        row.addView(sw)
        row.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Switch::class.java.name
                info.isCheckable = true
                info.isChecked = sw.isChecked
            }
        }
        UiHelpers.attachPressScale(row)
        row.setOnClickListener {
            val target = !sw.isChecked
            sw.isChecked = target
            onToggle(target)
        }
        parent.addView(row)
        return SwitchRow(row, sw, title, subtitle)
    }

    private fun setSwitchState(row: SwitchRow, checked: Boolean) {
        row.toggle.isChecked = checked
        val stateText = getString(if (checked) R.string.state_on else R.string.state_off)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            row.container.contentDescription = "${row.title}. ${row.subtitle}"
            row.container.stateDescription = stateText
        } else {
            row.container.contentDescription = "${row.title}. ${row.subtitle}. $stateText"
        }
    }

    private fun makeSegmentButton(label: String, initialBg: Drawable, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        minHeight = dp(48)
        gravity = Gravity.CENTER
        isFocusable = true
        isClickable = true
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(c(R.color.text_secondary))
        setPaddingRelative(dp(8), dp(10), dp(8), dp(10))
        background = initialBg
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
                info.isSelected = host.isSelected
            }
        }
        UiHelpers.attachPressScale(this)
        setOnClickListener { onClick() }
    }

    private fun makeVersionFooter(): TextView {
        val versionLabel = try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            getString(R.string.version_label, info.versionName.orEmpty(), code)
        } catch (_: Throwable) {
            getString(R.string.app_name)
        }
        return TextView(this).apply {
            text = versionLabel
            textSize = 12f
            gravity = Gravity.CENTER
            textDirection = View.TEXT_DIRECTION_LTR
            setTextColor(c(R.color.text_secondary))
        }
    }

    private fun copyAdbCommand(cmd: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("LBS ADB", cmd))
        lastMsg = getString(R.string.msg_adb_copied)
        lastMsgWarning = false
        renderedMsg = ""
        lastSnapshot?.let { applySnapshot(it) } ?: scheduleRefresh(0L)
    }

    private fun openBatterySaverSettings() {
        val candidates = listOf(
            Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS),
            Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            try {
                startActivity(intent)
                return
            } catch (_: Throwable) {
            }
        }
        lastMsg = getString(R.string.msg_open_settings_failed)
        lastMsgWarning = true
        renderedMsg = ""
        lastSnapshot?.let { applySnapshot(it) } ?: scheduleRefresh(0L)
    }

    private fun c(resId: Int): Int = getColor(resId)

    private fun dp(v: Int): Int = UiHelpers.dp(this, v)

    companion object {
        private const val OBSERVER_DEBOUNCE_MS = 80L
        private const val KEY_LAST_MSG = "last_msg"
        private const val KEY_LAST_MSG_WARNING = "last_msg_warning"
    }
}