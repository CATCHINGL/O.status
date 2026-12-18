package com.catch7ng.ostatus

import android.graphics.*
import kotlin.math.acos
import kotlin.math.min

internal fun IndicatorAppearance.outlineWidthPx(size: Int, density: Float) =
    outline?.let { minOf(it.widthDp * density, size / 4f) } ?: 0f

// The overlay and its preview crops use the same fit when an outline exceeds the canvas margin.
internal fun indicatorUnitPx(size: Int, outlineWidth: Float) =
    minOf(size / 436f, (size / 2f - outlineWidth) / 200f)

internal class IndicatorPainter(private val layer: BatteryLayer? = null) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val outlinePaint = Paint()
    private val batteryBounds = RectF(237f - 163f, 211f - 163f, 237f + 163f, 211f + 163f)
    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textSize = 92f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val numberBaseline = numberPaint.fontMetrics.run { 60f - (ascent + descent) / 2f }
    private var lastPercent = -1
    private var numberText = ""
    private var numberX = 0f
    private val networkPaint = Paint(numberPaint).apply { textSize = 96f }
    private val networkBounds = mutableMapOf<String, Rect>()
    private var cutout: BatteryCutout? = null
    private val cutouts = BatteryCutouts(numberPaint, numberBaseline)

    fun clearCache() {
        lastPercent = -1
        cutout = null
        cutouts.clear()
        networkBounds.clear()
        layer?.clear()
    }

    private val wifi = WifiShape(offsetY = -6f)
    private val airplaneWifi = WifiShape(scale = 0.94f, offsetY = -18f)
    // Keep Wi-Fi centred in the available space as the dot rows move.
    private val dualWifi = WifiShape(scale = 0.94f, offsetY = -27f + DUAL_DOT_SHIFT / 2f)

    private class WifiShape(scale: Float = 1f, offsetY: Float = 0f) {
        val centerY = 219.625f + offsetY
        val strokeWidth = 21f * scale
        val outer = Path().apply {
            moveTo(171f, 194f)
            cubicTo(205f, 160f, 269f, 160f, 304f, 194f)
        }
        val inner = Path().apply {
            moveTo(199f, 224f)
            cubicTo(220f, 203f, 256f, 203f, 277f, 224f)
        }
        val terminal = Path().apply {
            moveTo(237f, 238f)
            cubicTo(223f, 238f, 215f, 247f, 215f, 255f)
            cubicTo(215f, 262f, 226f, 273f, 233f, 279f)
            cubicTo(236f, 282f, 239f, 282f, 242f, 279f)
            cubicTo(249f, 273f, 260f, 262f, 260f, 255f)
            cubicTo(260f, 247f, 251f, 238f, 237f, 238f)
            close()
        }

        init {
            if (scale != 1f || offsetY != 0f) {
                // Visible bounds including the round outer stroke: [160.5, 158] to [314.5, 281.25].
                val matrix = Matrix().apply {
                    setScale(scale, scale, 237.5f, 219.625f)
                    postTranslate(0f, offsetY)
                }
                outer.transform(matrix)
                inner.transform(matrix)
                terminal.transform(matrix)
            }
        }
    }

    private val chargingBolt = Path().apply {
        // Centred on the percentage label at (237, 60).
        moveTo(244f, 21f)
        quadTo(247f, 18f, 251f, 20f)
        quadTo(254f, 22f, 252f, 26f)
        lineTo(242f, 51f)
        lineTo(260f, 51f)
        quadTo(268f, 51f, 263f, 58f)
        lineTo(230f, 99f)
        quadTo(227f, 102f, 223f, 100f)
        quadTo(220f, 98f, 222f, 94f)
        lineTo(232f, 69f)
        lineTo(214f, 69f)
        quadTo(206f, 69f, 211f, 62f)
        close()
    }

    private val airplane = Path().apply {
        // Original path, rotated 90° clockwise and fitted to the bottom slot once.
        // (x, y) -> (237 + 0.7 * (229 - y), 349 + 0.7 * (x - 237))
        moveTo(297.2f, 349f)
        cubicTo(297.2f, 344.1f, 291.6f, 341.3f, 283.2f, 340.6f)
        lineTo(253.8f, 337.8f)
        lineTo(230f, 298.6f)
        cubicTo(226.5f, 293f, 221.6f, 290.9f, 217.4f, 292.3f)
        cubicTo(213.2f, 293.7f, 212.5f, 299.3f, 214.6f, 304.9f)
        lineTo(226.5f, 337.8f)
        lineTo(202.7f, 337.1f)
        lineTo(189.4f, 320.3f)
        cubicTo(186.6f, 316.8f, 182.4f, 316.1f, 179.6f, 318.2f)
        cubicTo(176.8f, 320.3f, 177.5f, 324.5f, 178.9f, 328f)
        lineTo(187.3f, 349f)
        lineTo(178.9f, 370f)
        cubicTo(177.5f, 373.5f, 176.8f, 377.7f, 179.6f, 379.8f)
        cubicTo(182.4f, 381.9f, 186.6f, 381.2f, 189.4f, 377.7f)
        lineTo(202.7f, 360.9f)
        lineTo(226.5f, 360.2f)
        lineTo(214.6f, 393.1f)
        cubicTo(212.5f, 398.7f, 213.2f, 404.3f, 217.4f, 405.7f)
        cubicTo(221.6f, 407.1f, 226.5f, 405f, 230f, 399.4f)
        lineTo(253.8f, 360.2f)
        lineTo(283.2f, 357.4f)
        cubicTo(291.6f, 356.7f, 297.2f, 353.9f, 297.2f, 349f)
        close()
        transform(Matrix().apply {
            setScale(0.9f, 0.9f, 237f, 349f)
            postTranslate(7f, -3f)
        })
    }

    fun draw(c: Canvas, width: Int, height: Int, appearance: IndicatorAppearance, density: Float) {
        val size = min(width, height)
        if (size <= 0) return
        val outlineWidth = appearance.outlineWidthPx(size, density)
        val outlineColour = appearance.outline?.colour ?: Color.TRANSPARENT
        val s = indicatorUnitPx(size, outlineWidth)
        val stroke = outlineWidth / s
        fun Canvas.position() {
            translate(width / 2f - 237f * s, height / 2f - 211f * s)
            scale(s, s)
        }
        // Only the overlay draws at native size. Keep magnified previews fully vector.
        val cached = layer != null && !appearance.segmentedBattery && appearance.batteryTop != BatteryTop.None
        if (cached) {
            layer.draw(c, width, height, density, stroke, appearance, cutouts) { target ->
                target.position()
                drawBattery(target, appearance, outlineColour, stroke)
            }
        }
        val saved = c.save()
        c.position()
        if (!cached) drawBattery(c, appearance, outlineColour, stroke)
        drawConnectivity(c, appearance.center, appearance.bottom, outlineColour, stroke)
        c.restoreToCount(saved)
    }

    private fun drawConnectivity(
        c: Canvas, center: CenterIcon, bottom: BottomIcon, outlineColour: Int, stroke: Float
    ) {
        if (center is CenterIcon.Wifi) {
            val shape = when {
                bottom is BottomIcon.Airplane -> airplaneWifi
                bottom is BottomIcon.Dots && bottom.signal.otherLevel != null -> dualWifi
                else -> wifi
            }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = shape.strokeWidth
            paint.color = if (center.litArcs >= 2) center.active else center.inactive
            drawPart(outlineColour, stroke) { c.drawPath(shape.outer, it) }
            paint.color = if (center.litArcs >= 1) center.active else center.inactive
            drawPart(outlineColour, stroke) { c.drawPath(shape.inner, it) }
            paint.style = Paint.Style.FILL
            paint.color = center.active
            drawPart(outlineColour, stroke) { c.drawPath(shape.terminal, it) }
        }
        paint.style = Paint.Style.FILL
        if (center is CenterIcon.Bars) {
            val slot = if (bottom == BottomIcon.None) SignalSlot.CENTER else SignalSlot.ABOVE_LABEL
            drawCellular(c, center.signal, slot, outlineColour, stroke)
        }
        when (bottom) {
            is BottomIcon.Dots -> drawCellular(c, bottom.signal, SignalSlot.DOTS, outlineColour, stroke)
            is BottomIcon.Airplane -> {
                paint.color = bottom.colour
                drawPart(outlineColour, stroke) { c.drawPath(airplane, it) }
            }
            is BottomIcon.Network -> {
                val bounds = networkBounds.getOrPut(bottom.label) {
                    Rect().also { networkPaint.getTextBounds(bottom.label, 0, bottom.label.length, it) }
                }
                val labelX = 237f - bounds.exactCenterX()
                val baseline = 338f - bounds.exactCenterY()
                networkPaint.color = bottom.colour
                drawPart(outlineColour, stroke, networkPaint) { c.drawText(bottom.label, labelX, baseline, it) }
            }
            BottomIcon.None -> Unit
        }
    }

    // Render the same glyph once at button size. The segment supplies its selected/unselected tint.
    fun signalIcon(sample: IndicatorAppearance, size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(size / 2f, size / 2f)
        fun fit(x: Float, y: Float, width: Float) {
            val scale = size / width
            canvas.scale(scale, scale)
            canvas.translate(-x, -y)
        }
        val ink = Color.WHITE
        val center = when (val icon = sample.center) {
            is CenterIcon.Wifi -> {
                fit(237.5f, wifi.centerY, 154f)
                CenterIcon.Wifi(2, ink, ink)
            }
            is CenterIcon.Bars -> {
                val dual = icon.signal.otherLevel != null
                val bars = if (dual) BarLayout.DUAL else BarLayout.SINGLE
                val top = bars.bottomAlone - bars.firstHeight - 3 * BAR_STEP_Y
                val bottom = bars.bottomAlone + if (dual) SECONDARY_GAP + SECONDARY_HEIGHT else 0f
                fit(bars.firstX + 1.5f * BAR_STEP_X, (top + bottom) / 2f, 3 * BAR_STEP_X + BAR_WIDTH)
                CenterIcon.Bars(CellularSignal(4, if (dual) 4 else null, ink, ink))
            }
            CenterIcon.None -> {
                val bounds = RectF()
                airplane.computeBounds(bounds, true)
                fit(bounds.centerX(), bounds.centerY(), maxOf(bounds.width(), bounds.height()))
                CenterIcon.None
            }
        }
        val bottom = if (sample.bottom is BottomIcon.Airplane) BottomIcon.Airplane(ink) else BottomIcon.None
        drawConnectivity(canvas, center, bottom, Color.TRANSPARENT, 0f)
        return bitmap
    }

    private inline fun Canvas.withCutout(mask: Path?, draw: () -> Unit) {
        if (mask == null) return draw()
        val saved = save()
        clipOutPath(mask)
        draw()
        restoreToCount(saved)
    }

    private fun drawBattery(c: Canvas, appearance: IndicatorAppearance, outlineColour: Int, stroke: Float) {
        val top = appearance.batteryTop
        val percent = appearance.batteryPercent.coerceIn(0, 100)
        if (top is BatteryTop.Percentage && lastPercent != percent) {
            lastPercent = percent
            numberText = percent.toString()
            numberX = 237f - numberPaint.measureText(numberText) / 2f
        }
        val start = ARC_START
        val sweep = 237f
        val progress = sweep * (percent / 100f)
        fun arc(from: Float, length: Float, mask: BatteryCutout? = null) {
            if (length <= 0f) return
            prepareOutline(outlineColour, stroke, paint)?.let { brush ->
                c.withCutout(mask?.outline) { c.drawArc(batteryBounds, from, length, false, brush) }
            }
            c.withCutout(mask?.fill) { c.drawArc(batteryBounds, from, length, false, paint) }
        }

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = ARC_WIDTH
        paint.strokeCap = Paint.Cap.ROUND
        if (appearance.segmentedBattery && top != BatteryTop.None) {
            val halfGap = when {
                top is BatteryTop.Bolt -> 22f
                percent == 100 -> 39f
                else -> 34f
            }
            val leftSweep = 270f - halfGap - start
            val rightStart = 270f + halfGap
            paint.color = appearance.track
            arc(start, leftSweep)
            arc(rightStart, start + sweep - rightStart)
            paint.color = appearance.batteryColor
            arc(start, minOf(progress, leftSweep))
            arc(rightStart, start + progress - rightStart)
        } else {
            val mask = when (top) {
                is BatteryTop.Percentage -> batteryCutout(numberText, numberX, stroke)
                is BatteryTop.Bolt -> batteryCutout(null, 0f, stroke)
                BatteryTop.None -> null
            }
            // An unoutlined track and progress arc share one clip. Keep outlined layers in paint order.
            val separate = if (stroke > 0f) mask else null
            c.withCutout(if (separate == null) mask?.fill else null) {
                paint.color = appearance.track
                arc(start, sweep, separate)
                paint.color = appearance.batteryColor
                arc(start, progress, separate?.takeIf { progress >= it.clipFromSweep })
            }
        }

        paint.style = Paint.Style.FILL
        when (top) {
            is BatteryTop.Percentage -> {
                numberPaint.color = top.colour
                drawPart(outlineColour, stroke, numberPaint) { c.drawText(numberText, numberX, numberBaseline, it) }
            }
            is BatteryTop.Bolt -> {
                paint.color = top.colour
                drawPart(outlineColour, stroke) { c.drawPath(chargingBolt, it) }
            }
            BatteryTop.None -> Unit
        }
    }

    private class BatteryCutout(
        val label: String?, val stroke: Float, val outline: Path, val fill: Path, val clipFromSweep: Float
    )

    // A short progress arc can end entirely left of both masks. Compute the first possible
    // contact once per cutout, accounting for the round start/end caps and the outline.
    @Suppress("DEPRECATION")
    private fun firstClipSweep(outline: Path, fill: Path, stroke: Float): Float {
        val bounds = RectF()
        outline.computeBounds(bounds, true)
        val left = bounds.left
        fill.computeBounds(bounds, true)
        val limit = min(left, bounds.left) - ARC_WIDTH / 2f - stroke
        val radius = batteryBounds.width() / 2f
        val cosine = ((batteryBounds.centerX() - limit) / radius).coerceIn(0f, 1f)
        val angle = Math.toDegrees(acos(cosine.toDouble())).toFloat()
        // Around the leftmost point (180 degrees), the start cap can already touch the mask.
        val toLeft = 180f - ARC_START
        return if (angle <= toLeft) 0f else toLeft + angle
    }

    private fun batteryCutout(label: String?, x: Float, stroke: Float): BatteryCutout {
        cutout?.let { if (it.label == label && it.stroke == stroke) return it }
        val paths = cutouts.get(label, x, stroke, chargingBolt)
        val clipFrom = if (stroke > 0f) firstClipSweep(paths.outline, paths.fill, stroke) else 0f
        return BatteryCutout(label, stroke, paths.outline, paths.fill, clipFrom).also { cutout = it }
    }

    private enum class SignalSlot { ABOVE_LABEL, CENTER, DOTS }

    // Keep the optical anchors fixed as individual bars light up.
    private enum class BarLayout(
        val firstX: Float, val firstHeight: Float, val radius: Float,
        val bottomAboveLabel: Float, val bottomAlone: Float
    ) {
        SINGLE(181.5f, 51f, 11.5f, 237f, 259f),
        DUAL(179.5f, 46f, 9f, 220f, 238f)
    }

    private fun drawCellular(
        c: Canvas, signal: CellularSignal, slot: SignalSlot, outlineColour: Int, stroke: Float
    ) {
        val other = signal.otherLevel
        val bars = if (other == null) BarLayout.SINGLE else BarLayout.DUAL
        val mainBottom = if (slot == SignalSlot.CENTER) bars.bottomAlone else bars.bottomAboveLabel

        // Paint all outlines first so a wide stroke cannot cover a neighbouring bar.
        fun row(level: Int, secondary: Boolean, outline: Boolean) {
            for (i in 0..3) {
                val colour = if (i < level) signal.active else signal.inactive
                if (outline) {
                    paint.color = outlineColour
                    paint.alpha = Color.alpha(colour) * Color.alpha(outlineColour) / 255
                } else paint.color = colour
                if (slot != SignalSlot.DOTS) {
                    val cx = bars.firstX + BAR_STEP_X * i
                    if (secondary) {
                        val top = mainBottom + SECONDARY_GAP
                        c.drawRoundRect(cx - 10.5f, top, cx + 10.5f, top + SECONDARY_HEIGHT, 7f, 7f, paint)
                    } else {
                        val top = mainBottom - bars.firstHeight - BAR_STEP_Y * i
                        c.drawRoundRect(cx - BAR_WIDTH / 2, top, cx + BAR_WIDTH / 2, mainBottom, bars.radius, bars.radius, paint)
                    }
                } else if (other != null) {
                    val y = (if (secondary) 366f else 322f) + DUAL_DOT_SHIFT
                    c.drawCircle(171f + 44f * i, y, 14f, paint)
                } else {
                    val x = when (i) { 0 -> 143f; 1 -> 202f; 2 -> 272f; else -> 331f }
                    c.drawCircle(x, if (i == 0 || i == 3) 342f else 372f, 18f, paint)
                }
            }
        }
        if (stroke > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f * stroke
            row(signal.dataLevel, false, true)
            if (other != null) row(other, true, true)
        }
        paint.style = Paint.Style.FILL
        row(signal.dataLevel, false, false)
        if (other != null) row(other, true, false)
    }

    private fun prepareOutline(outlineColour: Int, outlineWidth: Float, source: Paint): Paint? {
        if (outlineWidth <= 0f || source.alpha == 0) return null
        outlinePaint.set(source)
        outlinePaint.color = outlineColour
        outlinePaint.alpha = source.alpha * Color.alpha(outlineColour) / 255
        outlinePaint.style = Paint.Style.STROKE
        val fillWidth = if (source.style == Paint.Style.STROKE) source.strokeWidth else 0f
        outlinePaint.strokeWidth = fillWidth + 2 * outlineWidth
        return outlinePaint
    }

    private inline fun drawPart(outlineColour: Int, outlineWidth: Float, source: Paint = paint, draw: (Paint) -> Unit) {
        prepareOutline(outlineColour, outlineWidth, source)?.let(draw)
        draw(source)
    }

    private companion object {
        const val ARC_START = 151.5f
        const val ARC_WIDTH = 26f
        const val BAR_WIDTH = 23f
        const val BAR_STEP_X = 37f
        const val BAR_STEP_Y = 12f
        const val SECONDARY_GAP = 11f
        const val SECONDARY_HEIGHT = 19f
        const val DUAL_DOT_SHIFT = 10f
    }
}
