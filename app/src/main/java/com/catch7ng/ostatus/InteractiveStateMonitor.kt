package com.catch7ng.ostatus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import androidx.core.content.ContextCompat

/** Broadcasts and display changes are hints. Only the current power state drives subscriptions. */
internal class InteractiveStateMonitor private constructor(private val context: Context) : DisplayManager.DisplayListener {
    companion object {
        private var instance: InteractiveStateMonitor? = null
        fun shared(context: Context) = instance ?: InteractiveStateMonitor(context.applicationContext).also { instance = it }
    }

    private val listeners = mutableSetOf<(Boolean) -> Unit>()
    private val power = context.getSystemService(PowerManager::class.java)
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var registered = false
    private var displayState = Display.STATE_UNKNOWN
    private val recheck = Runnable { sync() }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = reconcile()
    }

    fun subscribe(listener: (Boolean) -> Unit) {
        if (!listeners.add(listener)) return
        if (registered) {
            listener(power.isInteractive)
            return
        }
        registered = true
        ContextCompat.registerReceiver(context, receiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        displays.registerDisplayListener(this, main)
        displayState = readDisplayState()
        sync()
    }

    fun sync() {
        if (!registered) return
        val awake = power.isInteractive
        listeners.forEach { it(awake) }
    }

    private fun reconcile() {
        if (!registered) return
        sync()
        // Panel/AOD transitions may arrive before PowerManager changes. Coalesce a single
        // verification for the whole transition, even when several notifications arrive.
        main.removeCallbacks(recheck)
        main.postDelayed(recheck, 500L)
    }

    private fun readDisplayState() = displays.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: Display.STATE_UNKNOWN

    override fun onDisplayChanged(displayId: Int) {
        if (!registered || displayId != Display.DEFAULT_DISPLAY) return
        val state = readDisplayState()
        if (state == displayState) return
        displayState = state
        reconcile()
    }

    override fun onDisplayAdded(displayId: Int) = onDisplayChanged(displayId)
    override fun onDisplayRemoved(displayId: Int) = onDisplayChanged(displayId)

    fun unsubscribe(listener: (Boolean) -> Unit) {
        if (!listeners.remove(listener) || listeners.isNotEmpty()) return
        registered = false
        main.removeCallbacks(recheck)
        displays.unregisterDisplayListener(this)
        context.unregisterReceiver(receiver)
    }
}
