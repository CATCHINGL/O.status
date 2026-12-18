package com.catch7ng.ostatus

import android.content.SharedPreferences

internal object DndAvoidance {
    const val ENABLED = "dnd_avoidance_enabled"
    const val DISTANCE = "dnd_avoidance_dp"
    const val DEFAULT_DISTANCE = 30
    const val MAX_DISTANCE = 10_000

    fun isEnabled(prefs: SharedPreferences) = prefs.getBoolean(ENABLED, true)
    fun distance(prefs: SharedPreferences) =
        prefs.getInt(DISTANCE, DEFAULT_DISTANCE).coerceIn(0, MAX_DISTANCE)
}
