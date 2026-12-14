package com.catch7ng.ostatus

import android.content.SharedPreferences
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.round

internal object OutlineWidth {
    const val KEY = "indicator_outline_width_dp"
    const val DEFAULT = 1f
    const val STEP = 0.1f
    val range = 0.1f..4f

    private val decimalPattern = Regex("""[+-]?(?:\p{Nd}+(?:\.\p{Nd}*)?|\.\p{Nd}+)""")

    fun read(prefs: SharedPreferences): Float = prefs.getFloat(KEY, DEFAULT).coerceIn(range)

    // Keep long presses from accumulating floating-point error beyond the editor's precision.
    fun roundStep(value: Float): Float = round(value * 100f) / 100f

    fun format(value: Float, locale: Locale): String =
        NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }
            .format(value)

    fun parse(text: String, locale: Locale): Float? {
        val separator = DecimalFormatSymbols.getInstance(locale).decimalSeparator
        val normalized = text.trim().replace(separator, '.').replace('−', '-')
        if (!decimalPattern.matches(normalized)) return null
        return normalized.toBigDecimalOrNull()?.setScale(2, RoundingMode.HALF_UP)?.toFloat()?.coerceIn(range)
    }
}
