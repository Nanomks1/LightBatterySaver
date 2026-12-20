package com.local.lightbs

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.database.ContentObserver
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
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
    private lateinit var animRow: SwitchRow
    private lateinit var vibRow: SwitchRow
    private lateinit var themeStateText: TextView
    private lateinit var themeConflictText: TextView
    private lateinit var shizukuText: TextView
    private lateinit var themeButtons: Map<Core.ThemeMode, TextView>

    private val mainHandler = Handler(Looper.getMainLooper())
    private val actionInFlight = AtomicBoolean(false)

    private var lastMsg = ""
    private var lastMsgWarning = false
    private var lastDarkNow: Boolean? = null
    private var pendingAction: (() -> Unit)? = null
    private var pendingToken = 0L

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
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            runAsync {
                val grantMsg = if (!Core.hasPermission(this)) {
                    Core.grantViaShizuku(this, false)
                } else {
                    ""
                }
                if (action != null) {
                    action()
                } else {
                    postMessage(grantMsg.ifEmpty { getString(R.string.msg_shizuku_approved) }, isWarning = false)
                }
            }
        } else {
            postMessage(getString(R.string.msg_shizuku_denied), isWarning = true)
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        mainHandler.post { if (!isFinishing && !isDestroyed) refreshUi() }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        pendingAction = null
        mainHandler.post { if (!isFinishing && !isDestroyed) refreshUi() }
    }

    private val constantsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            if (!isFinishing && !isDestroyed) refreshUi()
        }
    }

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshUi()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = ScrollView(this).apply {
            setBackgroundColor(c(R.color.bg))
            isVerticalScrollBarEnabled = false
            isFillViewport = true
            clipToPadding = false
        }

        val frame = FrameLayout(this)
        val content = MaxWidthLinearLayout(dp(600), this).apply {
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
            background = rounded(c(R.color.accent_soft), 12)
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
        content.addView(space(20))

        val badgesWrap = WrapRowLayout(this, dp(8), dp(8))
        statusPill = makeBadge()
        saverBadge = makeBadge()
        badgesWrap.addView(statusPill)
        badgesWrap.addView(saverBadge)
        content.addView(badgesWrap)
        content.addView(space(10))

        shizukuText = TextView(this).apply {
            textSize = 13f
            setLineSpacing(0f, 1.4f)
            setTextColor(c(R.color.text_secondary))
        }
        content.addView(shizukuText)
        content.addView(space(6))

        val rawRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val rawLabel = TextView(this).apply {
            text = getString(R.string.raw_constants_label)
            textSize = 12f
            setTextColor(c(R.color.text_secondary))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
        }
        rawValueText = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            textDirection = View.TEXT_DIRECTION_LTR
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setTextIsSelectable(true)
            setTextColor(c(R.color.text_secondary))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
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

        content.addView(space(20))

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
        policyCard.addView(space(6))

        lightRow = addSwitchRow(
            policyCard,
            getString(R.string.switch_light_title),
            getString(R.string.switch_light_sub)
        ) { target ->
            executePolicyChange { Core.setLightAllowed(this, target) }
        }
        policyCard.addView(divider())

        brightnessRow = addSwitchRow(
            policyCard,
            getString(R.string.switch_brightness_title),
            getString(R.string.switch_brightness_sub)
        ) { target ->
            executePolicyChange {
                Core.setFlag(this, Core.FLAG_BRIGHTNESS_DISABLED, if (target) "true" else null)
            }
        }
        policyCard.addView(divider())

        animRow = addSwitchRow(
            policyCard,
            getString(R.string.switch_anim_title),
            getString(R.string.switch_anim_sub)
        ) { target ->
            executePolicyChange {
                Core.setFlag(this, Core.FLAG_ANIMATION_DISABLED, if (target) "true" else null)
            }
        }
        policyCard.addView(divider())

        vibRow = addSwitchRow(
            policyCard,
            getString(R.string.switch_vib_title),
            getString(R.string.switch_vib_sub)
        ) { target ->
            executePolicyChange {
                Core.setFlag(this, Core.FLAG_VIBRATION_DISABLED, if (target) "true" else null)
            }
        }
        content.addView(policyCard)

        content.addView(space(24))

        content.addView(sectionTitle(getString(R.string.section_theme)))
        content.addView(space(4))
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
            background = rounded(c(R.color.danger_soft), 10)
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
        content.addView(space(12))

        val segmentTrack = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPaddingRelative(dp(4), dp(4), dp(4), dp(4))
            background = rounded(c(R.color.segment_track), 10)
        }
        val btnMap = LinkedHashMap<Core.ThemeMode, TextView>()
        Core.ThemeMode.values().forEachIndexed { idx, mode ->
            val btn = makeSegmentButton(getString(mode.labelRes)) { switchTheme(mode) }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx < Core.ThemeMode.values().lastIndex) marginEnd = dp(4)
            }
            segmentTrack.addView(btn, lp)
            btnMap[mode] = btn
        }
        themeButtons = btnMap
        content.addView(segmentTrack)

        content.addView(space(28))

        val resetBtn = makeResetButton(getString(R.string.action_reset)) { confirmReset() }
        content.addView(resetBtn)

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
        refreshUi()
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(powerReceiver)
        } catch (_: Throwable) {
        }
    }

    override fun onStop() {
        try {
            contentResolver.unregisterContentObserver(constantsObserver)
        } catch (_: Throwable) {
        }
        super.onStop()
    }

    override fun onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(permListener)
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }

    private fun executePolicyChange(op: () -> Core.ActionResult) {
        val token = ++pendingToken
        val action = {
            if (token == pendingToken) {
                val res = op()
                postMessage(res.message, isWarning = res.isWarning || !res.ok)
            }
        }
        if (!Core.hasPermission(this) && Core.isShizukuRunning() && !Core.hasShizukuPermission()) {
            pendingAction = action
        } else {
            pendingAction = null
        }
        if (!runAsync(action)) refreshUi()
    }

    private fun switchTheme(mode: Core.ThemeMode) {
        val token = ++pendingToken
        val action = {
            if (token == pendingToken) {
                val res = Core.setSystemTheme(this, mode)
                postMessage(res.message, isWarning = res.isWarning || !res.ok)
            }
        }
        if (Core.isShizukuRunning() && !Core.hasShizukuPermission()) {
            pendingAction = action
        } else {
            pendingAction = null
        }
        if (!runAsync(action)) refreshUi()
    }

    private fun confirmReset() {
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.reset_confirm_title)
            .setMessage(R.string.reset_confirm_body)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.reset_confirm_positive) { _, _ ->
                executePolicyChange { Core.resetAll(this) }
            }
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(c(R.color.danger))
    }

    private fun runAsync(block: () -> Unit): Boolean {
        if (!actionInFlight.compareAndSet(false, true)) return false
        Thread {
            try {
                block()
            } finally {
                actionInFlight.set(false)
            }
        }.apply {
            isDaemon = true
            start()
        }
        return true
    }

    private fun postMessage(msg: String, isWarning: Boolean) {
        mainHandler.post {
            if (isFinishing || isDestroyed) return@post
            lastMsg = msg
            lastMsgWarning = isWarning
            refreshUi()
        }
    }

    private fun refreshUi() {
        val hasPerm = Core.hasPermission(this)
        val saverOn = Core.isBatterySaverOn(this)
        val shizukuUp = Core.isShizukuRunning()
        val shizukuPerm = Core.hasShizukuPermission()

        styleBadge(
            statusPill,
            getString(if (hasPerm) R.string.badge_perm_ready else R.string.badge_perm_needed),
            if (hasPerm) R.color.success_soft else R.color.danger_soft,
            if (hasPerm) R.color.success else R.color.danger
        )
        styleBadge(
            saverBadge,
            getString(if (saverOn) R.string.badge_saver_on else R.string.badge_saver_off),
            if (saverOn) R.color.accent_soft else R.color.btn_secondary_bg,
            if (saverOn) R.color.accent_text else R.color.btn_secondary_text
        )

        shizukuText.text = when {
            shizukuUp && shizukuPerm -> getString(R.string.shizuku_connected)
            shizukuUp -> getString(R.string.shizuku_pending)
            else -> getString(R.string.shizuku_stopped)
        }

        val raw = Core.currentRawOrNull(this)
        rawValueText.text = when {
            raw == null -> getString(R.string.msg_read_denied)
            raw.isEmpty() -> getString(R.string.raw_constants_empty)
            else -> raw
        }

        setSwitchState(lightRow, Core.isLightAllowed(this))
        setSwitchState(brightnessRow, Core.isFlagTrue(this, Core.FLAG_BRIGHTNESS_DISABLED))
        setSwitchState(animRow, Core.isFlagTrue(this, Core.FLAG_ANIMATION_DISABLED))
        setSwitchState(vibRow, Core.isFlagTrue(this, Core.FLAG_VIBRATION_DISABLED))

        val darkNow = Core.isSystemDarkNow(this)
        val nowLabel = getString(if (darkNow) R.string.theme_dark else R.string.theme_light)
        themeStateText.text = getString(R.string.theme_summary, nowLabel, Core.currentThemeLabel(this))
        themeConflictText.visibility = if (Core.isDarkModeForcedBySaver(this)) View.VISIBLE else View.GONE

        val activeMode = Core.currentThemeMode(this)
        themeButtons.forEach { (mode, btn) ->
            val selected = mode == activeMode
            btn.isSelected = selected
            btn.setTextColor(c(if (selected) R.color.segment_active_text else R.color.text_secondary))
            btn.background = segmentDrawable(selected)
        }

        updateHeroIcon(darkNow)

        if (lastMsg.isNotEmpty()) {
            msgText.text = lastMsg
            msgText.setTextColor(c(if (lastMsgWarning) R.color.danger else R.color.accent_text))
            msgText.background = rounded(c(if (lastMsgWarning) R.color.danger_soft else R.color.accent_soft), 10)
            msgText.visibility = View.VISIBLE
        } else {
            msgText.visibility = View.GONE
        }
    }

    private fun updateHeroIcon(darkNow: Boolean) {
        if (lastDarkNow == darkNow) return
        lastDarkNow = darkNow
        val resId = if (darkNow) R.drawable.ic_moon else R.drawable.ic_sun
        val desc = getString(if (darkNow) R.string.icon_desc_dark else R.string.icon_desc_light)
        heroIcon.contentDescription = desc

        heroIcon.animate().cancel()
        if (!animationsEnabled()) {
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

    private fun animationsEnabled(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()

    private fun attachPressScale(v: View) {
        v.setOnTouchListener { view, ev ->
            if (!animationsEnabled()) return@setOnTouchListener false
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    view.animate().cancel()
                    view.animate()
                        .scaleX(0.96f)
                        .scaleY(0.96f)
                        .setDuration(150)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.animate().cancel()
                    view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(150)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
            }
            false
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

    private fun styleBadge(tv: TextView, label: String, bgRes: Int, fgRes: Int) {
        tv.text = label
        tv.setTextColor(c(fgRes))
        tv.background = rounded(c(bgRes), 99)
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
            background = focusableRipple(android.graphics.Color.TRANSPARENT, 10)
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
        attachPressScale(row)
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

    private fun makeSegmentButton(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        minHeight = dp(48)
        gravity = Gravity.CENTER
        isFocusable = true
        isClickable = true
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(c(R.color.text_secondary))
        setPaddingRelative(dp(8), dp(10), dp(8), dp(10))
        background = segmentDrawable(false)
        attachPressScale(this)
        setOnClickListener { onClick() }
    }

    private fun segmentDrawable(selected: Boolean): StateListDrawable {
        val base = if (selected) {
            GradientDrawable().apply {
                setColor(c(R.color.segment_active_bg))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), c(R.color.card_stroke))
            }
        } else {
            rounded(android.graphics.Color.TRANSPARENT, 8)
        }
        val focused = LayerDrawable(
            arrayOf(
                base,
                GradientDrawable().apply {
                    setColor(android.graphics.Color.TRANSPARENT)
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(2), c(R.color.focus_ring))
                }
            )
        )
        val rippleNormal = RippleDrawable(
            ColorStateList.valueOf(c(R.color.accent_soft)),
            base,
            rounded(c(R.color.card), 8)
        )
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(), rippleNormal)
        }
    }

    private fun makeResetButton(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        minHeight = dp(48)
        gravity = Gravity.CENTER
        isFocusable = true
        isClickable = true
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(c(R.color.danger))
        setPaddingRelative(dp(16), dp(12), dp(16), dp(12))
        background = focusableRipple(c(R.color.danger_soft), 10)
        attachPressScale(this)
        setOnClickListener { onClick() }
    }

    private fun focusableRipple(bgColor: Int, radiusDp: Int): StateListDrawable {
        val base = rounded(bgColor, radiusDp)
        val focused = LayerDrawable(
            arrayOf(
                base,
                GradientDrawable().apply {
                    setColor(android.graphics.Color.TRANSPARENT)
                    cornerRadius = dp(radiusDp).toFloat()
                    setStroke(dp(2), c(R.color.focus_ring))
                }
            )
        )
        val rippleNormal = RippleDrawable(
            ColorStateList.valueOf(c(R.color.accent_soft)),
            base,
            rounded(c(R.color.card), radiusDp)
        )
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(), rippleNormal)
        }
    }

    private fun divider(): View = View(this).apply {
        setBackgroundColor(c(R.color.divider))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
        )
    }

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun space(dpVal: Int) = Space(this).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(dpVal))
    }

    private fun c(resId: Int): Int = getColor(resId)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private class MaxWidthLinearLayout(private val maxWidthPx: Int, context: Context) : LinearLayout(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val measuredW = MeasureSpec.getSize(widthMeasureSpec)
            val newWSpec = if (measuredW > maxWidthPx) {
                MeasureSpec.makeMeasureSpec(maxWidthPx, MeasureSpec.getMode(widthMeasureSpec))
            } else {
                widthMeasureSpec
            }
            super.onMeasure(newWSpec, heightMeasureSpec)
        }
    }

    // Wraps status badges cleanly on narrow widths or large font scales in both LTR and RTL.
    private class WrapRowLayout(
        context: Context,
        private val hGap: Int,
        private val vGap: Int
    ) : ViewGroup(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val maxW = MeasureSpec.getSize(widthMeasureSpec)
            val availW = (maxW - paddingStart - paddingEnd).coerceAtLeast(0)
            var x = 0
            var y = 0
            var rowH = 0
            var maxLineW = 0

            for (i in 0 until childCount) {
                val child = getChildAt(i)
                if (child.visibility == View.GONE) continue
                measureChild(
                    child,
                    MeasureSpec.makeMeasureSpec(availW, MeasureSpec.AT_MOST),
                    heightMeasureSpec
                )
                val cw = child.measuredWidth
                val ch = child.measuredHeight
                if (x > 0 && x + cw > availW) {
                    y += rowH + vGap
                    x = 0
                    rowH = 0
                }
                x += cw + hGap
                rowH = maxOf(rowH, ch)
                maxLineW = maxOf(maxLineW, x - hGap)
            }

            val totalW = resolveSize(maxLineW + paddingStart + paddingEnd, widthMeasureSpec)
            val totalH = resolveSize(y + rowH + paddingTop + paddingBottom, heightMeasureSpec)
            setMeasuredDimension(totalW, totalH)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val isRtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
            val width = r - l
            val availW = (width - paddingStart - paddingEnd).coerceAtLeast(0)
            var x = 0
            var y = paddingTop
            var rowH = 0

            for (i in 0 until childCount) {
                val child = getChildAt(i)
                if (child.visibility == View.GONE) continue
                val cw = child.measuredWidth
                val ch = child.measuredHeight
                if (x > 0 && x + cw > availW) {
                    y += rowH + vGap
                    x = 0
                    rowH = 0
                }
                val startX = paddingStart + x
                val left = if (isRtl) width - startX - cw else startX
                child.layout(left, y, left + cw, y + ch)
                x += cw + hGap
                rowH = maxOf(rowH, ch)
            }
        }
    }
}