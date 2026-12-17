package com.catch7ng.ostatus

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.annotation.StringRes
import androidx.core.graphics.ColorUtils

/** Resolved pixels, shared by the widget bitmap and its previews. */
internal data class WidgetBackground(val side: Int, val colour: Int) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour }

    // The canvas origin is the top left of the scaled indicator, not the host bitmap.
    fun draw(canvas: Canvas, iconSize: Int) {
        val start = (iconSize - side) / 2f
        val radius = side * .25f
        canvas.drawRoundRect(start, start, start + side, start + side, radius, radius, paint)
    }

    enum class Theme(@StringRes val label: Int) {
        SYSTEM(R.string.widget_background_system),
        LIGHT(R.string.widget_background_light),
        DARK(R.string.widget_background_dark)
    }

    companion object {
        const val ENABLED = "widget_background_enabled"
        const val OPACITY = "widget_background_opacity"
        const val THEME = "widget_background_theme"

        fun opacity(prefs: AppearancePreferences) = prefs.getInt(OPACITY, 50).coerceIn(0, 100)

        fun theme(prefs: AppearancePreferences): Theme {
            val name = prefs.getString(THEME, null)
            return Theme.entries.firstOrNull { it.name == name } ?: Theme.SYSTEM
        }

        fun colour(prefs: AppearancePreferences, night: Boolean): Int {
            val dark = when (theme(prefs)) {
                Theme.SYSTEM -> night
                Theme.LIGHT -> false
                Theme.DARK -> true
            }
            return ColorUtils.setAlphaComponent(if (dark) Color.BLACK else Color.WHITE,
                (opacity(prefs) * 255 + 50) / 100)
        }

        fun resolve(prefs: AppearancePreferences, night: Boolean, side: Int): WidgetBackground? {
            if (!prefs.getBoolean(ENABLED, false)) return null
            val colour = colour(prefs, night)
            return if (Color.alpha(colour) == 0) null else WidgetBackground(side, colour)
        }
    }
}
