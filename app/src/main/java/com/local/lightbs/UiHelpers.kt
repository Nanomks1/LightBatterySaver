package com.local.lightbs

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView

object UiHelpers {
    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    fun rounded(ctx: Context, color: Int, radiusDp: Int): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(ctx, radiusDp).toFloat()
    }

    fun focusableRipple(ctx: Context, bgColor: Int, radiusDp: Int): StateListDrawable {
        val base = rounded(ctx, bgColor, radiusDp)
        val focused = LayerDrawable(
            arrayOf(
                base,
                GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    cornerRadius = dp(ctx, radiusDp).toFloat()
                    setStroke(dp(ctx, 2), ctx.getColor(R.color.focus_ring))
                }
            )
        )
        val rippleNormal = RippleDrawable(
            ColorStateList.valueOf(ctx.getColor(R.color.accent_soft)),
            base,
            rounded(ctx, ctx.getColor(R.color.card), radiusDp)
        )
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(), rippleNormal)
        }
    }

    fun segmentDrawable(ctx: Context, selected: Boolean): StateListDrawable {
        val base = if (selected) {
            GradientDrawable().apply {
                setColor(ctx.getColor(R.color.segment_active_bg))
                cornerRadius = dp(ctx, 8).toFloat()
                setStroke(dp(ctx, 1), ctx.getColor(R.color.card_stroke))
            }
        } else {
            rounded(ctx, Color.TRANSPARENT, 8)
        }
        val focused = LayerDrawable(
            arrayOf(
                base,
                GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    cornerRadius = dp(ctx, 8).toFloat()
                    setStroke(dp(ctx, 2), ctx.getColor(R.color.focus_ring))
                }
            )
        )
        val rippleNormal = RippleDrawable(
            ColorStateList.valueOf(ctx.getColor(R.color.accent_soft)),
            base,
            rounded(ctx, ctx.getColor(R.color.card), 8)
        )
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(), rippleNormal)
        }
    }

    fun divider(ctx: Context): View = View(ctx).apply {
        setBackgroundColor(ctx.getColor(R.color.divider))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(ctx, 1)
        )
    }

    fun space(ctx: Context, dpVal: Int): Space = Space(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, dpVal))
    }

    fun animationsEnabled(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()

    fun attachPressScale(v: View) {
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

    fun makeActionButton(
        ctx: Context,
        label: String,
        textColorRes: Int,
        bgColorRes: Int,
        textSizeSp: Float = 13.5f,
        padH: Int = 14,
        padV: Int = 10,
        onClick: () -> Unit
    ): TextView = TextView(ctx).apply {
        text = label
        textSize = textSizeSp
        minHeight = dp(ctx, 48)
        gravity = Gravity.CENTER
        isFocusable = true
        isClickable = true
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(ctx.getColor(textColorRes))
        setPaddingRelative(dp(ctx, padH), dp(ctx, padV), dp(ctx, padH), dp(ctx, padV))
        background = focusableRipple(ctx, ctx.getColor(bgColorRes), 10)
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
            }
        }
        attachPressScale(this)
        setOnClickListener { onClick() }
    }

    class MaxWidthLinearLayout(private val maxWidthPx: Int, context: Context) : LinearLayout(context) {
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

    class WrapRowLayout(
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
