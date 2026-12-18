package com.catch7ng.ostatus

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import kotlin.math.roundToInt

internal class OStatusSwitch(context: Context) : View(context) {
    private val dark get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    var isOn: Boolean = false
        set(value) {
            if (field == value) return
            animator?.cancel()
            field = value
            progress = if (value) 1f else 0f
            invalidate()
        }

    var onToggleRequested: ((Boolean) -> Boolean)? = null
    private var progress = 0f
    private var animator: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        isClickable = true
        isFocusable = true
        setOnClickListener { requestToggle() }
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = android.widget.Switch::class.java.name
        info.isCheckable = true
        info.isChecked = isOn
    }

    fun requestToggle() {
        val requested = !isOn
        val accepted = onToggleRequested?.invoke(requested) ?: true
        if (accepted) setOnAnimated(requested)
    }

    private fun setOnAnimated(value: Boolean) {
        if (isOn == value) return
        val start = progress
        isOn = value
        progress = start
        val target = if (value) 1f else 0f
        animator = ValueAnimator.ofFloat(start, target).apply {
            duration = 180L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Monochrome O.status switch: neutral OFF, black/white ON depending theme.
        val offTrack = if (dark) Color.rgb(58,58,60) else Color.rgb(229,229,234)
        val onTrack = if (dark) Color.WHITE else Color.BLACK
        paint.color = blend(offTrack, onTrack, progress)
        canvas.drawRoundRect(0f, 0f, w, h, h / 2f, h / 2f, paint)

        val pad = (2 * resources.displayMetrics.density).roundToInt().toFloat()
        val radius = (h - pad * 2f) / 2f
        val leftCx = pad + radius
        val rightCx = w - pad - radius
        val cx = leftCx + (rightCx - leftCx) * progress

        paint.color = if (dark && progress > .5f) Color.BLACK else Color.WHITE
        paint.setShadowLayer(resources.displayMetrics.density, 0f, resources.displayMetrics.density, 0x33000000)
        canvas.drawCircle(cx, h / 2f, radius, paint)
        paint.clearShadowLayer()
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        val clamped = t.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * clamped).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * clamped).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * clamped).toInt()
        )
    }
}
