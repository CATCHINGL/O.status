package com.catch7ng.ostatus

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout

/** Both initial setup and the host's "Widget settings" action edit just the supplied instance. */
class WidgetAppearanceActivity : AppearanceActivity() {
    override val pageTitle = R.string.widget_settings
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private val result get() = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
    internal override val indicatorSize get() = WidgetSize.iconPx(dp(WidgetSize.DEFAULT_SIDE_DP), prefs)
    internal override fun editorPreferences(savedInstanceState: Bundle?) =
        AppearancePreferences.widget(this, widgetId, savedInstanceState?.getBundle(DRAFT))

    override fun onCreate(savedInstanceState: Bundle?) {
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(RESULT_CANCELED, result)
        super.onCreate(savedInstanceState)
        if (!ownsWidget()) finish()
    }

    private fun ownsWidget() = widgetId != AppWidgetManager.INVALID_APPWIDGET_ID &&
        AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)?.provider ==
            ComponentName(this, IndicatorWidgetProvider::class.java)

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBundle(DRAFT, prefs.draft)
        super.onSaveInstanceState(outState)
    }

    private fun save() {
        finishNumberEdit()
        if (ownsWidget()) {
            prefs.saveWidget()
            IndicatorWidgets.update(this, intArrayOf(widgetId))
            setResult(RESULT_OK, result)
        }
        finish()
    }

    override fun createFooter() = LinearLayout(this).apply {
        isBaselineAligned = false
        setPaddingRelative(dp(20), dp(8), dp(20), dp(12))
        addView(
            actionButton(android.R.string.cancel) { finish() },
            LinearLayout.LayoutParams(0, -1, 1f)
        )
        addView(
            actionButton(R.string.widget_save, emphasized = true) { save() },
            LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = dp(12) }
        )
    }

    private companion object {
        const val DRAFT = "widget_appearance"
    }
}
