package com.catch7ng.ostatus

import android.graphics.*
import kotlin.math.min

internal class IndicatorPainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val outlinePaint = Paint()
    private val labelBounds = Rect()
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
    }

    fun draw(c: Canvas, width: Int, height: Int, appearance: IndicatorAppearance, density: Float) {
        val size = min(width, height)
        if (size <= 0) return
        val outline = appearance.outline
        val outlineWidth = outline?.let { minOf(it.widthDp * density, size / 4f) } ?: 0f
        val outlineColour = outline?.colour ?: Color.TRANSPARENT
        // Keep the standard scale when the existing margin fits the outline.
        val s = minOf(size / 436f, (size / 2f - outlineWidth) / 200f)
        fun X(v: Float) = width / 2f + (v - 237f) * s
        fun Y(v: Float) = height / 2f + (v - 211f) * s

        val cx = X(237f); val cy = Y(211f); val r = 163f * s
        val rect = RectF(cx-r, cy-r, cx+r, cy+r)

        val batteryPercent = appearance.batteryPercent
        fun drawArc(start: Float, sweep: Float) =
            drawPart(outlineColour, outlineWidth) { c.drawArc(rect, start, sweep, false, it) }

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 26f * s
        paint.strokeCap = Paint.Cap.ROUND

        if (!appearance.showPercentage) {
            val start = 151.5f
            val sweep = 237f
            paint.color = appearance.track
            drawArc(start, sweep)
            paint.color = appearance.batteryColor
            drawArc(start, sweep * (batteryPercent.coerceIn(0,100)/100f))
        } else {
            // Percentage mode is derived from the ORIGINAL locked C-ring.
            // Same centre, radius, stroke and LOWER ENDPOINTS. Only the top
            // portion is opened to make room for the battery number.
            val originalStart = 151.5f
            val originalEnd = 151.5f + 237f

            // Top opening boundaries. These alter only the upper portion of the
            // original track; the lower endpoints remain exactly at 151.5°/388.5°.
            val isFullBattery = batteryPercent >= 100
            val leftTopEnd = if (isFullBattery) 231f else 236f
            val rightTopStart = if (isFullBattery) 309f else 304f
            val leftSweep = leftTopEnd - originalStart
            val rightSweep = originalEnd - rightTopStart

            paint.color = appearance.track
            drawArc(originalStart, leftSweep)
            drawArc(rightTopStart, rightSweep)

            // Preserve the original battery-progress direction and total 237°
            // scale. The hidden top gap simply clips the part that would pass
            // behind the number.
            val progressEnd = originalStart +
                237f * (batteryPercent.coerceIn(0,100) / 100f)
            paint.color = appearance.batteryColor

            val leftProgressEnd = minOf(progressEnd, leftTopEnd)
            if (leftProgressEnd > originalStart) {
                drawArc(originalStart, leftProgressEnd - originalStart)
            }
            if (progressEnd > rightTopStart) {
                val rightProgressEnd = minOf(progressEnd, originalEnd)
                drawArc(rightTopStart, rightProgressEnd - rightTopStart)
            }

            // Keep the user-approved number scale from the previous preview.
            paint.style = Paint.Style.FILL
            paint.color = appearance.number
            paint.textAlign = Paint.Align.CENTER
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 92f * s
            val fmBattery = paint.fontMetrics
            val batteryTextY = Y(60f) - (fmBattery.ascent + fmBattery.descent)/2f
            val label = batteryPercent.coerceIn(0, 100).toString()
            drawPart(outlineColour, outlineWidth) { c.drawText(label, X(237f), batteryTextY, it) }
        }

        val center = appearance.center
        if (center is CenterIcon.Wifi) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 21f*s; paint.strokeCap = Paint.Cap.ROUND
            Path().also { path ->
                path.moveTo(X(171f),Y(194f)); path.cubicTo(X(205f),Y(160f),X(269f),Y(160f),X(304f),Y(194f))
                paint.color = if (center.litArcs >= 2) center.active else center.inactive
                drawPart(outlineColour, outlineWidth) { c.drawPath(path, it) }
            }
            Path().also { path ->
                path.moveTo(X(199f),Y(224f)); path.cubicTo(X(220f),Y(203f),X(256f),Y(203f),X(277f),Y(224f))
                paint.color = if (center.litArcs >= 1) center.active else center.inactive
                drawPart(outlineColour, outlineWidth) { c.drawPath(path, it) }
            }
            val terminal = Path().apply {
                moveTo(X(237f),Y(238f)); cubicTo(X(223f),Y(238f),X(215f),Y(247f),X(215f),Y(255f))
                cubicTo(X(215f),Y(262f),X(226f),Y(273f),X(233f),Y(279f)); cubicTo(X(236f),Y(282f),X(239f),Y(282f),X(242f),Y(279f))
                cubicTo(X(249f),Y(273f),X(260f),Y(262f),X(260f),Y(255f)); cubicTo(X(260f),Y(247f),X(251f),Y(238f),X(237f),Y(238f)); close()
            }
            paint.style = Paint.Style.FILL; paint.color = center.active
            drawPart(outlineColour, outlineWidth) { c.drawPath(terminal, it) }
        }

        // These shapes use the same design coordinates as the ring.
        val saved = c.save()
        c.translate(X(0f), Y(0f))
        c.scale(s, s)
        val stroke = outlineWidth / s
        paint.style = Paint.Style.FILL
        if (center is CenterIcon.Bars) drawCellular(c, center.signal, true, outlineColour, stroke)
        when (val bottom = appearance.bottom) {
            is BottomIcon.Dots -> drawCellular(c, bottom.signal, false, outlineColour, stroke)
            is BottomIcon.Airplane -> {
                paint.color = bottom.colour
                drawPart(outlineColour, stroke) { c.drawPath(airplane, it) }
            }
            is BottomIcon.Network -> {
                paint.color = bottom.colour
                paint.typeface = Typeface.DEFAULT_BOLD
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = 100f
                paint.getTextBounds(bottom.label, 0, bottom.label.length, labelBounds)
                val baseline = 348f - labelBounds.exactCenterY()
                drawPart(outlineColour, stroke) { c.drawText(bottom.label, 237f, baseline, it) }
            }
            BottomIcon.None -> Unit
        }
        c.restoreToCount(saved)
    }

    private fun drawCellular(
        c: Canvas, signal: CellularSignal, bars: Boolean, outlineColour: Int, stroke: Float
    ) {
        val other = signal.otherLevel
        // Paint all outlines first so a wide stroke cannot cover a neighbouring bar.
        fun row(level: Int, secondary: Boolean, outline: Boolean) {
            for (i in 0..3) {
                val colour = if (i < level) signal.active else signal.inactive
                if (outline) {
                    paint.color = outlineColour
                    paint.alpha = Color.alpha(colour) * Color.alpha(outlineColour) / 255
                } else paint.color = colour
                if (bars) {
                    val left = 159f + 42f * i
                    val bottom = if (secondary) 278f else if (other == null) 264f else 244f
                    val top = if (secondary) 256f else bottom - 46f - 22f * i
                    val radius = if (secondary) 8f else 10f
                    c.drawRoundRect(left, top, left + 30f, bottom, radius, radius, paint)
                } else if (other != null) {
                    c.drawCircle(162f + 50f * i, if (secondary) 372f else 322f, 16f, paint)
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

    private inline fun drawPart(outlineColour: Int, outlineWidth: Float, draw: (Paint) -> Unit) {
        if (outlineWidth > 0f && paint.alpha > 0) {
            outlinePaint.set(paint)
            outlinePaint.color = outlineColour
            outlinePaint.alpha = paint.alpha * Color.alpha(outlineColour) / 255
            outlinePaint.style = Paint.Style.STROKE
            val fillWidth = if (paint.style == Paint.Style.STROKE) paint.strokeWidth else 0f
            outlinePaint.strokeWidth = fillWidth + 2 * outlineWidth
            draw(outlinePaint)
        }
        draw(paint)
    }
}
