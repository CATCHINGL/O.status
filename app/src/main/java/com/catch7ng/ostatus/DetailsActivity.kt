package com.catch7ng.ostatus

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

class DetailsActivity : SettingsPageActivity() {
    override val pageTitle = R.string.details
    private val networkTrackers = mutableMapOf<Int, NetworkDisplayTracker>()
    private val speedHandler = Handler(Looper.getMainLooper())
    private var downloadSpeedValue: TextView? = null
    private var uploadSpeedValue: TextView? = null
    private var lastRxBytes = 0L
    private var lastTxBytes = 0L
    private var lastSpeedSampleMs = 0L
    private val speedSampler = object : Runnable {
        override fun run() {
            updateNetworkSpeed()
            speedHandler.postDelayed(this, 1000L)
        }
    }
    override fun onResume() {
        super.onResume()
        refreshNetworkTrackers()
        refreshPage()
        startNetworkSpeedSampling()
    }

    override fun onPause() {
        stopNetworkSpeedSampling()
        networkTrackers.values.forEach { it.stop() }
        networkTrackers.clear()
        super.onPause()
    }

    private fun refreshNetworkTrackers() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return
        val sm = getSystemService(SubscriptionManager::class.java)
        val base = getSystemService(TelephonyManager::class.java)
        val subs = try { sm.activeSubscriptionInfoList ?: emptyList() } catch (_: Exception) { emptyList() }
        val activeIds = subs.map { it.subscriptionId }.toSet()
        networkTrackers.keys.filter { it !in activeIds }.forEach { id -> networkTrackers.remove(id)?.stop() }
        subs.forEach { sub ->
            if (!networkTrackers.containsKey(sub.subscriptionId)) {
                val tm = base.createForSubscriptionId(sub.subscriptionId)
                networkTrackers[sub.subscriptionId] = NetworkDisplayTracker(tm, mainExecutor) {
                    runOnUiThread { refreshPage() }
                }.also { it.start() }
            }
        }
    }

    override fun addSettings(content: LinearLayout) {
        section(content, getString(R.string.section_battery), listOf(getString(R.string.battery) to batterySummary()))
        section(content, getString(R.string.section_wifi), listOf(getString(R.string.wifi) to wifiSummary()))
        section(content, getString(R.string.section_mobile), mobileRows())
        networkSpeedSection(content)
    }

    private fun batterySummary(): String {
        val i = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return getString(R.string.unavailable)
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val pct = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0,100) else -1
        val parts = mutableListOf<String>()
        if (pct >= 0) parts += java.text.NumberFormat.getPercentInstance(resources.configuration.locales[0]).format(pct / 100.0)
        when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> parts += getString(R.string.charging)
            BatteryManager.BATTERY_STATUS_FULL -> parts += getString(R.string.battery_full)
        }
        val pm = getSystemService(android.os.PowerManager::class.java)
        if (pm.isPowerSaveMode) parts += getString(R.string.power_saving)
        return if (parts.isEmpty()) getString(R.string.unavailable) else parts.joinToString("   ")
    }

    private fun wifiSummary(): String {
        val cm = getSystemService(ConnectivityManager::class.java)
        val network = cm.activeNetwork ?: return getString(R.string.not_connected)
        val caps = cm.getNetworkCapabilities(network) ?: return getString(R.string.not_connected)
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return getString(R.string.not_connected)
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION") val info = wm.connectionInfo ?: return getString(R.string.connected)
        val standard = if (Build.VERSION.SDK_INT >= 30) when (info.wifiStandard) {
            4 -> "Wi-Fi 4"
            5 -> "Wi-Fi 5"
            6 -> "Wi-Fi 6"
            7 -> "WiGig"
            8 -> "Wi-Fi 7"
            else -> getString(R.string.wifi)
        } else getString(R.string.wifi)
        val level = WifiManager.calculateSignalLevel(info.rssi, 5)
        val quality = getString(when (level) {
            4 -> R.string.signal_excellent
            3 -> R.string.signal_good
            2 -> R.string.signal_fair
            else -> R.string.signal_weak
        })
        return getString(R.string.wifi_summary, standard, quality)
    }

    private fun mobileRows(): List<Pair<String,String>> {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            return listOf(getString(R.string.mobile) to getString(R.string.phone_permission_required))
        }
        val sm = getSystemService(SubscriptionManager::class.java)
        val base = getSystemService(TelephonyManager::class.java)
        val defaultData = SubscriptionManager.getDefaultDataSubscriptionId()
        val subs = try { sm.activeSubscriptionInfoList ?: emptyList() } catch (_: Exception) { emptyList() }
        if (subs.isEmpty()) return listOf(getString(R.string.mobile) to getString(R.string.no_active_sim))
        return subs.sortedBy { it.simSlotIndex }.map { sub ->
            val tm = base.createForSubscriptionId(sub.subscriptionId)
            val carrier = sub.carrierName?.toString()?.trim().orEmpty().ifEmpty { getString(R.string.sim_slot, sub.simSlotIndex + 1) }
            val isData = sub.subscriptionId == defaultData
            val title = if (isData) getString(R.string.sim_slot_data, sub.simSlotIndex + 1) else getString(R.string.sim_slot, sub.simSlotIndex + 1)
            val network = try { NetworkDisplayTracker.label(networkTrackers[sub.subscriptionId]?.displayInfo, tm.dataNetworkType) } catch (_: Exception) { "" }
            val level = try { tm.signalStrength?.level?.coerceIn(0,4) ?: 0 } catch (_: Exception) { 0 }
            val dots = (0 until 4).joinToString("\u2009") { if (it < level) "●" else "○" }
            val valueParts = mutableListOf(carrier)
            if (network.isNotEmpty()) valueParts += network
            valueParts += dots
            title to valueParts.joinToString("   ")
        }
    }



    private fun networkSpeedSection(parent: LinearLayout) {
        parent.addView(TextView(this).apply {
            text = getString(R.string.section_network_speed)
            textSize = 12f
            setTextColor(secondary)
            setPadding(dp(16), dp(18), 0, dp(6))
        })
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(cardColor); cornerRadius = dp(14).toFloat() }
            clipToOutline = true
        }
        card.addView(speedRow(getString(R.string.download), true))
        card.addView(separatorView())
        card.addView(speedRow(getString(R.string.upload), false))
        parent.addView(card)
    }

    private fun speedRow(title: String, download: Boolean) = row(title, getString(R.string.speed_initial)) { value ->
        if (download) downloadSpeedValue = value else uploadSpeedValue = value
    }

    private fun startNetworkSpeedSampling() {
        speedHandler.removeCallbacks(speedSampler)
        lastRxBytes = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
        lastTxBytes = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
        lastSpeedSampleMs = SystemClock.elapsedRealtime()
        downloadSpeedValue?.text = getString(R.string.speed_initial)
        uploadSpeedValue?.text = getString(R.string.speed_initial)
        speedHandler.postDelayed(speedSampler, 1000L)
    }

    private fun stopNetworkSpeedSampling() {
        speedHandler.removeCallbacks(speedSampler)
        lastSpeedSampleMs = 0L
    }

    private fun updateNetworkSpeed() {
        val now = SystemClock.elapsedRealtime()
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        if (lastSpeedSampleMs <= 0L || rx < 0L || tx < 0L) return
        val elapsedMs = (now - lastSpeedSampleMs).coerceAtLeast(1L)
        val rxPerSecond = ((rx - lastRxBytes).coerceAtLeast(0L) * 1000.0) / elapsedMs
        val txPerSecond = ((tx - lastTxBytes).coerceAtLeast(0L) * 1000.0) / elapsedMs
        lastRxBytes = rx
        lastTxBytes = tx
        lastSpeedSampleMs = now
        downloadSpeedValue?.text = formatSpeed(rxPerSecond)
        uploadSpeedValue?.text = formatSpeed(txPerSecond)
    }

    private fun formatSpeed(bytesPerSecond: Double): String = when {
        bytesPerSecond >= 1024.0 * 1024.0 -> getString(R.string.speed_mb, bytesPerSecond / (1024.0 * 1024.0))
        bytesPerSecond >= 1024.0 -> getString(R.string.speed_kb, bytesPerSecond / 1024.0)
        else -> getString(R.string.speed_b, bytesPerSecond.toLong())
    }

    private fun isDndOn(): Boolean = try {
        when (getSystemService(NotificationManager::class.java).currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY,
            NotificationManager.INTERRUPTION_FILTER_NONE,
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> true
            else -> false
        }
    } catch (_: Exception) { false }

    private fun section(parent: LinearLayout, title: String, rows: List<Pair<String,String>>) {
        parent.addView(TextView(this).apply { text = title; textSize = 12f; setTextColor(secondary); setPadding(dp(16), dp(18), 0, dp(6)) })
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(cardColor); cornerRadius = dp(14).toFloat() }
            clipToOutline = true
        }
        rows.forEachIndexed { index, pair ->
            if (index > 0) card.addView(separatorView())
            card.addView(row(pair.first, pair.second))
        }
        parent.addView(card)
    }

    private fun row(title: String, value: String, bind: (TextView) -> Unit = {}): SettingsRow {
        val field = TextView(this).apply {
            text = value
            textSize = 15f
            setTextColor(secondary)
        }
        bind(field)
        return SettingsRow(this, title, primary).apply { addValue(field) }
    }

    private fun separatorView() = View(this).apply { setBackgroundColor(separator); layoutParams = LinearLayout.LayoutParams(-1,1).apply { marginStart = dp(16) } }
}
