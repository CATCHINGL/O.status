package com.catch7ng.ostatus

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import kotlin.math.min
import kotlin.math.roundToInt

internal enum class PreviewGround(val label: Int) {
    DARK(R.string.colour_black), LIGHT(R.string.colour_white), CHECKS(R.string.checkerboard)
}

internal enum class PreviewScene(val label: Int) {
    WIFI(R.string.wifi), MOBILE(R.string.single_sim), DUAL_SIM(R.string.dual_sim), AIRPLANE(R.string.flight_mode);

    fun sample(style: AppearanceSettings, percentage: Boolean, night: Boolean): IndicatorAppearance =
        IndicatorInputs(style, percentage, night).apply {
            batteryPercent = 68
            val dual = this@PreviewScene == DUAL_SIM
            cellularLevel = if (dual) 3 else 2
            secondaryCellularLevel = if (dual) 2 else null
            wifiConnected = this@PreviewScene == WIFI
            wifiLevel = 1
            airplaneMode = this@PreviewScene == AIRPLANE
            mobileDataConnected = this@PreviewScene == MOBILE || dual
            cellularNetworkLabel = if (dual) "4G" else "5G"
        }.appearance()
}

internal class IndicatorSample(
    ground: PreviewGround,
    checkSize: Int,
    private val radius: Float,
    private val stroke: Float,
    borderColour: Int,
    private val density: Float
) : Drawable() {
    private val painter = IndicatorPainter()
    private val groundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = when (ground) {
            PreviewGround.DARK -> Color.BLACK
            PreviewGround.LIGHT -> Color.WHITE
            PreviewGround.CHECKS -> 0xFFBBBBBB.toInt()
        }
        if (ground == PreviewGround.CHECKS) {
            val pattern = Bitmap.createBitmap(checkSize * 2, checkSize * 2, Bitmap.Config.ARGB_8888)
            pattern.eraseColor(color)
            val patternCanvas = Canvas(pattern)
            val square = Paint().apply { color = 0xFF606060.toInt() }
            val size = checkSize.toFloat()
            patternCanvas.drawRect(0f, 0f, size, size, square)
            patternCanvas.drawRect(size, size, size * 2, size * 2, square)
            shader = BitmapShader(pattern, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = borderColour
        style = Paint.Style.STROKE
        strokeWidth = stroke
    }

    var appearance: IndicatorAppearance? = null
        set(value) { if (field != value) { field = value; invalidateSelf() } }
    var indicatorSize: Int = Int.MAX_VALUE
        set(value) { if (field != value) { field = value; invalidateSelf() } }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        val saved = canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, groundPaint)
        val half = stroke / 2f
        canvas.drawRoundRect(half, half, w - half, h - half, radius - half, radius - half, border)
        val size = min(indicatorSize, min(b.width(), b.height()))
        canvas.translate((w - size) / 2f, (h - size) / 2f)
        appearance?.let { painter.draw(canvas, size, size, it, density) }
        canvas.restoreToCount(saved)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Android") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

internal fun Context.sampleDrawable(ground: PreviewGround, borderColour: Int): IndicatorSample {
    val density = resources.displayMetrics.density
    return IndicatorSample(
        ground, (6 * density).roundToInt().coerceAtLeast(1),
        12 * density, density, borderColour, density
    )
}
