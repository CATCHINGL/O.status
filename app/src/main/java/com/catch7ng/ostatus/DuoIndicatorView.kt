package com.catch7ng.ostatus

import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.view.View

internal class DuoIndicatorView(
    ctx: Context,
    private var style: AppearanceSettings,
    private var batteryPercentageEnabled: Boolean = false
) : View(ctx) {

    private val monitor = IndicatorMonitor.shared(ctx)
    private var nightMode = resources.configuration.isNightMode()
    private var autoBlack: Boolean? = null
    private fun resolve() = monitor.readings.appearance(style, batteryPercentageEnabled, nightMode, autoBlack)
    private var appearance = resolve()
    private val onChanged: () -> Unit = {
        val next = resolve()
        if (next != appearance) {
            appearance = next
            invalidate()
        }
    }

    fun setShizukuAutoBlack(value: Boolean?) {
        autoBlack = value
        onChanged()
    }

    fun setAppearanceSettings(settings: AppearanceSettings, percentage: Boolean) {
        style = settings
        batteryPercentageEnabled = percentage
        if (!settings.automatic) autoBlack = null
        onChanged()
    }

    private fun Configuration.isNightMode() =
        (uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        nightMode = newConfig.isNightMode()
        onChanged()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        nightMode = resources.configuration.isNightMode()
        onChanged()
    }

    private val batteryLayer = BatteryLayer(context)
    private val painter = IndicatorPainter(batteryLayer)

    fun clearDrawingCache() = painter.clearCache()

    fun start() = monitor.subscribe(onChanged)
    fun pause() = monitor.unsubscribe(onChanged)
    fun refreshCellular() = monitor.refreshCellular()

    fun stop() {
        pause()
        batteryLayer.flush()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        painter.draw(c, width, height, appearance, resources.displayMetrics.density)
    }
}
