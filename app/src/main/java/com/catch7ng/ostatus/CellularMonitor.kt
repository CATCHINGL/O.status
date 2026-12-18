package com.catch7ng.ostatus

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/** Keeps one tracker per enabled SIM. Switching data lines only changes their display order. */
@Suppress("DEPRECATION")
internal class CellularMonitor(private val context: Context, private val onChanged: () -> Unit) {
    private val subscriptions = context.getSystemService(SubscriptionManager::class.java)
    private val phone = context.getSystemService(TelephonyManager::class.java)
    private val lines = mutableMapOf<Int, NetworkDisplayTracker>()
    private var subscriptionListener: SubscriptionManager.OnSubscriptionsChangedListener? = null
    private var dataCallback: TelephonyCallback? = null
    private var legacyDataListener: PhoneStateListener? = null
    private var activeId = SubscriptionManager.INVALID_SUBSCRIPTION_ID
    private var defaultId = SubscriptionManager.INVALID_SUBSCRIPTION_ID
    private var running = false

    val needsRefresh: Boolean
        get() = running && (subscriptionListener == null ||
            (dataCallback == null && legacyDataListener == null) || lines.values.any { it.needsRefresh })

    fun update(inputs: IndicatorReadings) {
        val permitted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        if (!permitted || subscriptions == null || phone == null) {
            stop()
        } else {
            if (!running) start()
            // Only fall back to snapshots for the callbacks the device rejected.
            if (subscriptionListener == null) refreshLines()
            else if (dataCallback == null && legacyDataListener == null) refreshDataIds()
        }
        val data = lines[activeId] ?: lines[defaultId] ?: lines.values.firstOrNull()
        val other = lines.values.firstOrNull { it !== data }
        inputs.cellularLevel = data?.level() ?: 0
        inputs.secondaryCellularLevel = other?.level()
        inputs.cellularNetworkLabel = if (inputs.mobileDataConnected) data?.networkLabel().orEmpty() else ""
    }

    private fun start() {
        running = true
        val listener = object : SubscriptionManager.OnSubscriptionsChangedListener() {
            override fun onSubscriptionsChanged() {
                if (subscriptionListener !== this) return
                refreshLines()
                onChanged()
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                subscriptions.addOnSubscriptionsChangedListener(context.mainExecutor, listener)
            } else subscriptions.addOnSubscriptionsChangedListener(listener)
            subscriptionListener = listener
        } catch (_: RuntimeException) { }
        if (subscriptionListener != null) refreshLines()

        // Active data can move during a call without the user's default SIM changing.
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                val callback = object : TelephonyCallback(), TelephonyCallback.ActiveDataSubscriptionIdListener {
                    override fun onActiveDataSubscriptionIdChanged(subId: Int) {
                        if (dataCallback === this) onDataChanged(subId)
                    }
                }
                phone.registerTelephonyCallback(context.mainExecutor, callback)
                dataCallback = callback
            } else {
                val legacy = object : PhoneStateListener() {
                    override fun onActiveDataSubscriptionIdChanged(subId: Int) {
                        if (legacyDataListener === this) onDataChanged(subId)
                    }
                }
                phone.listen(legacy, PhoneStateListener.LISTEN_ACTIVE_DATA_SUBSCRIPTION_ID_CHANGE)
                legacyDataListener = legacy
            }
        } catch (_: RuntimeException) { }
    }

    private fun onDataChanged(subId: Int) {
        if (activeId == subId) return
        if (subId !in lines) refreshLines()
        activeId = subId
        onChanged()
    }

    private fun refreshDataIds() {
        defaultId = try {
            SubscriptionManager.getDefaultDataSubscriptionId()
        } catch (_: RuntimeException) { SubscriptionManager.INVALID_SUBSCRIPTION_ID }
        if (Build.VERSION.SDK_INT >= 30) {
            activeId = try {
                SubscriptionManager.getActiveDataSubscriptionId()
            } catch (_: RuntimeException) { SubscriptionManager.INVALID_SUBSCRIPTION_ID }
        }
    }

    private fun refreshLines() {
        refreshDataIds()
        val ids = try {
            subscriptions.activeSubscriptionInfoList.orEmpty().map { it.subscriptionId }
        } catch (_: RuntimeException) {
            listOf(defaultId).filter { SubscriptionManager.isValidSubscriptionId(it) }
        }
        lines.keys.filterNot { it in ids }.forEach { lines.remove(it)?.stop() }
        for (id in ids) {
            if (id in lines) continue
            val tm = try { phone.createForSubscriptionId(id) } catch (_: RuntimeException) { continue }
            lines[id] = NetworkDisplayTracker(tm, context.mainExecutor, trackSignal = true, onChanged = onChanged)
                .also { it.start() }
        }
    }

    fun stop() {
        if (!running) return
        running = false
        subscriptionListener?.let {
            try { subscriptions.removeOnSubscriptionsChangedListener(it) } catch (_: RuntimeException) { }
        }
        if (Build.VERSION.SDK_INT >= 31) dataCallback?.let {
            try { phone.unregisterTelephonyCallback(it) } catch (_: RuntimeException) { }
        }
        legacyDataListener?.let {
            try { phone.listen(it, PhoneStateListener.LISTEN_NONE) } catch (_: RuntimeException) { }
        }
        subscriptionListener = null
        dataCallback = null
        legacyDataListener = null
        lines.values.forEach { it.stop() }
        lines.clear()
        activeId = SubscriptionManager.INVALID_SUBSCRIPTION_ID
        defaultId = SubscriptionManager.INVALID_SUBSCRIPTION_ID
    }
}
