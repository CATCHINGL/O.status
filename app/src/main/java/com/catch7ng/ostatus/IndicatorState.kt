package com.catch7ng.ostatus

import android.graphics.Color

/** All updates arrive on the View's main thread. Publish one appearance per input event. */
internal class IndicatorState(
    private val inputs: IndicatorInputs,
    private val onAppearanceChanged: () -> Unit
) {
    var appearance = inputs.appearance()
        private set

    fun update(change: IndicatorInputs.() -> Unit) {
        inputs.change()
        val next = inputs.appearance()
        if (next == appearance) return
        appearance = next
        onAppearanceChanged()
    }
}

internal class IndicatorInputs(
    var style: AppearanceSettings,
    var batteryPercentageEnabled: Boolean,
    var nightMode: Boolean
) {
    var shizukuAutoBlack: Boolean? = null
    var batteryPercent = 0
    var charging = false
    var powerSaveMode = false
    var wifiConnected = false
    var wifiLevel = 0
    var cellularLevel = 0
    // Null means a single line. Zero means the second line is present but has no signal.
    var secondaryCellularLevel: Int? = null
    var cellularNetworkLabel = ""
    var mobileDataConnected = false
    var airplaneMode = false

    fun appearance(): IndicatorAppearance {
        val automaticBlack = shizukuAutoBlack.takeIf { style.automatic }
        val primary = when (automaticBlack) {
            true -> Color.BLACK
            false -> Color.WHITE
            null -> style.primary(nightMode)
        }
        val custom = if (automaticBlack == null && style.base == BaseStyle.CUSTOM) style.overrides else emptyMap()
        fun colour(part: ColourPart) = custom[part] ?: part.defaultColour ?: primary
        fun dim(rgb: Int): Int {
            val opacity = if (rgb == Color.BLACK) 0x38 else 0x55
            return androidx.core.graphics.ColorUtils.setAlphaComponent(rgb, Color.alpha(rgb) * opacity / 255)
        }
        val wifi = colour(ColourPart.WIFI)
        val lowBattery = batteryPercent <= style.lowBatteryThreshold
        val batteryTop = when {
            batteryPercentageEnabled || (lowBattery && style.lowBatteryPercentageEnabled) ->
                BatteryTop.Percentage(colour(ColourPart.NUMBER))
            charging && style.chargingIconEnabled -> BatteryTop.Bolt(colour(ColourPart.BOLT))
            else -> BatteryTop.None
        }
        val batteryColor = when {
            batteryPercent == 0 -> Color.TRANSPARENT
            charging -> colour(ColourPart.CHARGING)
            powerSaveMode && style.powerSaveColourEnabled -> colour(ColourPart.POWER_SAVE)
            lowBattery -> colour(ColourPart.LOW_BATTERY)
            else -> colour(ColourPart.ARC)
        }
        fun cellularSignal(): CellularSignal {
            val active = colour(ColourPart.SIGNAL)
            return CellularSignal(cellularLevel, secondaryCellularLevel, active, dim(active))
        }
        val center = when {
            wifiConnected -> CenterIcon.Wifi(wifiLevel.coerceIn(0, 2), wifi, dim(wifi))
            airplaneMode -> CenterIcon.None
            else -> CenterIcon.Bars(cellularSignal())
        }
        val bottom = when {
            airplaneMode -> BottomIcon.Airplane(colour(ColourPart.AIRPLANE))
            wifiConnected -> BottomIcon.Dots(cellularSignal())
            mobileDataConnected && (cellularNetworkLabel == "4G" || cellularNetworkLabel == "5G") ->
                BottomIcon.Network(cellularNetworkLabel, colour(ColourPart.MOBILE))
            else -> BottomIcon.None
        }
        val outline = if (style.outlineEnabled) {
            val colour = style.outlineColour(primary)
            IndicatorOutline(colour, style.outlineWidthDp).takeIf { Color.alpha(colour) > 0 }
        } else null
        return IndicatorAppearance(
            track = custom[ColourPart.TRACK] ?: dim(primary),
            batteryPercent = batteryPercent,
            batteryColor = batteryColor,
            batteryTop = batteryTop,
            segmentedBattery = batteryTop != BatteryTop.None && style.segmentedBattery,
            center = center,
            bottom = bottom,
            outline = outline
        )
    }
}

/** Values used by the drawing code. Constructor properties participate in equality automatically. */
internal data class IndicatorAppearance(
    val track: Int,
    val batteryPercent: Int,
    val batteryColor: Int,
    val batteryTop: BatteryTop,
    val segmentedBattery: Boolean,
    val center: CenterIcon,
    val bottom: BottomIcon,
    val outline: IndicatorOutline?
)

internal data class IndicatorOutline(val colour: Int, val widthDp: Float)

internal sealed interface BatteryTop {
    data class Percentage(val colour: Int) : BatteryTop
    data class Bolt(val colour: Int) : BatteryTop
    data object None : BatteryTop
}

internal data class CellularSignal(
    val dataLevel: Int,
    val otherLevel: Int?,
    val active: Int,
    val inactive: Int
)

internal sealed interface CenterIcon {
    data class Wifi(val litArcs: Int, val active: Int, val inactive: Int) : CenterIcon
    data class Bars(val signal: CellularSignal) : CenterIcon
    data object None : CenterIcon
}

internal sealed interface BottomIcon {
    data class Dots(val signal: CellularSignal) : BottomIcon
    data class Network(val label: String, val colour: Int) : BottomIcon
    data class Airplane(val colour: Int) : BottomIcon
    data object None : BottomIcon
}
