package com.catch7ng.ostatus

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils

internal enum class BaseStyle(val label: Int) {
    BLACK(R.string.colour_black), WHITE(R.string.colour_white), GREY(R.string.colour_grey),
    CUSTOM(R.string.colour_custom), SYSTEM(R.string.system_default)
}

internal enum class ColourPart(
    @StringRes val label: Int,
    @StringRes val explanation: Int?,
    val defaultColour: Int? = null,
    val canInherit: Boolean = defaultColour == null
) {
    PRIMARY(R.string.primary_colour, R.string.primary_colour_explanation, canInherit = false),
    ARC(R.string.battery_arc, R.string.arc_colour_explanation),
    CHARGING(R.string.charging_colour, R.string.charging_colour_explanation, 0xFF34C759.toInt()),
    BOLT(R.string.bolt_colour, R.string.bolt_colour_explanation),
    LOW_BATTERY(R.string.low_battery_colour, R.string.low_battery_colour_explanation, 0xFFFF3B30.toInt()),
    POWER_SAVE(R.string.power_save_colour, R.string.power_save_colour_explanation, 0xFFFFCC00.toInt()),
    NUMBER(R.string.battery_number, R.string.number_colour_explanation),
    SIGNAL(R.string.cellular_signal, R.string.signal_colour_explanation),
    WIFI(R.string.wifi, R.string.wifi_colour_explanation),
    MOBILE(R.string.mobile_text, R.string.mobile_colour_explanation),
    AIRPLANE(R.string.airplane_icon, R.string.airplane_colour_explanation),
    OUTLINE(R.string.outline_colour, null, canInherit = false);

    val key get() = "indicator_colour_$name"
}

internal data class AppearanceSettings(
    val automatic: Boolean,
    val base: BaseStyle,
    val preset: BaseStyle,
    val overrides: Map<ColourPart, Int>,
    val outlineEnabled: Boolean,
    val outlineWidthDp: Float,
    val lowBatteryPercentageEnabled: Boolean,
    val lowBatteryThreshold: Int,
    val chargingIconEnabled: Boolean,
    val segmentedBattery: Boolean,
    val powerSaveColourEnabled: Boolean
) {
    fun primary(night: Boolean) = when (base) {
        BaseStyle.BLACK -> Color.BLACK
        BaseStyle.WHITE -> Color.WHITE
        BaseStyle.GREY -> if (night) LIGHT_GREY else DARK_GREY
        BaseStyle.CUSTOM -> overrides[ColourPart.PRIMARY] ?: GREY
        BaseStyle.SYSTEM -> if (night) Color.WHITE else Color.BLACK
    }

    fun outlineColour(primary: Int) = overrides[ColourPart.OUTLINE]
        ?: if (ColorUtils.calculateLuminance(primary) >= 0.18) Color.BLACK else Color.WHITE

    companion object {
        const val AUTO = "indicator_auto"
        const val BASE = "indicator_base"
        const val PRESET = "indicator_fallback_preset"
        const val OUTLINE_ENABLED = "indicator_outline_enabled"
        const val LOW_BATTERY_PERCENTAGE = "indicator_low_battery_percentage"
        const val LOW_BATTERY_THRESHOLD = "indicator_low_battery_threshold"
        const val DEFAULT_LOW_BATTERY_THRESHOLD = 20
        val lowBatteryRange = 1..50
        const val CHARGING_ICON_ENABLED = "indicator_charging_icon_enabled"
        const val SEGMENTED_BATTERY = "indicator_segmented_battery"
        const val POWER_SAVE_COLOUR_ENABLED = "indicator_power_save_colour_enabled"
        private const val GREY = 0xFF808080.toInt()
        private const val LIGHT_GREY = 0xFFBDBDBD.toInt()
        private const val DARK_GREY = 0xFF616161.toInt()

        fun clearAppearance(editor: SharedPreferences.Editor) {
            // Seed the fresh-install style so load() cannot import a previous theme or boot snapshot.
            editor.putString(BASE, BaseStyle.GREY.name)
                .remove(AUTO).remove(PRESET).remove("color_mode").remove("black5")
                .remove("battery_percentage").remove(LOW_BATTERY_PERCENTAGE).remove(LOW_BATTERY_THRESHOLD)
                .remove(CHARGING_ICON_ENABLED).remove(SEGMENTED_BATTERY).remove(POWER_SAVE_COLOUR_ENABLED)
                .remove(OUTLINE_ENABLED).remove(OutlineWidth.KEY)
            for (part in ColourPart.entries) editor.remove(part.key)
            editor.remove("indicator_colour_TRACK")
        }

        fun load(context: Context): AppearanceSettings = read(overlayPreferences(context))

        fun overlayPreferences(context: Context): AppearancePreferences {
            val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            if (!prefs.contains(BASE)) {
                val old = prefs.getString("color_mode", null) ?: if (prefs.contains("black5")) {
                    if (prefs.getBoolean("black5", false)) "black" else "white"
                } else null
                val base = when (old) {
                    "black" -> BaseStyle.BLACK
                    "white" -> BaseStyle.WHITE
                    "auto" -> BaseStyle.SYSTEM
                    else -> {
                        val app = context.packageManager.getPackageInfo(context.packageName, 0)
                        if (app.firstInstallTime < app.lastUpdateTime) BaseStyle.SYSTEM else BaseStyle.GREY
                    }
                }
                val editor = prefs.edit()
                if (!prefs.contains("battery_percentage") && BootPrefs.batteryPercentage(context)) {
                    editor.putBoolean("battery_percentage", true)
                }
                editor.putString(BASE, base.name)
                    .putBoolean(AUTO, old != "black" && old != "white").apply()
            }
            return AppearancePreferences(prefs)
        }

        fun read(prefs: AppearancePreferences): AppearanceSettings {
            val storedBase = prefs.getString(BASE, null)
            val defaultBase = if (prefs.isWidget) BaseStyle.WHITE else BaseStyle.GREY
            val base = BaseStyle.entries.find { it.name == storedBase } ?: defaultBase
            val storedPreset = prefs.getString(PRESET, null)
            val preset = if (base == BaseStyle.CUSTOM) {
                BaseStyle.entries.find { it != BaseStyle.CUSTOM && it.name == storedPreset } ?: defaultBase
            } else base
            val colours = ColourPart.entries.filter { prefs.contains(it.key) }
                .associateWith { prefs.getInt(it.key, GREY) }
            return AppearanceSettings(
                automatic = !prefs.isWidget && prefs.getBoolean(AUTO, true),
                base = base,
                preset = preset,
                overrides = colours,
                outlineEnabled = prefs.getBoolean(OUTLINE_ENABLED, false),
                outlineWidthDp = OutlineWidth.read(prefs),
                lowBatteryPercentageEnabled = prefs.getBoolean(LOW_BATTERY_PERCENTAGE, true),
                lowBatteryThreshold = prefs.getInt(LOW_BATTERY_THRESHOLD, DEFAULT_LOW_BATTERY_THRESHOLD)
                    .coerceIn(lowBatteryRange),
                chargingIconEnabled = prefs.getBoolean(CHARGING_ICON_ENABLED, true),
                segmentedBattery = prefs.getBoolean(SEGMENTED_BATTERY, true),
                powerSaveColourEnabled = prefs.getBoolean(POWER_SAVE_COLOUR_ENABLED, true)
            )
        }
    }
}

internal fun indicatorSizePx(prefs: AppearancePreferences, density: Float): Int {
    val baseScale = .62f + prefs.getInt("size5", 24) / 200f
    val scale = baseScale * 1.56f * (prefs.getInt("duo_scale_v3_pct", 100) / 100f)
    return (36 * density * scale).toInt()
}
