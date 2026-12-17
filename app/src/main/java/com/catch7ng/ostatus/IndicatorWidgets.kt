package com.catch7ng.ostatus

import android.appwidget.AppWidgetManager
import android.content.ComponentCallbacks
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.widget.RemoteViews
import kotlin.math.roundToInt

/** Fit the image to the host rectangle, then scale only the indicator inside it. */
internal object WidgetSize {
    const val DEFAULT_SIDE_DP = 64
    const val SCALE = "widget_scale_percent"
    val range = 25..100

    fun iconPx(side: Int, prefs: AppearancePreferences) =
        (side * prefs.getInt(SCALE, 100).coerceIn(range) / 100f).roundToInt().coerceAtLeast(1)

    fun sidePx(context: Context, options: Bundle): Int {
        val portrait = minOf(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH),
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))
        val landscape = minOf(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH),
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT))
        val dp = maxOf(portrait, landscape).takeIf { it > 0 } ?: DEFAULT_SIDE_DP
        // Bound the bitmap even if the host lets a 1x1 widget grow to the full screen.
        return (dp * context.resources.displayMetrics.density).roundToInt().coerceIn(1, 384)
    }
}

/** A single widget listener shares the overlay's readings, never its Shizuku colour or layout. */
internal class IndicatorWidgets private constructor(private val context: Context) : ComponentCallbacks {
    private val manager = AppWidgetManager.getInstance(context)
    private val screen = InteractiveStateMonitor.shared(context)
    private val monitor = IndicatorMonitor.shared(context)
    private val painter = IndicatorPainter()
    private val widgets = mutableMapOf<Int, Instance>()
    private var interactive = false
    private val night get() = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES

    private inner class Instance(id: Int) {
        private val prefs = AppearancePreferences.widget(context, id)
        val settings = AppearanceSettings.read(prefs)
        val percentage = prefs.getBoolean("battery_percentage", false)
        val side = WidgetSize.sidePx(context, manager.getAppWidgetOptions(id))
        val size = WidgetSize.iconPx(side, prefs)
        val background = WidgetBackground.resolve(prefs, night, side)
        val density = context.resources.displayMetrics.density
        var displayed: IndicatorAppearance? = null
    }

    private fun setInteractive(awake: Boolean) {
        if (interactive == awake) return
        interactive = awake
        if (awake) monitor.subscribe(::publish) else monitor.unsubscribe(::publish)
    }

    private fun publish() {
        val nightMode = night
        for ((id, widget) in widgets) {
            val appearance = monitor.readings.appearance(widget.settings, widget.percentage, nightMode)
            if (widget.displayed == appearance) continue
            val side = widget.side
            val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val inset = (side - widget.size) / 2f
            canvas.translate(inset, inset)
            widget.background?.draw(canvas, widget.size)
            painter.draw(canvas, widget.size, widget.size, appearance, widget.density)
            val views = RemoteViews(context.packageName, R.layout.indicator_widget)
            views.setImageViewBitmap(R.id.widget_indicator, bitmap)
            try {
                manager.updateAppWidget(id, views)
            } catch (_: IllegalArgumentException) {
                // A host may reject a bitmap. Keep other widgets and the live overlay running.
                continue
            }
            widget.displayed = appearance
        }
    }

    private fun reload(ids: IntArray) {
        for (id in ids) {
            val old = widgets[id]
            val next = Instance(id)
            if (old != null && old.side == next.side && old.size == next.size &&
                old.density == next.density && old.background == next.background) {
                next.displayed = old.displayed
            }
            widgets[id] = next
        }
        if (interactive) publish()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        reload(widgets.keys.toIntArray())
    }

    override fun onLowMemory() = painter.clearCache()

    companion object {
        private var active: IndicatorWidgets? = null

        fun connect(context: Context) {
            if (active != null) return
            val provider = ComponentName(context, IndicatorWidgetProvider::class.java)
            val ids = AppWidgetManager.getInstance(context).getAppWidgetIds(provider)
            if (ids.isEmpty()) return
            val instance = IndicatorWidgets(context.applicationContext)
            active = instance
            instance.reload(ids)
            instance.context.registerComponentCallbacks(instance)
            instance.screen.subscribe(instance::setInteractive)
        }

        fun update(context: Context, ids: IntArray) {
            val instance = active
            if (instance == null) connect(context) else instance.reload(ids)
        }

        fun resumeWithoutOverlay(context: Context) {
            val instance = active
            if (instance == null) {
                connect(context)
            } else {
                instance.screen.sync()
                if (instance.interactive) instance.monitor.refreshCellular()
            }
        }

        fun remove(ids: IntArray) {
            val instance = active ?: return
            for (id in ids) instance.widgets.remove(id)
            if (instance.widgets.isEmpty()) disconnect()
        }

        fun disconnect() {
            val instance = active ?: return
            instance.screen.unsubscribe(instance::setInteractive)
            instance.setInteractive(false)
            instance.context.unregisterComponentCallbacks(instance)
            active = null
        }
    }
}
