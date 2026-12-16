package com.catch7ng.ostatus

import android.content.SharedPreferences

internal object BurnInProtection {
    const val ENABLED = "duo_burn_in_protection"

    fun isEnabled(prefs: SharedPreferences) = prefs.getBoolean(ENABLED, true)
}
