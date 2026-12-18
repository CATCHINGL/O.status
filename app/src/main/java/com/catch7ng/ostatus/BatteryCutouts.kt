package com.catch7ng.ostatus

import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure

/** Paths are in indicator coordinates and immutable once published. */
internal class CutoutPaths(val outline: Path, val fill: Path = outline)

internal class BatteryCutouts(private val paint: Paint, private val baseline: Float) {
    class Digit(val x: Float, val paths: CutoutPaths)

    // 0..9 centred, 11..19 tens, 20..29 units. Slot 10 (leading zero) is unused.
    companion object { const val SLOT_COUNT = 30 }
    val digits = arrayOfNulls<Digit>(SLOT_COUNT)
    var stroke = Float.NaN
        private set
    var dirty = false
    private val advances = FloatArray(2)
    private val border = Paint().apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }

    fun clear(width: Float = Float.NaN) {
        digits.fill(null)
        stroke = width
        dirty = false
    }

    fun restore(width: Float, saved: Array<Digit?>) {
        if (stroke != width) clear(width)
        // Prefetch may finish after the first frame. Keep slots already built for this font.
        for (i in digits.indices) if (digits[i] == null) digits[i] = saved[i]
    }

    fun get(label: String?, x: Float, width: Float, bolt: Path): CutoutPaths {
        if (stroke != width) clear(width)
        if (label == null) return expand(bolt)
        fun glyph(start: Int, end: Int, left: Float) = Path().also {
            paint.getTextPath(label, start, end, left, baseline, it)
        }
        if (label.length > 2) return expand(glyph(0, label.length, x))

        fun digit(base: Int, index: Int, left: Float): CutoutPaths {
            val slot = base + label[index].digitToInt()
            // Proportional digits can move the neighbouring glyph when the label is centred.
            digits[slot]?.let { if (it.x == left) return it.paths }
            val paths = expand(glyph(index, index + 1, left))
            digits[slot] = Digit(left, paths)
            dirty = true
            return paths
        }
        if (label.length == 1) return digit(0, 0, x)
        paint.getTextWidths(label, advances)
        val tens = digit(10, 0, x)
        val units = digit(20, 1, x + advances[0])
        if (stroke > 0f) {
            // The two stroked glyphs use winding fill, just like a single stroked text run.
            return CutoutPaths(
                Path(tens.outline).apply { addPath(units.outline) },
                Path(tens.fill).apply { addPath(units.fill) }
            )
        }
        // Path.op can produce even-odd fills. Appending those would reopen the overlap.
        val combined = Path()
        return if (combined.op(tens.fill, units.fill, Path.Op.UNION)) CutoutPaths(combined)
        else expand(glyph(0, label.length, x))
    }

    private fun expand(symbol: Path): CutoutPaths {
        fun offset(distance: Float) = Path().also {
            border.strokeWidth = 2f * distance
            border.getFillPath(symbol, it)
        }
        val gap = 20f + stroke
        val outline = offset(gap)
        if (stroke > 0f) return CutoutPaths(outline, offset(gap + stroke))

        // Seal counters (0, 6, 8, 9…) once per slot, before combining adjacent digits.
        val contours = PathMeasure(symbol, true)
        val contour = Path()
        do {
            contour.rewind()
            if (contours.getSegment(0f, contours.length, contour, true)) {
                contour.close()
                outline.op(contour, Path.Op.UNION)
            }
        } while (contours.nextContour())
        return CutoutPaths(outline)
    }
}
