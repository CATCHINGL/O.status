package com.catch7ng.ostatus

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.*
import android.provider.Settings
import android.view.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer

class StatusBarService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var v: DuoIndicatorView
    private lateinit var lp: WindowManager.LayoutParams
    private var baseMarginPx = 0
    private var baseYPx = 0
    private var dndShiftPx = 0
    private var overlayAttached = false
    private var isLeftSide = false
    private var autoHideInFullScreen = true
    private var hiddenForFullScreen = false
    private var interactive = false
    private var shizukuAppearanceManager: ShizukuAppearanceManager? = null

    // Burn-in protection: move the overlay by a tiny, temporary offset over time.
    // User-saved Position & Size values are never modified.
    private val pixelShiftHandler = Handler(Looper.getMainLooper())
    private val pixelShiftPattern = arrayOf(
        0 to 0, 1 to 0, 1 to 1, 0 to 1,
        -1 to 1, -1 to 0, -1 to -1, 0 to -1, 1 to -1
    )
    private var pixelShiftIndex = 0
    private var pixelShiftXPx = 0
    private var pixelShiftYPx = 0
    private val positionPreviewObserver = Observer<Boolean> { updatePixelShifting() }
    private val pixelShiftRunnable = object : Runnable {
        override fun run() {
            if (!::lp.isInitialized) return
            pixelShiftIndex = (pixelShiftIndex + 1) % pixelShiftPattern.size
            val (dx, dy) = pixelShiftPattern[pixelShiftIndex]
            val density = resources.displayMetrics.density
            pixelShiftXPx = (dx * density).toInt()
            pixelShiftYPx = (dy * density).toInt()
            applyTemporaryPosition()
            pixelShiftHandler.postDelayed(this, 60_000L)
        }
    }

    private fun displaySizePx(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            Pair(b.width(), b.height())
        } else {
            @Suppress("DEPRECATION")
            val dm = resources.displayMetrics
            Pair(dm.widthPixels, dm.heightPixels)
        }
    }

    private fun clampUserPosition(density: Float) {
        val (screenW, screenH) = displaySizePx()
        val overlayW = lp.width.coerceAtLeast(1)
        val overlayH = lp.height.coerceAtLeast(1)

        // x in START/END gravity is an inward margin. Keep the complete overlay visible.
        val maxX = (screenW - overlayW).coerceAtLeast(0)
        val requestedX = ((getSharedPreferences("settings", MODE_PRIVATE)
            .getInt("margin5", 7) + getSharedPreferences("settings", MODE_PRIVATE)
            .getInt("duo_h_offset", 0)) * density).toInt()
        baseMarginPx = requestedX.coerceIn(0, maxX)

        // y uses TOP gravity. Preserve the legacy +7 baseline, but never allow clipping.
        val pref = getSharedPreferences("settings", MODE_PRIVATE)
        val requestedY = ((pref.getInt("y5", 0) + 7 + pref.getInt("duo_v_offset_v2", 0)) * density).toInt()
        baseYPx = requestedY.coerceIn(0, (screenH - overlayH).coerceAtLeast(0))
        lp.y = baseYPx
        lp.x = baseMarginPx
    }

    private fun ensureOverlayAttached() {
        if (!BootPrefs.isEnabled(this) || !Settings.canDrawOverlays(this)) return
        if (!::wm.isInitialized || !::v.isInitialized || !::lp.isInitialized) return
        if (!overlayAttached || !v.isAttachedToWindow) {
            try {
                if (v.parent != null) try { wm.removeViewImmediate(v) } catch (_: Exception) {}
                wm.addView(v, lp)
                overlayAttached = true
            } catch (_: Exception) { }
        } else {
            try { wm.updateViewLayout(v, lp) } catch (_: Exception) { }
        }
    }

    private val dndRx = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (!dndReceiverRegistered) return
            lastDndOn = isDndOn()
            applyTemporaryPosition()
        }
    }

    private var lastDndOn = false
    private var dndReceiverRegistered = false

    private fun isDndOn(): Boolean =
        try {
            when (getSystemService(NotificationManager::class.java).currentInterruptionFilter) {
                NotificationManager.INTERRUPTION_FILTER_PRIORITY,
                NotificationManager.INTERRUPTION_FILTER_NONE,
                NotificationManager.INTERRUPTION_FILTER_ALARMS -> true
                else -> false
            }
        } catch (_: Exception) { false }

    private fun applyTemporaryPosition() {
        if (!::wm.isInitialized || !::v.isInitialized || !::lp.isInitialized) return
        if (updatePositionParams()) {
            try { wm.updateViewLayout(v, lp) } catch (_: Exception) {}
        }
    }

    private fun updatePositionParams(): Boolean {
        val (screenW, screenH) = displaySizePx()
        val maxX = (screenW - lp.width).coerceAtLeast(0)
        val maxY = (screenH - lp.height).coerceAtLeast(0)

        val avoidancePx = if (lastDndOn) dndShiftPx else 0
        val targetX = (baseMarginPx + avoidancePx + pixelShiftXPx).coerceIn(0, maxX)
        val targetY = (baseYPx + pixelShiftYPx).coerceIn(0, maxY)
        if (lp.x == targetX && lp.y == targetY) return false
        lp.x = targetX
        lp.y = targetY
        return true
    }

    private fun updatePixelShifting() {
        pixelShiftHandler.removeCallbacks(pixelShiftRunnable)
        pixelShiftIndex = 0
        pixelShiftXPx = 0
        pixelShiftYPx = 0
        applyTemporaryPosition()
        schedulePixelShift()
    }

    private fun schedulePixelShift() {
        if (!interactive || OverlayPositionPreview.active.value == true) return
        if (BurnInProtection.isEnabled(getSharedPreferences("settings", MODE_PRIVATE))) {
            pixelShiftHandler.postDelayed(pixelShiftRunnable, 60_000L)
        }
    }


    private fun updateFullScreenVisibility() {
        if (!::v.isInitialized || !v.isAttachedToWindow) return
        if (!autoHideInFullScreen) {
            if (hiddenForFullScreen) {
                hiddenForFullScreen = false
                v.alpha = 1f
                applyTemporaryPosition()
            }
            return
        }

        val insets = v.rootWindowInsets ?: return
        val statusBarVisible = if (Build.VERSION.SDK_INT >= 30) {
            insets.isVisible(WindowInsets.Type.statusBars())
        } else {
            @Suppress("DEPRECATION")
            (v.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN) == 0
        }
        val shouldHide = !statusBarVisible
        if (shouldHide != hiddenForFullScreen) {
            hiddenForFullScreen = shouldHide
            if (shouldHide) {
                // Do not make the overlay root invisible: once invisible, its own
                // WindowInsets can stop updating and we may never observe fullscreen exit.
                v.alpha = 0f
            } else {
                v.alpha = 1f
                applyTemporaryPosition()
            }
        }
    }

    private fun startFullScreenWatcher() {
        hiddenForFullScreen = false
        if (!::v.isInitialized) return
        v.alpha = 1f

        // Event-driven fullscreen detection. The overlay remains attached (alpha only),
        // so it can continue receiving WindowInsets changes when the system status bar
        // is hidden or restored. No periodic fullscreen polling is required.
        v.setOnApplyWindowInsetsListener { view, insets ->
            updateFullScreenVisibility()
            insets
        }
        v.requestApplyInsets()
        v.post { updateFullScreenVisibility() }
    }


    private lateinit var screen: InteractiveStateMonitor

    private fun setInteractive(awake: Boolean) {
        if (awake == interactive) return
        interactive = awake
        shizukuAppearanceManager?.setInteractive(awake)
        if (awake) {
            v.start()
            refreshDndAvoidance(getSharedPreferences("settings", MODE_PRIVATE), resources.displayMetrics.density)
            applyTemporaryPosition()
            schedulePixelShift()
            updateFullScreenVisibility()
        } else {
            v.pause()
            unregisterDndReceiverIfNeeded()
            pixelShiftHandler.removeCallbacks(pixelShiftRunnable)
        }
    }

    private val appearanceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key != "duo_enabled") v.clearDrawingCache()
        if (key == null || key == BurnInProtection.ENABLED) updatePixelShifting()
        if (key == null || key.startsWith("indicator_") || key == "battery_percentage") refreshAppearance()
    }

    private fun refreshAppearance() {
        if (!::v.isInitialized) return
        val settings = AppearanceSettings.load(this)
        v.setAppearanceSettings(settings, getSharedPreferences("settings", MODE_PRIVATE).getBoolean("battery_percentage", false))
        if (settings.automatic && shizukuAppearanceManager == null) {
            shizukuAppearanceManager = ShizukuAppearanceManager(this) { black ->
                v.setShizukuAutoBlack(black)
            }.also { it.start(interactive) }
        } else if (!settings.automatic) {
            shizukuAppearanceManager?.stop()
            shizukuAppearanceManager = null
        }
    }

    private fun registerDndReceiverIfNeeded() {
        if (dndReceiverRegistered || isLeftSide) return
        val dndFilter = IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(dndRx, dndFilter, RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(dndRx, dndFilter)
        dndReceiverRegistered = true
    }

    private fun unregisterDndReceiverIfNeeded() {
        if (!dndReceiverRegistered) return
        try { unregisterReceiver(dndRx) } catch (_: Exception) {}
        dndReceiverRegistered = false
    }

    private fun refreshDndAvoidance(prefs: SharedPreferences, density: Float) {
        dndShiftPx = (DndAvoidance.distance(prefs) * density).toInt()
        // Only watch DND while the user enables avoidance for the right-side overlay.
        val useAvoidance = interactive && DndAvoidance.isEnabled(prefs) && !isLeftSide
        if (useAvoidance) registerDndReceiverIfNeeded() else unregisterDndReceiverIfNeeded()
        lastDndOn = useAvoidance && isDndOn()
    }

    private fun refreshLayoutFromPrefs() {
        if (!::wm.isInitialized || !::v.isInitialized || !::lp.isInitialized) return
        val pref = getSharedPreferences("settings", MODE_PRIVATE)
        val density = resources.displayMetrics.density
        isLeftSide = pref.getString("duo_side", "right") == "left"
        lp.gravity = Gravity.TOP or if (isLeftSide) Gravity.START else Gravity.END
        lp.width = indicatorSizePx(AppearancePreferences(pref), density)
        lp.height = lp.width
        clampUserPosition(density)
        refreshDndAvoidance(pref, density)
        updatePositionParams()
    }

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return }
        val pref=getSharedPreferences("settings",MODE_PRIVATE)
        autoHideInFullScreen = true
        if (!BootPrefs.isEnabled(this)) { stopSelf(); return }

        updateForegroundNotification()

        val d=resources.displayMetrics.density
        val size = indicatorSizePx(AppearancePreferences(pref), d)
        v = DuoIndicatorView(this, AppearanceSettings.load(this), pref.getBoolean("battery_percentage", false))
        pref.registerOnSharedPreferenceChangeListener(appearanceListener)
        refreshAppearance()
        wm=getSystemService(WINDOW_SERVICE) as WindowManager
        baseMarginPx=((pref.getInt("margin5",7) + pref.getInt("duo_h_offset",0))*d).toInt()
        isLeftSide = pref.getString("duo_side","right") == "left"
        lp=WindowManager.LayoutParams(
            size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity=Gravity.TOP or if (isLeftSide) Gravity.START else Gravity.END
            x=baseMarginPx; y=((pref.getInt("y5",0) + 7 + pref.getInt("duo_v_offset_v2",0))*d).toInt()
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        clampUserPosition(d)
        refreshDndAvoidance(pref, d)
        updatePositionParams()
        wm.addView(v,lp)
        overlayAttached = true
        OverlayPositionPreview.active.observeForever(positionPreviewObserver)
        startFullScreenWatcher()
        screen = InteractiveStateMonitor.shared(this)
        screen.subscribe(::setInteractive)
        IndicatorWidgets.connect(this)
    }

    private var notificationLanguageTags: String? = null

    private fun updateForegroundNotification() {
        val localized = ContextCompat.getContextForLanguage(this)
        val languageTags = localized.resources.configuration.locales.toLanguageTags()
        if (notificationLanguageTags == languageTags) return
        val channelId = "duo5"
        val channel = NotificationChannel(channelId, localized.getString(R.string.notification_channel_overlay), NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val notification = Notification.Builder(this, channelId)
            .setContentTitle(localized.getString(R.string.app_name))
            .setContentText(localized.getString(R.string.notification_active))
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .build()
        startForeground(5, notification)
        notificationLanguageTags = languageTags
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::v.isInitialized) updateForegroundNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (::screen.isInitialized) screen.sync()
        refreshAppearance()
        // The settings activity starts the service again after a phone permission grant.
        if (interactive) v.refreshCellular()
        if (::v.isInitialized) updateForegroundNotification()
        refreshLayoutFromPrefs()
        ensureOverlayAttached()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Removing the settings Activity from Recents is not the same as turning
        // O Status Bar off. Most Android builds keep this foreground service alive.
        // Some OEMs tear the process down with the task, so arm one short, one-shot
        // recovery check. Force Stop / Android's Active apps Stop still wins because
        // the OS cancels pending work for a force-stopped package.
        if (BootPrefs.isEnabled(this) && Settings.canDrawOverlays(this)) {
            TaskRecoveryReceiver.schedule(this)
        }
        super.onTaskRemoved(rootIntent)
    }
    override fun onDestroy() {
        getSharedPreferences("settings", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(appearanceListener)
        if (::screen.isInitialized) screen.unsubscribe(::setInteractive)
        unregisterDndReceiverIfNeeded()
        OverlayPositionPreview.active.removeObserver(positionPreviewObserver)
        pixelShiftHandler.removeCallbacks(pixelShiftRunnable)
        if (::v.isInitialized) v.setOnApplyWindowInsetsListener(null)
        shizukuAppearanceManager?.stop()
        shizukuAppearanceManager = null
        if(::v.isInitialized)v.stop()
        if(::wm.isInitialized&&::v.isInitialized)try{wm.removeView(v); overlayAttached=false}catch(_:Exception){}
        super.onDestroy()
    }
    override fun onBind(i:Intent?):IBinder?=null
}
