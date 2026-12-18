package com.catch7ng.ostatus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat

/** One main-thread subscription for all visible indicators, regardless of their styles. */
internal class IndicatorMonitor private constructor(private val context: Context) {
    companion object {
        private var instance: IndicatorMonitor? = null
        fun shared(context: Context) = instance ?: IndicatorMonitor(context.applicationContext).also { instance = it }
    }

    val readings = IndicatorReadings()
    private val listeners = mutableSetOf<() -> Unit>()

    fun subscribe(listener: () -> Unit) {
        if (!listeners.add(listener)) return
        if (running) listener() else start()
    }

    fun unsubscribe(listener: () -> Unit) {
        if (listeners.remove(listener) && listeners.isEmpty()) stop()
    }

    private inline fun update(change: IndicatorReadings.() -> Unit) {
        readings.change()
        listeners.forEach { it() }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val power = context.getSystemService(PowerManager::class.java)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
    private val cellular = CellularMonitor(context, ::refreshCellular)
    private var running = false
    private var callback: ConnectivityManager.NetworkCallback? = null
    private var currentNetwork: Network? = null
    private var lastReportedRssi: Int? = null

    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!running) return
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> if (!isInitialStickyBroadcast) update { readBattery(intent) }
                Intent.ACTION_AIRPLANE_MODE_CHANGED -> update { airplaneMode = readAirplaneMode() }
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> update { powerSaveMode = power.isPowerSaveMode }
                WifiManager.RSSI_CHANGED_ACTION -> if (readings.wifiConnected) {
                    val rssi = intent.getIntExtra(WifiManager.EXTRA_NEW_RSSI, Int.MIN_VALUE)
                    updateWifiLevel(if (rssi in -126..-1) level(rssi) else currentWifiLevel())
                }
            }
        }
    }

    private fun start() {
        if (running) return
        running = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(WifiManager.RSSI_CHANGED_ACTION)
        }
        val battery = ContextCompat.registerReceiver(context, changes, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        subscribeToNetwork()
        // Read once after subscribing. Wake-up must not depend on a future change event.
        update {
            if (battery != null) readBattery(battery)
            powerSaveMode = power.isPowerSaveMode
            airplaneMode = readAirplaneMode()
            readNetwork()
            cellular.update(this)
        }
        scheduleCorrection()
    }

    private fun stop() {
        if (!running) return
        running = false
        handler.removeCallbacks(correct)
        context.unregisterReceiver(changes)
        val old = callback
        callback = null
        currentNetwork = null
        lastReportedRssi = null
        if (old != null) {
            try { connectivity.unregisterNetworkCallback(old) } catch (_: RuntimeException) { }
        }
        cellular.stop()
    }

    fun refreshCellular() {
        if (!running) return
        update { cellular.update(this) }
        scheduleCorrection()
    }

    private fun subscribeToNetwork() {
        val listener = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (callback !== this) return
                val usesWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                val mobile = caps.isMobile()
                val rssi = if (usesWifi) caps.wifiRssi() else null
                if (currentNetwork == network && readings.wifiConnected == usesWifi &&
                    readings.mobileDataConnected == mobile) {
                    // A fresh signal report can precede the broadcast. Don't undo a newer
                    // calibration when an unrelated capability repeats the previous RSSI.
                    if (rssi != null && rssi != lastReportedRssi) updateWifiLevel(level(rssi))
                    lastReportedRssi = rssi
                    return
                }
                currentNetwork = network
                lastReportedRssi = rssi
                update {
                    wifiConnected = usesWifi
                    wifiLevel = when {
                        !usesWifi -> 0
                        rssi != null -> level(rssi)
                        else -> currentWifiLevel()
                    }
                    mobileDataConnected = mobile
                    cellular.update(this)
                }
                scheduleCorrection()
            }

            override fun onLost(network: Network) {
                if (callback !== this || currentNetwork != network) return
                currentNetwork = null
                lastReportedRssi = null
                update {
                    wifiConnected = false
                    wifiLevel = 0
                    mobileDataConnected = false
                    cellularNetworkLabel = ""
                }
                scheduleCorrection()
            }
        }
        try {
            connectivity.registerDefaultNetworkCallback(listener, handler)
            callback = listener
        } catch (_: RuntimeException) {
            // Some devices reject a listener. Only then resample the default network.
        }
    }

    private fun NetworkCapabilities.isMobile() =
        hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) && hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)

    private fun NetworkCapabilities.wifiRssi() =
        (transportInfo as? WifiInfo)?.rssi?.takeIf { it in -126..-1 } ?: signalStrength.takeIf { it in -126..-1 }

    private fun IndicatorReadings.readNetwork() {
        currentNetwork = connectivity.activeNetwork
        val caps = connectivity.getNetworkCapabilities(currentNetwork)
        wifiConnected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        lastReportedRssi = if (wifiConnected) caps?.wifiRssi() else null
        mobileDataConnected = caps?.isMobile() == true
        wifiLevel = if (wifiConnected) currentWifiLevel() else 0
    }

    @Suppress("DEPRECATION")
    private fun level(rssi: Int) = WifiManager.calculateSignalLevel(rssi, 4).coerceIn(0, 3)

    // Read the current association, without a scan. NetworkCapabilities can retain the last
    // system bucket's RSSI even after the signal crossed one of our own thresholds.
    @Suppress("DEPRECATION")
    private fun currentWifiLevel(): Int = try {
        wifi?.connectionInfo?.rssi?.let(::level) ?: readings.wifiLevel
    } catch (_: RuntimeException) { readings.wifiLevel }

    private fun updateWifiLevel(value: Int) {
        if (value != readings.wifiLevel) update { wifiLevel = value }
    }

    private val correct = Runnable {
        if (!running) return@Runnable
        if (callback == null) {
            update {
                readNetwork()
                cellular.update(this)
            }
        } else {
            if (readings.wifiConnected) updateWifiLevel(currentWifiLevel())
            if (cellular.needsRefresh) update { cellular.update(this) }
        }
        scheduleCorrection()
    }

    private fun scheduleCorrection() {
        if (!readings.wifiConnected && callback != null && !cellular.needsRefresh) {
            handler.removeCallbacks(correct)
        } else if (!handler.hasCallbacks(correct)) {
            handler.postDelayed(correct, 15_000L)
        }
    }

    private fun readAirplaneMode() = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
    } catch (_: RuntimeException) { readings.airplaneMode }

    private fun IndicatorReadings.readBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        batteryPercent = if (scale > 0) (level * 100 / scale).coerceIn(0, 100) else 0
        charging = plugged && status == BatteryManager.BATTERY_STATUS_CHARGING
    }
}
