package com.catch7ng.ostatus

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.view.View
import kotlin.math.min
import kotlin.math.roundToInt

internal enum class PreviewGround(val label: Int) {
    DARK(R.string.colour_black), LIGHT(R.string.colour_white), CHECKS(R.string.checkerboard)
}

// Viewports in the painter's 436 x 436 canvas, shared by colour and behaviour help.
internal enum class PreviewFrame(val width: Float, val height: Float, private val top: Float = 0f) {
    FULL(436f, 436f),
    // Leave room for the round arc caps and the optional outline inside the tile.
    ARC(400f, 340f),
    TOP(256f, 152f),
    // Keep the lower symbol centred at y = 346, with both arc ends in view.
    BOTTOM(400f, 168f, 262f);

    fun focus(sample: IndicatorAppearance) = when (this) {
        FULL -> sample
        ARC, TOP -> sample.copy(center = CenterIcon.None, bottom = BottomIcon.None)
        BOTTOM -> sample.copy(center = CenterIcon.None)
    }

    // Magnify the whole overlay, including its dp outline and the cutout around the top symbol.
    fun position(canvas: Canvas, w: Float, h: Float, nativeSize: Int, sizeLimit: Int, outline: Float) {
        val centre = nativeSize / 2f
        val unit = indicatorUnitPx(nativeSize, outline)
        val centreY = centre + (top + height / 2f - 218f) * unit
        val zoom = if (this == FULL) {
            minOf(w, h, sizeLimit.toFloat()) / nativeSize
        } else {
            // The crops already leave 12 design units around their subject.
            val extra = (outline - 12f * unit).coerceAtLeast(0f)
            min(w / (width * unit + 2 * extra), h / (height * unit + 2 * extra))
        }
        canvas.translate(w / 2f - centre * zoom, h / 2f - centreY * zoom)
        canvas.scale(zoom, zoom)
    }
}

internal enum class PreviewScene(val label: Int) {
    WIFI(R.string.wifi), MOBILE(R.string.single_sim), DUAL_SIM(R.string.dual_sim), AIRPLANE(R.string.flight_mode);

    fun sample(
        style: AppearanceSettings, percentage: Boolean, night: Boolean,
        configure: IndicatorInputs.() -> Unit = {}
    ): IndicatorAppearance =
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
            configure()
        }.appearance()
}

internal fun checkerboardShader(checkSize: Int): BitmapShader {
    val pattern = Bitmap.createBitmap(checkSize * 2, checkSize * 2, Bitmap.Config.ARGB_8888)
    pattern.eraseColor(0xFFF2F2F2.toInt())
    val canvas = Canvas(pattern)
    val square = Paint().apply { color = 0xFFD6D6D6.toInt() }
    val size = checkSize.toFloat()
    canvas.drawRect(0f, 0f, size, size, square)
    canvas.drawRect(size, size, size * 2, size * 2, square)
    return BitmapShader(pattern, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
}

internal class IndicatorSample(
    ground: PreviewGround,
    checkSize: Int,
    private val radius: Float,
    private val borderWidth: Float,
    borderColour: Int,
    private val density: Float,
    private val frame: PreviewFrame,
    private val magnifyFromPx: Int?
) : Drawable() {
    private val painter = IndicatorPainter()
    private val crop = if (frame == PreviewFrame.FULL && magnifyFromPx == null) null else Path()
    private val groundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        when (ground) {
            PreviewGround.DARK -> color = Color.BLACK
            PreviewGround.LIGHT -> color = Color.WHITE
            PreviewGround.CHECKS -> shader = checkerboardShader(checkSize)
        }
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = borderColour }

    var widgetBackground: WidgetBackground? = null
        set(value) {
            if (field == value) return
            field = value
            invalidateSelf()
        }

    var appearance: IndicatorAppearance? = null
        set(value) {
            val focused = value?.let { frame.focus(it) }
            if (field != focused) {
                if (field != null) painter.clearCache()
                field = focused
                invalidateSelf()
            }
        }
    var indicatorSize: Int = Int.MAX_VALUE
        set(value) {
            if (field == value) return
            painter.clearCache()
            field = value
            invalidateSelf()
        }

    override fun onBoundsChange(bounds: Rect) {
        crop?.apply {
            rewind()
            val r = radius - borderWidth
            addRoundRect(borderWidth, borderWidth, bounds.width() - borderWidth, bounds.height() - borderWidth,
                r, r, Path.Direction.CW)
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        val saved = canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        // Only the border paints the outer edge, so the background cannot bleed through its antialiasing.
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, borderPaint)
        val innerRadius = radius - borderWidth
        canvas.drawRoundRect(
            borderWidth, borderWidth, w - borderWidth, h - borderWidth,
            innerRadius, innerRadius, groundPaint
        )
        val sample = appearance
        val nativeSize = magnifyFromPx ?: minOf(indicatorSize, b.width(), b.height())
        if (nativeSize > 0 && sample != null) {
            if (crop != null && (frame != PreviewFrame.FULL || widgetBackground != null)) canvas.clipPath(crop)
            frame.position(canvas, w, h, nativeSize, indicatorSize, sample.outlineWidthPx(nativeSize, density))
            widgetBackground?.draw(canvas, nativeSize)
            painter.draw(canvas, nativeSize, nativeSize, sample, density)
        }
        canvas.restoreToCount(saved)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Android") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

internal class IndicatorPreviewTile(
    context: Context, ground: PreviewGround, borderColour: Int,
    private val frame: PreviewFrame = PreviewFrame.FULL, magnifyFromPx: Int? = null
) : View(context) {
    private val density = resources.displayMetrics.density
    val sample = IndicatorSample(
        ground, (6 * density).roundToInt().coerceAtLeast(1),
        12 * density, density, borderColour, density, frame, magnifyFromPx
    )

    init {
        background = sample
        contentDescription = context.getString(R.string.preview_background, context.getString(ground.label))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        // Comparison cards use the frame's aspect ratio at the available column width.
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, resolveSize((w * frame.height / frame.width).roundToInt(), heightMeasureSpec))
    }
}
