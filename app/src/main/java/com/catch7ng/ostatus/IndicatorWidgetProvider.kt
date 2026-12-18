package com.catch7ng.ostatus

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Build
import android.os.Bundle

class IndicatorWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // The host's 30-minute update can reconnect a widget-only process after eviction.
        // While alive, normal updates come directly from IndicatorMonitor.
        IndicatorWidgets.update(context, ids)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle
    ) {
        IndicatorWidgets.update(context, intArrayOf(id))
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        IndicatorWidgets.remove(ids)
        for (id in ids) context.deleteSharedPreferences(AppearancePreferences.widgetName(id))
    }

    override fun onDisabled(context: Context) {
        IndicatorWidgets.disconnect()
    }

    override fun onRestored(context: Context, oldIds: IntArray, newIds: IntArray) {
        // Snapshot every old instance before writing. Restored IDs can overlap the old range.
        val drafts = oldIds.map { AppearancePreferences.widget(context, it).draft }
        for (i in newIds.indices) {
            AppearancePreferences.widget(context, newIds[i], drafts[i]).saveWidget()
            if (Build.VERSION.SDK_INT >= 30) {
                AppWidgetManager.getInstance(context).updateAppWidgetOptions(newIds[i], Bundle().apply {
                    putBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED, true)
                })
            }
        }
        onDeleted(context, oldIds.filterNot { it in newIds }.toIntArray())
        // AppWidgetProvider dispatches onUpdate with the new IDs immediately afterwards.
    }
}
