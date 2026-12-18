package com.catch7ng.ostatus

import androidx.annotation.Keep
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

@Keep
class ShizukuAppearanceUserService : IShizukuAppearanceService.Stub() {
    @Volatile private var running = false
    @Volatile private var session = 0L
    @Volatile private var process: Process? = null
    @Volatile private var callback: IAppearanceCallback? = null
    private val context = ArrayDeque<TraceLine>()
    private val settle = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "OStatus-AutoColour").apply { isDaemon = true } }
    private val lock = Any()
    private var pending: ScheduledFuture<*>? = null
    private var focusCheck: ScheduledFuture<*>? = null
    private var generation = 0L
    private var pendingColour: Boolean? = null
    private var pendingWindow: String? = null
    @Volatile private var focusedWindow: String? = null
    @Volatile private var lastColour: Boolean? = null
    private var lastColourWindow: String? = null
    @Volatile private var lastCommitAt = 0L

    override fun startMonitor(cb: IAppearanceCallback?) {
        val id = synchronized(lock) {
            callback = cb
            lastColour = null
            if (running) {
                scheduleFocusCheck(focusedWindow)
                return
            }
            running = true
            session++
            focusedWindow = null
            lastColourWindow = null
            lastCommitAt = 0
            context.clear()
            scheduleFocusCheck(null)
            session
        }
        Thread({ runLogcat(id) }, "OStatus-AutoColourEvents").apply { isDaemon = true }.start()
    }

    private fun runLogcat(id: Long) {
        var log: Process? = null
        try {
            log = ProcessBuilder("logcat", "-T", "1", "-v", "threadtime", "WindowManager:D", "*:S")
                .redirectErrorStream(true).start()
            synchronized(lock) {
                if (id != session) return
                process = log
            }
            BufferedReader(InputStreamReader(log.inputStream)).use { reader ->
                while (running && id == session) {
                    val line = reader.readLine() ?: break
                    synchronized(lock) { if (id == session) consume(line) }
                }
            }
        } catch (_: Exception) {
        } finally {
            log?.destroy()
            synchronized(lock) {
                if (id == session) {
                    running = false
                    process = null
                    focusCheck?.cancel(false)
                    cancelPending()
                    lastColour = null
                    try { callback?.onMonitorStopped() } catch (_: Exception) {}
                }
            }
        }
    }

    private fun consume(line: String) {
        val p = parse(line) ?: return
        extractFocusedWindow(p.msg)?.let { newWindow ->
            if (newWindow != focusedWindow) {
                focusedWindow = newWindow
                if (pendingWindow != null && pendingWindow != newWindow) cancelPending()
                scheduleFocusCheck(newWindow)
            }
        }
        context.addLast(p)
        if (context.size > 40) context.removeFirst()
        if (!p.msg.contains("updateSystemBarAttributes", true) || !p.msg.contains("statusBarAprRegions=", true)) return
        val black = p.msg.substringAfter("statusBarAprRegions=", "").contains("LIGHT_STATUS_BARS", true)
        val prior = context.toList().dropLast(1)
        val header = prior.asReversed().firstOrNull {
            it.pid == p.pid && it.tid == p.tid && p.at - it.at in 0..2000 &&
                it.msg.contains("updateSystemBarAttributes", true) && it.msg.contains("win=Window{", true)
        } ?: return
        val sourceWindow = Regex("""(?i)\bwin=Window\{([0-9a-f]+)\b""").find(header.msg)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT) ?: return
        if (sourceWindow != focusedWindow) return
        schedule(black, sourceWindow)
    }


    // One-shot initial sync when focus changes. This is event-triggered, not polling.
    // It fixes apps that set their status-bar appearance before WindowManager reports the new focus.
    private fun scheduleFocusCheck(window: String?) {
        focusCheck?.cancel(false)
        val id = session
        focusCheck = settle.schedule({ checkFocusedAppearance(window, id) }, 120L, TimeUnit.MILLISECONDS)
    }

    private fun checkFocusedAppearance(window: String?, id: Long) {
        if (id != session || focusedWindow != window || !running) return
        val black = readCurrentAppearance()
        synchronized(lock) {
            if (id != session || focusedWindow != window || !running) return
            // A matched window event remains useful when the snapshot format is unavailable.
            if (black == null && window != null &&
                (pendingWindow == window || (lastColour != null && lastColourWindow == window))) return
            cancelPending()
            lastColourWindow = window
            // A failed initial snapshot must clear a colour retained from before sleep.
            if (black == lastColour && black != null) return
            lastColour = black
            lastCommitAt = System.currentTimeMillis()
            try {
                if (black == null) callback?.onColourUnavailable() else callback?.onColourChanged(black)
            } catch (_: Exception) {}
        }
    }

    private fun readCurrentAppearance(): Boolean? {
        return try {
            val snapshot = ProcessBuilder("dumpsys", "-t", "2", "window").redirectErrorStream(true).start()
            var result: Boolean? = null
            BufferedReader(InputStreamReader(snapshot.inputStream)).useLines { lines ->
                for (line in lines) {
                    if (!line.contains("mLastAppearance=", true)) continue
                    val flags = line.substringAfter("mLastAppearance=").trim().substringBefore(' ')
                    val bits = if (flags.startsWith("0x", true)) flags.drop(2).toIntOrNull(16) else flags.toIntOrNull()
                    result = when {
                        bits != null -> bits and android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS != 0
                        flags.isEmpty() -> false
                        flags.contains("LIGHT_STATUS_BARS") -> true
                        flags.split('|').all { it.endsWith("_BARS") } -> false
                        else -> null
                    }
                    break
                }
            }
            try { snapshot.waitFor(2, TimeUnit.SECONDS) } catch (_: Throwable) {}
            if (snapshot.isAlive) snapshot.destroy()
            result
        } catch (_: Throwable) { null }
    }

    private fun schedule(black: Boolean, window: String) = synchronized(lock) {
        pending?.cancel(false); generation++
        val g = generation; pendingColour = black; pendingWindow = window
        pending = settle.schedule({ commit(g) }, 120L, TimeUnit.MILLISECONDS)
    }

    private fun commit(g: Long) {
        synchronized(lock) {
            if (g != generation || !running || pendingWindow != focusedWindow) return
            val colour = pendingColour ?: return
            val now = System.currentTimeMillis()
            val delay = 400L - (now - lastCommitAt)
            if (lastColour != null && delay in 1..400) {
                pending = settle.schedule({ commit(g) }, delay, TimeUnit.MILLISECONDS)
                return
            }
            pending = null; pendingColour = null; pendingWindow = null
            lastColourWindow = focusedWindow
            if (colour == lastColour) return
            lastColour = colour
            lastCommitAt = now
            try { callback?.onColourChanged(colour) } catch (_: Exception) {}
        }
    }

    private fun cancelPending() {
        generation++; pending?.cancel(false); pending = null; pendingColour = null; pendingWindow = null
    }

    private fun extractFocusedWindow(msg: String): String? {
        if (!msg.contains("Changing focus", true)) return null
        return Regex("""(?i)\bto\s+Window\{([0-9a-f]+)\s+""").find(msg)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)
    }

    private data class TraceLine(val at: Long, val pid: String, val tid: String, val msg: String)
    private fun parse(line: String): TraceLine? {
        val m = Regex("""^(\d\d-\d\d) (\d\d):(\d\d):(\d\d)\.(\d{3})\s+(\d+)\s+(\d+)\s+[VDIWEF]\s+WindowManager:\s?(.*)$""").find(line) ?: return null
        val at = (((m.groupValues[2].toLong() * 60 + m.groupValues[3].toLong()) * 60 + m.groupValues[4].toLong()) * 1000 + m.groupValues[5].toLong())
        return TraceLine(at, m.groupValues[6], m.groupValues[7], m.groupValues[8])
    }

    override fun stopMonitor() {
        val log = synchronized(lock) {
            session++
            running = false
            callback = null
            focusCheck?.cancel(false)
            cancelPending()
            process.also { process = null }
        }
        log?.destroy()
    }

    @Keep fun destroy() { stopMonitor(); settle.shutdownNow(); System.exit(0) }
}
