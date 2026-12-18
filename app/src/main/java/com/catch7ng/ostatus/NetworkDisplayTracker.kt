package com.catch7ng.ostatus

import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager

/** Tracks one line's network branding (including 5G NSA) and optionally its signal level. */
@Suppress("DEPRECATION")
class NetworkDisplayTracker(
    private val tm: TelephonyManager,
    private val executor: java.util.concurrent.Executor,
    private val trackSignal: Boolean = false,
    private val onChanged: () -> Unit
) {
    @Volatile var displayInfo: TelephonyDisplayInfo? = null
        private set

    private var callback31: TelephonyCallback? = null
    private var legacyListener: PhoneStateListener? = null
    private var signalLevel: Int? = null

    internal val needsRefresh: Boolean
        get() = callback31 == null && legacyListener == null

    // Fall back to the modem snapshot until a callback arrives, or if registration failed.
    fun level(): Int = signalLevel ?: try {
        tm.signalStrength?.level?.coerceIn(0, 4) ?: 0
    } catch (_: RuntimeException) { 0 }

    fun networkLabel(): String = try {
        val info = displayInfo
        label(info, if (info == null) tm.dataNetworkType else TelephonyManager.NETWORK_TYPE_UNKNOWN)
    } catch (_: RuntimeException) { "" }

    private fun updateSignal(signal: SignalStrength?) {
        val level = signal?.level?.coerceIn(0, 4)
        if (level == signalLevel) return
        signalLevel = level
        onChanged()
    }

    fun start() {
        stop()
        if (Build.VERSION.SDK_INT >= 31) {
            open class DisplayCallback : TelephonyCallback(), TelephonyCallback.DisplayInfoListener {
                override fun onDisplayInfoChanged(info: TelephonyDisplayInfo) {
                    if (callback31 !== this) return
                    displayInfo = info
                    onChanged()
                }
            }
            val cb = if (trackSignal) object : DisplayCallback(), TelephonyCallback.SignalStrengthsListener {
                override fun onSignalStrengthsChanged(signal: SignalStrength) {
                    if (callback31 === this) updateSignal(signal)
                }
            } else DisplayCallback()
            callback31 = cb
            try { tm.registerTelephonyCallback(executor, cb) } catch (_: Exception) { callback31 = null }
        } else if (Build.VERSION.SDK_INT >= 30 || trackSignal) {
            open class SignalListener : PhoneStateListener() {
                override fun onDataConnectionStateChanged(state: Int, networkType: Int) {
                    // Android 10 has no DisplayInfoListener. Re-read dataNetworkType on changes.
                    if (legacyListener === this) onChanged()
                }

                override fun onSignalStrengthsChanged(signal: SignalStrength?) {
                    if (legacyListener === this) updateSignal(signal)
                }
            }
            val listener = if (Build.VERSION.SDK_INT >= 30) object : SignalListener() {
                override fun onDisplayInfoChanged(info: TelephonyDisplayInfo) {
                    if (legacyListener !== this) return
                    displayInfo = info
                    onChanged()
                }
            } else SignalListener()
            legacyListener = listener
            var events = if (trackSignal) PhoneStateListener.LISTEN_SIGNAL_STRENGTHS else 0
            if (Build.VERSION.SDK_INT >= 30) events = events or PhoneStateListener.LISTEN_DISPLAY_INFO_CHANGED
            else events = events or PhoneStateListener.LISTEN_DATA_CONNECTION_STATE
            try { tm.listen(listener, events) } catch (_: Exception) { legacyListener = null }
        }
    }

    fun stop() {
        if (Build.VERSION.SDK_INT >= 31) callback31?.let {
            try { tm.unregisterTelephonyCallback(it) } catch (_: Exception) {}
        }
        legacyListener?.let { try { tm.listen(it, PhoneStateListener.LISTEN_NONE) } catch (_: Exception) {} }
        callback31 = null
        legacyListener = null
        displayInfo = null
        signalLevel = null
    }

    companion object {
        fun label(info: TelephonyDisplayInfo?, fallbackNetworkType: Int): String {
            val networkType = if (Build.VERSION.SDK_INT >= 30) info?.networkType ?: fallbackNetworkType
                else fallbackNetworkType
            if (networkType == TelephonyManager.NETWORK_TYPE_NR) return "5G"
            if (Build.VERSION.SDK_INT >= 30) {
                when (info?.overrideNetworkType) {
                    TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA,
                    TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA_MMWAVE,
                    TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED -> return "5G"
                }
            }
            return when (networkType) {
                TelephonyManager.NETWORK_TYPE_LTE -> "4G"
                TelephonyManager.NETWORK_TYPE_HSPAP,
                TelephonyManager.NETWORK_TYPE_HSPA,
                TelephonyManager.NETWORK_TYPE_HSDPA,
                TelephonyManager.NETWORK_TYPE_HSUPA,
                TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
                TelephonyManager.NETWORK_TYPE_EDGE,
                TelephonyManager.NETWORK_TYPE_GPRS -> "2G"
                else -> ""
            }
        }
    }
}
