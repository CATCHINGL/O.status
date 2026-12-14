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
        fun colour(part: ColourPart) = custom[part] ?: primary
        fun dim(rgb: Int): Int {
            val opacity = if (rgb == Color.BLACK) 0x38 else 0x55
            return androidx.core.graphics.ColorUtils.setAlphaComponent(rgb, Color.alpha(rgb) * opacity / 255)
        }
        val wifi = colour(ColourPart.WIFI)
        val signal = colour(ColourPart.SIGNAL)
        val showNumber = batteryPercentageEnabled || batteryPercent <= 20
        val batteryColor = when {
            batteryPercent == 0 -> Color.TRANSPARENT // No progress arc is visible.
            batteryPercent >= 100 || charging -> 0xFF34C759.toInt()
            powerSaveMode -> 0xFFFFCC00.toInt()
            batteryPercent <= 20 -> 0xFFFF3B30.toInt()
            else -> colour(ColourPart.ARC)
        }
        val center = when {
            wifiConnected -> CenterIcon.Wifi(wifiLevel.coerceIn(0, 2), wifi, dim(wifi))
            airplaneMode -> CenterIcon.Airplane(colour(ColourPart.AIRPLANE))
            mobileDataConnected && cellularNetworkLabel.isNotEmpty() -> CenterIcon.Mobile(cellularNetworkLabel, colour(ColourPart.MOBILE))
            else -> CenterIcon.None
        }
        return IndicatorAppearance(
            track = custom[ColourPart.TRACK] ?: dim(primary),
            number = if (showNumber) colour(ColourPart.NUMBER) else Color.TRANSPARENT,
            signal = if (!airplaneMode && cellularLevel > 0) signal else Color.TRANSPARENT,
            inactiveSignal = if (airplaneMode || cellularLevel < 4) dim(signal) else Color.TRANSPARENT,
            batteryPercent = batteryPercent,
            batteryColor = batteryColor,
            showPercentage = showNumber,
            litCellularDots = if (airplaneMode) 0 else cellularLevel,
            center = center
        )
    }
}

/** Values used by the drawing code. Constructor properties participate in equality automatically. */
internal data class IndicatorAppearance(
    val track: Int,
    val number: Int,
    val signal: Int,
    val inactiveSignal: Int,
    val batteryPercent: Int,
    val batteryColor: Int,
    val showPercentage: Boolean,
    val litCellularDots: Int,
    val center: CenterIcon
)

internal sealed interface CenterIcon {
    data class Wifi(val litArcs: Int, val active: Int, val inactive: Int) : CenterIcon
    data class Mobile(val label: String, val colour: Int) : CenterIcon
    data class Airplane(val colour: Int) : CenterIcon
    data object None : CenterIcon
}
