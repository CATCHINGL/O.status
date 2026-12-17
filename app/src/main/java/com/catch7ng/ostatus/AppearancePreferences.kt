package com.catch7ng.ostatus

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import androidx.core.os.bundleOf

/** The overlay edits live settings. Each widget editor edits a private, restorable draft. */
internal class AppearancePreferences(
    private val storage: SharedPreferences,
    val draft: Bundle? = null
) {
    val isWidget get() = draft != null

    fun getBoolean(key: String, default: Boolean) =
        draft?.getBoolean(key, default) ?: storage.getBoolean(key, default)
    fun getInt(key: String, default: Int) = draft?.getInt(key, default) ?: storage.getInt(key, default)
    fun getFloat(key: String, default: Float) = draft?.getFloat(key, default) ?: storage.getFloat(key, default)
    fun getString(key: String, default: String?) =
        if (draft != null) draft.getString(key) ?: default else storage.getString(key, default)
    fun contains(key: String) = draft?.containsKey(key) ?: storage.contains(key)

    fun put(key: String, value: Any?) {
        if (draft == null) {
            storage.edit().write(key, value).apply()
        } else if (value == null) {
            draft.remove(key)
        } else {
            draft.putAll(bundleOf(key to value))
        }
    }

    fun setStyle(base: BaseStyle, preset: BaseStyle) {
        if (draft != null) {
            draft.putString(AppearanceSettings.PRESET, preset.name)
            draft.putString(AppearanceSettings.BASE, base.name)
        } else {
            storage.edit().putString(AppearanceSettings.PRESET, preset.name)
                .putString(AppearanceSettings.BASE, base.name).apply()
        }
    }

    fun reset() {
        if (draft != null) {
            draft.clear()
        } else {
            val editor = storage.edit()
            PositionControls.clearLayout(editor)
            AppearanceSettings.clearAppearance(editor)
            editor.apply()
        }
    }

    fun saveWidget() {
        val values = checkNotNull(draft)
        val editor = storage.edit().clear()
        @Suppress("DEPRECATION")
        for (key in values.keySet()) editor.write(key, values.get(key))
        editor.apply()
    }

    companion object {
        fun widget(context: Context, id: Int, restored: Bundle? = null): AppearancePreferences {
            val storage = context.getSharedPreferences(widgetName(id), Context.MODE_PRIVATE)
            return AppearancePreferences(storage, restored ?: bundleOf(*storage.all.toList().toTypedArray()))
        }

        fun widgetName(id: Int) = "indicator_widget_$id"

        private fun SharedPreferences.Editor.write(key: String, value: Any?) = when (value) {
            null -> remove(key)
            is Boolean -> putBoolean(key, value)
            is Int -> putInt(key, value)
            is Float -> putFloat(key, value)
            is String -> putString(key, value)
            else -> error("Unsupported appearance preference $key")
        }
    }
}
