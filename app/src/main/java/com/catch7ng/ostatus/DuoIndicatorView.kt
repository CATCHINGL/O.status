package com.catch7ng.ostatus

import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.view.View

internal class DuoIndicatorView(
    ctx: Context,
    style: AppearanceSettings,
    batteryPercentageEnabled: Boolean = false
) : View(ctx) {

    private val monitor = IndicatorMonitor(
        ctx, IndicatorInputs(style, batteryPercentageEnabled, resources.configuration.isNightMode())
    ) { invalidate() }
    private val state = monitor.state

    fun setShizukuAutoBlack(value: Boolean?) = state.update {
        shizukuAutoBlack = value
    }

    fun setBatteryPercentageEnabled(value: Boolean) = state.update {
        batteryPercentageEnabled = value
    }

    fun setAppearanceSettings(settings: AppearanceSettings) = state.update {
        style = settings
        if (!settings.automatic) shizukuAutoBlack = null
    }

    private fun Configuration.isNightMode() =
        (uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        state.update { nightMode = newConfig.isNightMode() }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        state.update { nightMode = resources.configuration.isNightMode() }
    }

    private val batteryLayer = BatteryLayer(context)
    private val painter = IndicatorPainter(batteryLayer)

    fun clearDrawingCache() = painter.clearCache()

    fun start() = monitor.start()
    fun pause() = monitor.stop()
    fun refreshCellular() = monitor.refreshCellular()

    fun stop() {
        monitor.stop()
        batteryLayer.flush()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        painter.draw(c, width, height, state.appearance, resources.displayMetrics.density)
    }
}
