package com.catch7ng.ostatus

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout

/** Both initial setup and the host's "Widget settings" action edit just the supplied instance. */
class WidgetAppearanceActivity : AppearanceActivity() {
    override val pageTitle = R.string.widget_settings
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private val result get() = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
    internal override val indicatorSize get() = WidgetSize.iconPx(dp(64), prefs)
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
        gravity = Gravity.CENTER
        isBaselineAligned = false
        setPaddingRelative(dp(20), dp(4), dp(20), dp(8))
        fun action(label: Int, click: () -> Unit) {
            addView(Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                setText(label)
                isAllCaps = false
                textSize = 16f
                setTextColor(primary)
                setOnClickListener { click() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        action(android.R.string.cancel) { finish() }
        addView(View(context).apply { setBackgroundColor(separator) }, LinearLayout.LayoutParams(dp(1), dp(20)))
        action(R.string.widget_save) { save() }
    }

    private companion object {
        const val DRAFT = "widget_appearance"
    }
}
