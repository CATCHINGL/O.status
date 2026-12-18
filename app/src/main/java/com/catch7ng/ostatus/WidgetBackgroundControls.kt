package com.catch7ng.ostatus

import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import com.catch7ng.ostatus.WidgetBackground.Theme
import java.text.NumberFormat

internal fun AppearanceActivity.addWidgetBackground(card: SettingsCard, onChange: (WidgetBackground?) -> Unit) {
    val enabled = prefs.getBoolean(WidgetBackground.ENABLED, false)
    val options = SettingsCard(this, cardColor, separator)
    val expanded = ExpandableSetting(options, enabled)
    val swatch = OpacitySwatch(this)
    val percent = NumberFormat.getPercentInstance(resources.configuration.locales[0])
    val value = TextView(this).apply {
        textSize = 15f
        setTextColor(secondary)
        gravity = Gravity.END
        minWidth = paint.measureText(percent.format(1.0)).toInt() + dp(2)
    }

    fun update() {
        value.text = percent.format(WidgetBackground.opacity(prefs) / 100.0)
        swatch.setColour(WidgetBackground.colour(prefs, dark))
        onChange(WidgetBackground.resolve(prefs, dark, dp(WidgetSize.DEFAULT_SIDE_DP)))
    }

    val toggle = SettingsRow(this, getString(R.string.widget_background), primary)
    toggle.addToggle(enabled) {
        prefs.put(WidgetBackground.ENABLED, it)
        expanded.setExpanded(it)
        update()
        true
    }
    card.addView(toggle)
    card.addView(expanded)

    val opacity = SettingsRow(this, getString(R.string.widget_background_opacity), primary)
    val slider = SeekBar(this).apply {
        id = View.generateViewId()
        max = 100
        progress = WidgetBackground.opacity(prefs)
        progressTintList = ColorStateList.valueOf(primary)
        thumbTintList = progressTintList
        progressBackgroundTintList = ColorStateList.valueOf(secondary)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                prefs.put(WidgetBackground.OPACITY, progress)
                update()
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
    }
    opacity.label.labelFor = slider.id
    opacity.addView(LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
        addView(swatch, LinearLayout.LayoutParams(dp(26), dp(26)))
        addView(slider, LinearLayout.LayoutParams(0, dp(48), 1f))
        addView(value, LinearLayout.LayoutParams(-2, -2))
    }, LayoutParams(-1, -2))
    options.addView(opacity)

    val colour = SettingsRow(this, getString(R.string.widget_background_colour), primary)
    val selector = backgroundSelector(WidgetBackground.theme(prefs)) { theme ->
        prefs.put(WidgetBackground.THEME, theme.name)
        update()
    }
    colour.setPaddingRelative(dp(16), dp(3), dp(14), dp(3))
    colour.label.labelFor = selector.id
    colour.addView(selector, LayoutParams(-2, -2))
    colour.setOnClickListener { selector.performClick() }
    options.addView(colour)
    update()
}

private fun AppearanceActivity.backgroundSelector(initial: Theme, select: (Theme) -> Unit): Spinner {
    val labels = Theme.entries.map { getString(it.label) }
    val choices = object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, labels) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView as? LinearLayout ?: LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.END
                minimumHeight = dp(48)
                addView(TextView(context).apply {
                    textSize = 15f
                    gravity = Gravity.END
                    setTextColor(secondary)
                    GeistTypography.apply(this)
                }, LinearLayout.LayoutParams(-2, -2, 1f))
                addView(ForwardChevronView(context).apply { rotation = 90f },
                    LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginStart = dp(6) })
            }
            (row.getChildAt(0) as TextView).text = labels[position]
            return row
        }

        override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
            val item = super.getDropDownView(position, convertView, parent) as TextView
            item.layoutParams?.height = LayoutParams.WRAP_CONTENT
            item.isSingleLine = false
            item.textSize = 16f
            item.minHeight = dp(48)
            item.setPaddingRelative(dp(16), dp(10), dp(16), dp(10))
            item.setTextColor(primary)
            if (item is CheckedTextView) item.checkMarkTintList = ColorStateList.valueOf(primary)
            GeistTypography.apply(item)
            return item
        }
    }
    return Spinner(this, Spinner.MODE_DROPDOWN).apply {
        id = View.generateViewId()
        background = null
        // The native spinner reserves space for its own arrow. Our selected row supplies one.
        setPaddingRelative(0, 0, 0, 0)
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        setPopupBackgroundDrawable(GradientDrawable().apply {
            setColor(cardColor)
            cornerRadius = dp(14).toFloat()
        })
        adapter = choices
        setSelection(initial.ordinal)
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) {
                val selected = Theme.entries[position]
                if (selected != WidgetBackground.theme(prefs)) select(selected)
            }
            override fun onNothingSelected(parent: AdapterView<*>) = Unit
        }
    }
}

private class OpacitySwatch(host: AppearanceActivity) : View(host) {
    private val checks = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = checkerboardShader(host.dp(4)) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = host.dp(1).toFloat()
        color = host.secondary
    }

    fun setColour(colour: Int) {
        fill.color = colour
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val centre = width / 2f
        val radius = centre - border.strokeWidth / 2f
        canvas.drawCircle(centre, centre, radius, checks)
        canvas.drawCircle(centre, centre, radius, fill)
        canvas.drawCircle(centre, centre, radius, border)
    }
}
