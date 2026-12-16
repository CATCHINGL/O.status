package com.catch7ng.ostatus

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.text.Layout
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

private fun View.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

internal class SettingsCard(context: Context, colour: Int, dividerColour: Int? = null) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        background = GradientDrawable().apply { setColor(colour); cornerRadius = dp(14).toFloat() }
        clipToOutline = true
        if (dividerColour != null) {
            dividerDrawable = InsetDrawable(GradientDrawable().apply {
                setColor(dividerColour)
                setSize(1, 1)
            }, dp(16), 0, dp(14), 0)
            showDividers = SHOW_DIVIDER_MIDDLE
        }
    }
}

internal class SettingsRow(
    context: Context,
    private val title: String,
    colour: Int,
    subtitle: TextView? = null,
    titleAction: View? = null
) : ViewGroup(context) {
    val label = TextView(context).apply { text = title; textSize = 16f; setTextColor(colour) }
    private val heading: View
    private val helpWidth = if (titleAction == null) 0 else dp(48)
    private var stacked = false
    private val gap = dp(4)

    init {
        setPaddingRelative(dp(16), dp(if (titleAction == null) 9 else 3), dp(14), dp(if (titleAction == null) 9 else 3))
        minimumHeight = dp(54)
        val labels = if (subtitle == null) label else LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(label)
            addView(subtitle)
        }
        heading = if (titleAction == null) labels else LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(labels, LinearLayout.LayoutParams(-2, -2, 1f))
            addView(titleAction, LinearLayout.LayoutParams(helpWidth, helpWidth))
        }
        addView(heading, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }

    // Switches stay beside a wrapping title. Full-width controls get
    // their own line; values and navigation rows still adapt to the title width.
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val control = getChildAt(1)
        if (control != null) measureChild(control, widthMeasureSpec, heightMeasureSpec)
        val controlWidth = control?.measuredWidth ?: 0
        val reserved = if (control == null) 0 else controlWidth + dp(8)
        val padding = paddingLeft + paddingRight
        stacked = when {
            control == null || control is OStatusSwitch -> false
            control.layoutParams.width == LayoutParams.MATCH_PARENT -> true
            else -> {
                val titleWidth = Layout.getDesiredWidth(label.text, label.paint) + helpWidth
                MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED &&
                    titleWidth + padding + reserved > MeasureSpec.getSize(widthMeasureSpec)
            }
        }
        val used = if (stacked) padding else padding + reserved
        heading.measure(
            getChildMeasureSpec(widthMeasureSpec, used, LayoutParams.WRAP_CONTENT),
            getChildMeasureSpec(heightMeasureSpec, paddingTop + paddingBottom, LayoutParams.WRAP_CONTENT)
        )
        val controlHeight = control?.measuredHeight ?: 0
        val contentWidth = if (stacked) maxOf(heading.measuredWidth, controlWidth)
            else heading.measuredWidth + reserved
        val contentHeight = if (stacked) heading.measuredHeight + gap + controlHeight
            else maxOf(heading.measuredHeight, controlHeight)
        setMeasuredDimension(
            getDefaultSize(contentWidth + padding, widthMeasureSpec),
            resolveSize(maxOf(minimumHeight, contentHeight + paddingTop + paddingBottom), heightMeasureSpec)
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val start = if (rtl) width - paddingRight - heading.measuredWidth else paddingLeft
        val space = height - paddingTop - paddingBottom
        val titleY = if (stacked) paddingTop else paddingTop + (space - heading.measuredHeight) / 2
        heading.layout(start, titleY, start + heading.measuredWidth, titleY + heading.measuredHeight)

        val control = getChildAt(1) ?: return
        val end = if (rtl) paddingLeft else width - paddingRight - control.measuredWidth
        val controlY = if (stacked) titleY + heading.measuredHeight + gap
            else paddingTop + (space - control.measuredHeight) / 2
        control.layout(end, controlY, end + control.measuredWidth, controlY + control.measuredHeight)
    }

    fun addValue(value: TextView) {
        value.gravity = Gravity.CENTER_VERTICAL or Gravity.END
        addView(value, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }

    fun addToggle(initial: Boolean, onToggle: (Boolean) -> Boolean): OStatusSwitch {
        val toggle = OStatusSwitch(context).apply {
            contentDescription = title
            isOn = initial
            onToggleRequested = onToggle
        }
        addView(toggle, LayoutParams(dp(51), dp(31)))
        setOnClickListener { toggle.requestToggle() }
        return toggle
    }
}
