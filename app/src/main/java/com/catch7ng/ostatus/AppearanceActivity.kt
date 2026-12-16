package com.catch7ng.ostatus

import android.os.Bundle
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.widget.*
import java.text.NumberFormat

class AppearanceActivity : SettingsPageActivity() {
    override val pageTitle = R.string.indicator_appearance
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private lateinit var settings: AppearanceSettings
    private lateinit var autoSwitch: OStatusSwitch
    private lateinit var batterySwitch: OStatusSwitch
    private lateinit var lowBatterySwitch: OStatusSwitch
    private lateinit var lowBatteryDescription: TextView
    private lateinit var chargingIconSwitch: OStatusSwitch
    private lateinit var segmentedBatterySwitch: OStatusSwitch
    private lateinit var powerSaveSwitch: OStatusSwitch
    private lateinit var customSwitch: OStatusSwitch
    private lateinit var outlineSwitch: OStatusSwitch
    private var positionControls: PositionControls? = null
    private lateinit var customColours: ExpandableSetting
    private lateinit var presetChoices: ExpandableSetting
    private lateinit var outlineControls: ExpandableSetting
    private val choices = mutableMapOf<BaseStyle, RadioButton>()
    private val colourValues = mutableMapOf<ColourPart, TextView>()
    private lateinit var previewStrip: LinearLayout
    private val samples = mutableListOf<IndicatorSample>()
    private var scene = PreviewScene.WIFI

    override fun onCreate(savedInstanceState: Bundle?) {
        scene = savedInstanceState?.getString("scene")?.let(PreviewScene::valueOf) ?: PreviewScene.WIFI
        super.onCreate(savedInstanceState)
        lifecycle.addObserver(OverlayPositionPreview)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("scene", scene.name)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onPause() {
        positionControls?.finishNumberEdit()
        super.onPause()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        positionControls?.finishEditOnOutsideTouch(event)
        return super.dispatchTouchEvent(event)
    }

    override fun addSettings(content: LinearLayout) {
        settings = AppearanceSettings.load(this)
        choices.clear()
        colourValues.clear()
        samples.clear()
        addSectionTitle(stickyHeader, R.string.appearance_preview)
        addPreviews(stickyHeader)

        addSectionTitle(content, R.string.section_layout)
        val controls = PositionControls(this, ::updateSamples) { refresh() }
        positionControls = controls
        controls.addLayout(content)

        addSectionTitle(content, R.string.base_style)
        val mode = card(content)
        batterySwitch = toggle(mode, R.string.battery_percentage) { enabled ->
            prefs.edit().putBoolean("battery_percentage", enabled).apply()
            BootPrefs.setBatteryPercentage(this, enabled)
            updateSamples()
        }
        val help = helpButton(R.string.indicator_colour_help) {
            if (supportFragmentManager.findFragmentByTag("auto_help") == null) {
                IndicatorColourInfoDialog().showNow(supportFragmentManager, "auto_help")
            }
        }
        val automatic = SettingsRow(this, getString(R.string.auto_theme), primary, titleAction = help)
        autoSwitch = automatic.addToggle(settings.automatic) { checked ->
            prefs.edit().putBoolean(AppearanceSettings.AUTO, checked).apply()
            settings = settings.copy(automatic = checked)
            true
        }
        mode.addView(automatic)

        addFallbackTheme(content)
        addExtraAppearance(content, controls)

        addBehavior(content, controls)

        refresh()
    }

    private fun addBehavior(content: LinearLayout, controls: PositionControls) {
        addSectionTitle(content, R.string.section_behavior)
        val behavior = card(content)
        behavior.addView(controls.lowBatteryThresholdRow())
        lowBatteryDescription = text(13, secondary).apply {
            setPaddingRelative(0, dp(3), dp(6), 0)
        }
        val percentageRow = SettingsRow(this, getString(R.string.low_battery_percentage), primary, lowBatteryDescription)
        lowBatterySwitch = percentageRow.addToggle(settings.lowBatteryPercentageEnabled) { enabled ->
            prefs.edit().putBoolean(AppearanceSettings.LOW_BATTERY_PERCENTAGE, enabled).apply()
            settings = settings.copy(lowBatteryPercentageEnabled = enabled)
            updateSamples()
            true
        }
        behavior.addView(percentageRow)
        chargingIconSwitch = row(behavior, R.string.charging_icon_enabled)
            .addToggle(settings.chargingIconEnabled) { enabled ->
                prefs.edit().putBoolean(AppearanceSettings.CHARGING_ICON_ENABLED, enabled).apply()
                settings = settings.copy(chargingIconEnabled = enabled)
                updateSamples()
                true
            }
        val help = helpButton(R.string.segmented_battery_help) {
            if (supportFragmentManager.findFragmentByTag("segmented_battery_help") == null) {
                SegmentedBatteryInfoDialog().showNow(supportFragmentManager, "segmented_battery_help")
            }
        }
        val segmented = SettingsRow(this, getString(R.string.segmented_battery), primary, titleAction = help)
        segmentedBatterySwitch = segmented.addToggle(settings.segmentedBattery) { enabled ->
            prefs.edit().putBoolean(AppearanceSettings.SEGMENTED_BATTERY, enabled).apply()
            settings = settings.copy(segmentedBattery = enabled)
            updateSamples()
            true
        }
        behavior.addView(segmented)
        powerSaveSwitch = row(behavior, R.string.power_save_colour_enabled)
            .addToggle(settings.powerSaveColourEnabled) { enabled ->
                prefs.edit().putBoolean(AppearanceSettings.POWER_SAVE_COLOUR_ENABLED, enabled).apply()
                settings = settings.copy(powerSaveColourEnabled = enabled)
                updateSamples()
                true
            }
        controls.addDndAvoidance(behavior)
        controls.addPositionReset(content)
    }

    private fun addFallbackTheme(content: LinearLayout) {
        addSectionTitle(content, R.string.section_fallback_theme)
        val card = card(content)
        val isCustom = settings.base == BaseStyle.CUSTOM
        customSwitch = row(card, R.string.colour_custom).addToggle(isCustom) { enabled ->
            val base = if (enabled) BaseStyle.CUSTOM else settings.preset
            prefs.edit()
                .putString(AppearanceSettings.PRESET, settings.preset.name)
                .putString(AppearanceSettings.BASE, base.name)
                .apply()
            refresh(syncSwitches = false)
            true
        }

        val styles = choiceGroup()
        for (style in BaseStyle.entries) {
            if (style == BaseStyle.CUSTOM || (style == BaseStyle.SYSTEM && settings.preset != style)) continue
            val button = choiceRow(getString(style.label)).apply {
                setOnClickListener {
                    prefs.edit().putString(AppearanceSettings.BASE, style.name).apply()
                    refresh()
                }
            }
            choices[style] = button
            styles.addView(button, RadioGroup.LayoutParams(-1, -2))
        }
        presetChoices = ExpandableSetting(styles, !isCustom)
        card.addView(presetChoices)

        val colours = SettingsCard(this, cardColor, separator)
        for (part in ColourPart.entries) {
            if (part != ColourPart.OUTLINE) addColourRow(colours, part)
        }
        customColours = ExpandableSetting(colours, isCustom)
        card.addView(customColours)
    }

    private fun addExtraAppearance(content: LinearLayout, controls: PositionControls) {
        addSectionTitle(content, R.string.section_extra_appearance)
        val card = card(content)
        outlineSwitch = row(card, R.string.indicator_outline).addToggle(settings.outlineEnabled) { enabled ->
            if (!enabled) controls.finishOutlineWidthEdit()
            prefs.edit().putBoolean(AppearanceSettings.OUTLINE_ENABLED, enabled).apply()
            refresh(syncSwitches = false)
            true
        }
        val options = SettingsCard(this, cardColor, separator)
        addColourRow(options, ColourPart.OUTLINE)
        options.addView(controls.outlineWidthRow())
        outlineControls = ExpandableSetting(options, settings.outlineEnabled)
        card.addView(outlineControls)
    }

    private fun addColourRow(parent: LinearLayout, part: ColourPart) {
        val line = row(parent, part.label)
        val value = text(13, secondary)
        colourValues[part] = value
        line.addValue(value)
        clickable(line) {
            IndicatorColourEditor.create(part, effectiveColour(part)).show(supportFragmentManager, "edit_colour")
        }
    }

    private fun addPreviews(content: LinearLayout) {
        previewStrip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        content.addView(HorizontalScrollView(this).apply {
            isFillViewport = true
            isHorizontalScrollBarEnabled = false
            addView(previewStrip)
        })
        val grounds = if (dark) {
            listOf(PreviewGround.DARK, PreviewGround.CHECKS, PreviewGround.LIGHT)
        } else {
            listOf(PreviewGround.LIGHT, PreviewGround.CHECKS, PreviewGround.DARK)
        }
        for ((index, ground) in grounds.withIndex()) {
            val sample = sampleDrawable(ground, separator)
            samples += sample
            val tile = View(this).apply {
                background = sample
                contentDescription = getString(R.string.preview_background, getString(ground.label))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            }
            previewStrip.addView(tile, LinearLayout.LayoutParams(dp(76), dp(72), 1f).apply {
                if (index > 0) marginStart = dp(8)
            })
        }
        val painter = IndicatorPainter()
        val selector = Segments(
            PreviewScene.entries, scene, { getString(it.label) },
            icon = { painter.signalIcon(it.sample(settings, false, dark), dp(22)) }
        ) { selected ->
            scene = selected
            updateSamples()
        }
        content.addView(selector, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }

    internal fun saveColour(part: ColourPart, colour: Int?) {
        val editor = prefs.edit()
        if (colour == null) editor.remove(part.key) else editor.putInt(part.key, colour)
        editor.apply()
        refresh()
    }

    private fun effectiveColour(part: ColourPart): Int = settings.overrides[part] ?: part.defaultColour ?: when (part) {
        ColourPart.OUTLINE -> settings.outlineColour(settings.primary(dark))
        ColourPart.TRACK -> scene.sample(settings, true, dark).track
        else -> settings.primary(dark)
    }

    private fun refresh(syncSwitches: Boolean = true) {
        settings = AppearanceSettings.load(this)
        val isCustom = settings.base == BaseStyle.CUSTOM
        val threshold = NumberFormat.getPercentInstance(resources.configuration.locales[0])
            .format(settings.lowBatteryThreshold / 100.0)
        lowBatteryDescription.text = getString(R.string.low_battery_percentage_description, threshold)
        if (syncSwitches) {
            autoSwitch.isOn = settings.automatic
            batterySwitch.isOn = prefs.getBoolean("battery_percentage", false)
            lowBatterySwitch.isOn = settings.lowBatteryPercentageEnabled
            chargingIconSwitch.isOn = settings.chargingIconEnabled
            segmentedBatterySwitch.isOn = settings.segmentedBattery
            powerSaveSwitch.isOn = settings.powerSaveColourEnabled
            customSwitch.isOn = isCustom
            outlineSwitch.isOn = settings.outlineEnabled
        }
        for ((style, button) in choices) {
            button.visibility = if (style == BaseStyle.SYSTEM && style != settings.preset) View.GONE else View.VISIBLE
            button.isChecked = style == settings.preset
        }
        presetChoices.setExpanded(!isCustom)
        customColours.setExpanded(isCustom)
        outlineControls.setExpanded(settings.outlineEnabled)
        for ((part, label) in colourValues) {
            if (part != ColourPart.OUTLINE && !isCustom) continue
            val colour = effectiveColour(part)
            label.text = if (part.resetToDefault || settings.overrides.containsKey(part))
                colourCode(colour) else getString(R.string.inherit_colour)
            val chip = rounded(colour, 9).apply { setStroke(dp(1), secondary); setBounds(0, 0, dp(18), dp(18)) }
            label.setCompoundDrawablesRelative(chip, null, null, null)
            label.compoundDrawablePadding = dp(8)
        }
        updateSamples()
    }

    private fun updateSamples() {
        val appearance = scene.sample(settings, prefs.getBoolean("battery_percentage", false), dark)
        val size = indicatorSizePx(prefs, resources.displayMetrics.density)
        for ((index, sample) in samples.withIndex()) {
            val tile = previewStrip.getChildAt(index)
            val width = maxOf(dp(76), size)
            val height = maxOf(dp(72), size)
            if (tile.layoutParams.width != width || tile.layoutParams.height != height) {
                tile.layoutParams = tile.layoutParams.apply { this.width = width; this.height = height }
            }
            sample.indicatorSize = size
            sample.appearance = appearance
        }
    }

    private fun text(size: Int, colour: Int) = TextView(this).apply { textSize = size.toFloat(); setTextColor(colour) }
    private fun rounded(colour: Int, radius: Int) = android.graphics.drawable.GradientDrawable().apply { setColor(colour); cornerRadius = dp(radius).toFloat() }
    private fun card(parent: LinearLayout) = SettingsCard(this, cardColor, separator).also {
        parent.addView(it)
    }
    private fun row(parent: LinearLayout, title: Int) = SettingsRow(this, getString(title), primary).also { parent.addView(it) }
    private fun clickable(view: View, action: () -> Unit) {
        val value = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, value, true)
        view.setBackgroundResource(value.resourceId)
        view.isFocusable = true
        view.setOnClickListener { action() }
    }
    private fun toggle(parent: LinearLayout, label: Int, change: (Boolean) -> Unit): OStatusSwitch {
        return row(parent, label).addToggle(false) { checked -> change(checked); true }
    }
}
