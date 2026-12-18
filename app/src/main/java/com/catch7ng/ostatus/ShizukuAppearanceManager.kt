package com.catch7ng.ostatus

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.IBinder
import rikka.shizuku.Shizuku

class ShizukuAppearanceManager(private val context: Context, private val onColour: (Boolean?) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var active = false
    private var interactive = false
    private var binding = false
    private var monitor: IAppearanceCallback? = null
    private var remote: IShizukuAppearanceService? = null
    private var retryMs = 1000L
    private val retry = Runnable {
        if (active && interactive && isAuthorized()) {
            if (remote == null) bindIfReady() else startMonitor()
        }
    }
    private val args = Shizuku.UserServiceArgs(ComponentName(context, ShizukuAppearanceUserService::class.java))
        .tag("appearance").processNameSuffix("appearance").version(2).daemon(false).debuggable(false)

    private fun startMonitor() {
        if (!interactive || monitor != null) return
        val service = remote ?: return
        val callback = object : IAppearanceCallback.Stub() {
            override fun onColourChanged(black: Boolean) {
                main.post { if (monitor === this) { retryMs = 1000L; onColour(black) } }
            }
            override fun onColourUnavailable() {
                main.post { if (monitor === this) onColour(null) }
            }
            override fun onMonitorStopped() {
                main.post { if (monitor === this) retryMonitor() }
            }
        }
        monitor = callback
        try { service.startMonitor(callback) } catch (_: Exception) { retryMonitor() }
    }

    private fun retryMonitor() {
        monitor = null
        onColour(null)
        scheduleRetry()
    }

    private fun scheduleRetry() {
        main.removeCallbacks(retry)
        main.postDelayed(retry, retryMs)
        retryMs = (retryMs * 2).coerceAtMost(60_000L)
    }

    private fun disconnected() {
        main.removeCallbacks(retry)
        remote = null
        monitor = null
        binding = false
        if (active && interactive) {
            onColour(null)
            if (isAuthorized()) scheduleRetry()
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (!active) return
            main.removeCallbacks(retry)
            binding = true
            remote = IShizukuAppearanceService.Stub.asInterface(binder)
            startMonitor()
        }
        override fun onServiceDisconnected(name: ComponentName?) = disconnected()
    }
    private val binderReceived = Shizuku.OnBinderReceivedListener { bindIfReady() }
    private val binderDead = Shizuku.OnBinderDeadListener { disconnected() }
    private val permissionResult = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result == PackageManager.PERMISSION_GRANTED) bindIfReady() else disconnected()
    }

    private fun bindIfReady() {
        if (!active || !interactive || binding || !isAuthorized()) return
        binding = true
        try { Shizuku.bindUserService(args, connection) } catch (_: Exception) { disconnected() }
    }

    fun start(interactive: Boolean) {
        active = true
        Shizuku.addBinderReceivedListener(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Shizuku.addRequestPermissionResultListener(permissionResult)
        setInteractive(interactive)
    }

    fun setInteractive(value: Boolean) {
        if (interactive == value) return
        interactive = value
        if (!value) {
            // Keep the binding, but stop the log reader, focus checks and reconnect timer.
            main.removeCallbacks(retry)
            monitor = null
            try { remote?.stopMonitor() } catch (_: Exception) { }
        } else if (remote != null) {
            startMonitor()
        } else {
            onColour(null)
            bindIfReady()
        }
    }

    fun stop() {
        active = false
        interactive = false
        Shizuku.removeBinderReceivedListener(binderReceived)
        Shizuku.removeBinderDeadListener(binderDead)
        Shizuku.removeRequestPermissionResultListener(permissionResult)
        try { remote?.stopMonitor() } catch (_: Exception) {}
        if (binding) try { Shizuku.unbindUserService(args, connection, true) } catch (_: Exception) {}
        disconnected()
    }

    companion object {
        fun isInstalled(context: Context) = try { context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0); true } catch (_: Exception) { false }
        fun isRunning() = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
        fun isAuthorized() = isRunning() && try { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED } catch (_: Throwable) { false }
        fun status(context: Context) = context.getString(when {
            !isInstalled(context) -> R.string.shizuku_not_installed
            !isRunning() || !isAuthorized() -> R.string.shizuku_not_connected
            else -> R.string.connected
        })
    }
}
