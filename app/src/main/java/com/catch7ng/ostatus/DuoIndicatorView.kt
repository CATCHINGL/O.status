package com.catch7ng.ostatus

import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.View

internal class DuoIndicatorView(
    ctx: Context,
    style: AppearanceSettings,
    batteryPercentageEnabled: Boolean = false
) : View(ctx) {

    private val state = IndicatorState(
        IndicatorInputs(style, batteryPercentageEnabled, resources.configuration.isNightMode())
    ) { invalidate() }
    private val cellular = CellularMonitor(context, ::onCellularChanged)

    private fun onCellularChanged() {
        state.update { cellular.update(this) }
    }

    fun setBattery(percent: Int, isCharging: Boolean) = state.update {
        batteryPercent = percent
        charging = isCharging
    }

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

    private val handler = Handler(Looper.getMainLooper())
    private val poll = object : Runnable {
        override fun run() {
            state.update {
                refreshWifi()
                cellular.update(this)
                refreshSystemStates()
            }
            handler.postDelayed(this, 1200)
        }
    }

    fun start() { handler.post(poll) }
    fun stop() {
        handler.removeCallbacks(poll)
        cellular.stop()
        batteryLayer.flush()
    }

    private fun IndicatorInputs.refreshSystemStates() {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        powerSaveMode = pm.isPowerSaveMode
        airplaneMode = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        } catch (_: Exception) { false }
    }

    private fun IndicatorInputs.refreshWifi() {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        wifiConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        mobileDataConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)

        if (wifiConnected) {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION") val rssi = wm.connectionInfo.rssi
            wifiLevel = WifiManager.calculateSignalLevel(rssi, 4).coerceIn(0, 3)
        } else wifiLevel = 0
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        painter.draw(c, width, height, state.appearance, resources.displayMetrics.density)
    }
}
