package com.catch7ng.ostatus

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Handler
import android.os.Looper

/** Only the current battery image is retained. Radio changes redraw the live foreground. */
internal class BatteryLayer(context: Context? = null) {
    private val store = context?.let { BatterySnapshots(it.applicationContext) }
    private val handler = store?.let { Handler(Looper.getMainLooper()) }
    private var bitmap: Bitmap? = null
    private var previous: IndicatorAppearance? = null
    private var previousDensity = 0f
    private var masks: BatteryCutouts? = null
    private var pending = false
    private val save = Runnable { flush() }

    fun clear() {
        handler?.removeCallbacks(save)
        pending = false
        previous = null
        bitmap = null
        masks = null
        store?.clear()
    }

    fun draw(
        canvas: Canvas, width: Int, height: Int, density: Float, stroke: Float, appearance: IndicatorAppearance,
        cutouts: BatteryCutouts, render: (Canvas) -> Unit
    ) {
        val key = appearance.copy(center = CenterIcon.None, bottom = BottomIcon.None)
        val current = bitmap?.takeIf { it.width == width && it.height == height }
        val restored = store?.take()?.takeIf { it.stroke == stroke }
        if (restored != null) cutouts.restore(stroke, restored.digits)
        if (current == null || key != previous || density != previousDensity) {
            val image = restored?.bitmap?.takeIf {
                it.width == width && it.height == height && density == restored.density && restored.key == key.toString()
            }
            bitmap = image ?: (current ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)).also {
                it.density = Bitmap.DENSITY_NONE
                if (current != null) it.eraseColor(Color.TRANSPARENT)
                render(Canvas(it))
            }
            previous = key
            previousDensity = density
            masks = cutouts
            pending = image == null
            // Debounce edits. Don't write to flash at every percentage or signal change.
            if (handler != null && pending && (cutouts.dirty || current == null)) {
                handler.removeCallbacks(save)
                handler.postDelayed(save, 2000)
                cutouts.dirty = false
            }
        }
        canvas.drawBitmap(checkNotNull(bitmap), 0f, 0f, null)
    }

    fun flush() {
        handler?.removeCallbacks(save)
        if (!pending || store == null) return
        val paths = masks ?: return
        val copy = bitmap?.copy(Bitmap.Config.ARGB_8888, false) ?: return
        store.save(BatterySnapshot(previous.toString(), previousDensity, copy, paths.stroke, paths.digits.copyOf()))
        pending = false
    }
}
