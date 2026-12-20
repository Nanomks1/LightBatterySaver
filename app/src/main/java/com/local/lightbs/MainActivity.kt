package com.local.lightbs

import android.animation.ObjectAnimator
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsetsController
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.Switch
import android.widget.TextView
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    private lateinit var statusPill: TextView
    private lateinit var saverBadge: TextView
    private lateinit var rawValueText: TextView
    private lateinit var msgText: TextView
    private lateinit var heroIcon: ImageView
    private lateinit var lightSwitch: Switch
    private lateinit var brightnessSwitch: Switch
    private lateinit var animSwitch: Switch
    private lateinit var vibSwitch: Switch
    private lateinit var themeStateText: TextView
    private lateinit var shizukuBadge: TextView

    private var updatingUi = false
    private var lastMsg = ""
    private var pendingAction: (() -> Unit)? = null

    private val permListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == Core.SHIZUKU_REQ_CODE) {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                val action = pendingAction
                pendingAction = null
                runAsync {
                    val grantMsg = if (!Core.hasPermission(this)) {
                        Core.grantViaShizuku(this, false)
                    } else {
                        ""
                    }
                    if (action != null) {
                        action()
                    } else {
                        postMessage(grantMsg.ifEmpty { "Porter / Shizuku approved." })
                    }
                }
            } else {
                pendingAction = null
                postMessage("Porter / Shizuku permission denied.")
            }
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
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(18)
            setPadding(pad, dp(24), pad, dp(28))
        }

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val iconWrap = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = rounded(c(R.color.accent_soft), 18)
            val s = dp(52)
            layoutParams = LinearLayout.LayoutParams(s, s)
        }
        heroIcon = ImageView(this).apply {
            setImageResource(if (Core.isSystemDarkNow(this@MainActivity)) R.drawable.ic_moon else R.drawable.ic_sun)
            setColorFilter(c(R.color.accent))
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
        }
        iconWrap.addView(heroIcon)

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp.marginStart = dp(14)
            layoutParams = lp
        }
        titleCol.addView(TextView(this).apply {
            text = "Light in Saver"
            textSize = 22f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(c(R.color.text_primary))
        })
        titleCol.addView(TextView(this).apply {
            text = "Better daylight readability for LCD screens"
            textSize = 13f
            setTextColor(c(R.color.text_secondary))
        })

        header.addView(iconWrap)
        header.addView(titleCol)
        content.addView(header)
        content.addView(space(18))

        // Status Card
        val statusCard = makeCard()
        val badgesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        statusPill = makeBadge()
        saverBadge = makeBadge()
        badgesRow.addView(statusPill)
        badgesRow.addView(spaceW(8))
        badgesRow.addView(saverBadge)
        statusCard.addView(badgesRow)
        statusCard.addView(space(10))

        shizukuBadge = TextView(this).apply {
            textSize = 13f
            setTextColor(c(R.color.text_secondary))
        }
        statusCard.addView(shizukuBadge)
        statusCard.addView(space(6))

        rawValueText = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(c(R.color.text_secondary))
        }
        statusCard.addView(rawValueText)

        msgText = TextView(this).apply {
            textSize = 13f
            setTextColor(c(R.color.accent_text))
            visibility = View.GONE
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(c(R.color.accent_soft), 10)
        }
        val msgLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) }
        statusCard.addView(msgText, msgLp)

        content.addView(statusCard)
        content.addView(space(14))

        // Main Switch Card
        val mainCard = makeCard()
        mainCard.addView(sectionTitle("Battery Saver Policy"))
        mainCard.addView(space(6))

        lightSwitch = addSwitchRow(
            mainCard,
            "Allow light theme in Saver",
            "Stops Battery Saver from forcing dark mode"
        ) { checked ->
            pulseIcon()
            val action = {
                postMessage(Core.setLightAllowed(this, checked))
            }
            pendingAction = if (!Core.hasPermission(this) && Core.isShizukuRunning()) action else null
            runAsync(action)
        }

        mainCard.addView(divider())
        brightnessSwitch = addSwitchRow(
            mainCard,
            "Keep full brightness control",
            "Disables forced dimming outdoors"
        ) { checked ->
            val action = {
                postMessage(Core.setFlag(this, Core.FLAG_BRIGHTNESS_DISABLED, if (checked) "true" else null))
            }
            pendingAction = if (!Core.hasPermission(this) && Core.isShizukuRunning()) action else null
            runAsync(action)
        }

        mainCard.addView(divider())
        animSwitch = addSwitchRow(
            mainCard,
            "Disable animations in Saver",
            "Reduces visual overhead when low on battery"
        ) { checked ->
            val action = {
                postMessage(Core.setFlag(this, Core.FLAG_ANIMATION_DISABLED, if (checked) "true" else null))
            }
            pendingAction = if (!Core.hasPermission(this) && Core.isShizukuRunning()) action else null
            runAsync(action)
        }

        mainCard.addView(divider())
        vibSwitch = addSwitchRow(
            mainCard,
            "Disable vibration in Saver",
            "Extra saving for haptic motor"
        ) { checked ->
            val action = {
                postMessage(Core.setFlag(this, Core.FLAG_VIBRATION_DISABLED, if (checked) "true" else null))
            }
            pendingAction = if (!Core.hasPermission(this) && Core.isShizukuRunning()) action else null
            runAsync(action)
        }

        content.addView(mainCard)
        content.addView(space(14))

        // System Theme Override Card (works even during Battery Saver via Porter)
        val themeCard = makeCard()
        themeCard.addView(sectionTitle("Quick System Theme"))
        themeStateText = TextView(this).apply {
            textSize = 13f
            setTextColor(c(R.color.text_secondary))
        }
        themeCard.addView(themeStateText)
        themeCard.addView(space(10))

        val themeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        themeRow.addView(makeChipButton("Light") { switchTheme(Core.ThemeMode.LIGHT) }, chipLp(true))
        themeRow.addView(makeChipButton("Dark") { switchTheme(Core.ThemeMode.DARK) }, chipLp(true))
        themeRow.addView(makeChipButton("Auto") { switchTheme(Core.ThemeMode.AUTO) }, chipLp(false))
        themeCard.addView(themeRow)

        content.addView(themeCard)
        content.addView(space(14))

        // Reset Button
        val resetBtn = makeSecondaryButton("Reset all overrides to default") {
            pulseIcon()
            val action = {
                postMessage(Core.resetAll(this))
            }
            pendingAction = if (!Core.hasPermission(this) && Core.isShizukuRunning()) action else null
            runAsync(action)
        }
        content.addView(resetBtn)

        root.addView(content)
        setContentView(root)
        root.post { applySystemBars() }

        try {
            Shizuku.addRequestPermissionResultListener(permListener)
        } catch (_: Throwable) {
        }

        // Subtle entrance stagger animation
        listOf(header, statusCard, mainCard, themeCard, resetBtn).forEachIndexed { idx, v ->
            v.alpha = 0f
            v.translationY = dp(18).toFloat()
            v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay((idx * 55).toLong())
                .setDuration(280)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(powerReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(powerReceiver, filter)
        }
        refreshUi()
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(powerReceiver)
        } catch (_: Throwable) {
        }
    }

    override fun onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(permListener)
        } catch (_: Throwable) {
        }
        super.onDestroy()
    }

    private fun switchTheme(mode: Core.ThemeMode) {
        pulseIcon()
        val action = {
            postMessage(Core.setSystemTheme(mode))
        }
        pendingAction = if (Core.isShizukuRunning() && !Core.hasShizukuPermission()) action else null
        runAsync(action)
    }

    private fun runAsync(block: () -> Unit) {
        Thread(block).start()
    }

    private fun postMessage(msg: String) {
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            lastMsg = msg
            refreshUi()
        }
    }

    private fun refreshUi() {
        updatingUi = true

        val hasPerm = Core.hasPermission(this)
        val saverOn = Core.isBatterySaverOn(this)
        val shizukuUp = Core.isShizukuRunning()
        val shizukuPerm = Core.hasShizukuPermission()

        styleBadge(
            statusPill,
            if (hasPerm) "Permission Ready" else "Permission Needed",
            if (hasPerm) R.color.success_soft else R.color.warning_soft,
            if (hasPerm) R.color.success else R.color.warning
        )
        styleBadge(
            saverBadge,
            if (saverOn) "Battery Saver ON" else "Battery Saver OFF",
            if (saverOn) R.color.accent_soft else R.color.btn_secondary_bg,
            if (saverOn) R.color.accent_text else R.color.btn_secondary_text
        )

        shizukuBadge.text = when {
            shizukuUp && shizukuPerm -> "Porter / Shizuku: connected & approved"
            shizukuUp -> "Porter / Shizuku: running (approval pending)"
            else -> "Porter / Shizuku: stopped (needed only for setup & theme switch)"
        }

        val raw = Core.currentRaw(this)
        rawValueText.text = "Saved: " + raw.ifEmpty { "(default / empty)" }

        lightSwitch.isChecked = Core.isLightAllowed(this)
        brightnessSwitch.isChecked = Core.isFlagTrue(this, Core.FLAG_BRIGHTNESS_DISABLED)
        animSwitch.isChecked = Core.isFlagTrue(this, Core.FLAG_ANIMATION_DISABLED)
        vibSwitch.isChecked = Core.isFlagTrue(this, Core.FLAG_VIBRATION_DISABLED)

        val darkNow = Core.isSystemDarkNow(this)
        themeStateText.text = "Now: ${if (darkNow) "Dark" else "Light"} · Mode: ${Core.currentThemeSetting(this)} (uses Porter)"
        heroIcon.setImageResource(if (darkNow) R.drawable.ic_moon else R.drawable.ic_sun)

        if (lastMsg.isNotEmpty()) {
            msgText.text = lastMsg
            if (msgText.visibility != View.VISIBLE) {
                msgText.alpha = 0f
                msgText.visibility = View.VISIBLE
                msgText.animate().alpha(1f).setDuration(200).start()
            }
        } else {
            msgText.visibility = View.GONE
        }

        updatingUi = false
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
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                @Suppress("DEPRECATION")
                val flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = if (dark) 0 else flags
            }
        } catch (_: Throwable) {
        }
    }

    private fun pulseIcon() {
        ObjectAnimator.ofFloat(heroIcon, View.ROTATION, 0f, 360f).apply {
            duration = 420
            interpolator = OvershootInterpolator(1.1f)
            start()
        }
    }

    private fun attachBounce(v: View) {
        v.setOnTouchListener { view, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f).setDuration(140).setInterpolator(OvershootInterpolator()).start()
            }
            false
        }
    }

    private fun makeCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(16))
        background = GradientDrawable().apply {
            setColor(c(R.color.card))
            cornerRadius = dp(18).toFloat()
            setStroke(dp(1), c(R.color.card_stroke))
        }
    }

    private fun sectionTitle(label: String): TextView = TextView(this).apply {
        text = label
        textSize = 15f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(c(R.color.text_primary))
    }

    private fun makeBadge(): TextView = TextView(this).apply {
        textSize = 11.5f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPadding(dp(10), dp(4), dp(10), dp(4))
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
    ): Switch {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(12)
            }
        }
        textCol.addView(TextView(this).apply {
            text = title
            textSize = 14.5f
            setTextColor(c(R.color.text_primary))
        })
        textCol.addView(TextView(this).apply {
            text = subtitle
            textSize = 12f
            setTextColor(c(R.color.text_secondary))
        })

        val sw = Switch(this).apply {
            setOnCheckedChangeListener { _, checked ->
                if (!updatingUi) onToggle(checked)
            }
        }
        row.setOnClickListener { sw.performClick() }
        attachBounce(row)
        row.addView(textCol)
        row.addView(sw)
        parent.addView(row)
        return sw
    }

    private fun makeChipButton(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 13.5f
        gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(c(R.color.btn_secondary_text))
        setPadding(dp(8), dp(11), dp(8), dp(11))
        background = ripple(c(R.color.btn_secondary_bg), 12)
        attachBounce(this)
        setOnClickListener { onClick() }
    }

    private fun makeSecondaryButton(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(c(R.color.btn_secondary_text))
        setPadding(dp(14), dp(13), dp(14), dp(13))
        background = ripple(c(R.color.btn_secondary_bg), 14)
        attachBounce(this)
        setOnClickListener { onClick() }
    }

    private fun chipLp(endGap: Boolean) = LinearLayout.LayoutParams(
        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
    ).apply { if (endGap) marginEnd = dp(8) }

    private fun divider(): View = View(this).apply {
        setBackgroundColor(c(R.color.divider))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
        ).apply {
            topMargin = dp(2)
            bottomMargin = dp(2)
        }
    }

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun ripple(bgColor: Int, radiusDp: Int) = RippleDrawable(
        ColorStateList.valueOf(c(R.color.accent_soft)),
        rounded(bgColor, radiusDp),
        rounded(bgColor, radiusDp)
    )

    private fun space(dpVal: Int) = Space(this).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(dpVal))
    }

    private fun spaceW(dpVal: Int) = Space(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(dpVal), 1)
    }

    private fun c(resId: Int): Int = getColor(resId)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}