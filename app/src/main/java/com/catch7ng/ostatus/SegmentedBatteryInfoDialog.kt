package com.catch7ng.ostatus

import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import kotlin.math.roundToInt

class SegmentedBatteryInfoDialog : AppCompatDialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val builder = AlertDialog.Builder(requireContext())
        val ctx = builder.context
        fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

        val content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(4))
            addView(TextView(ctx).apply {
                setText(R.string.segmented_battery_explanation)
                textSize = 15f
            })
        }
        val comparison = LinearLayout(ctx)
        for (segmented in listOf(true, false)) {
            val card = SettingsCard(ctx, Color.BLACK).apply {
                setPadding(0, dp(12), 0, dp(8))
                addView(TextView(ctx).apply {
                    setText(if (segmented) R.string.segmented_battery_on else R.string.segmented_battery_off)
                    setTextColor(Color.WHITE)
                    textSize = 16f
                    gravity = Gravity.CENTER
                })
                addView(BatteryArcExample(ctx, segmented, BatteryTop.Percentage(Color.WHITE)))
                addView(BatteryArcExample(ctx, segmented, BatteryTop.Bolt(Color.WHITE)))
            }
            comparison.addView(card, LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (!segmented) marginStart = dp(10)
            })
        }
        content.addView(comparison, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) })
        return builder.setTitle(R.string.segmented_battery)
            .setView(ScrollView(ctx).apply { addView(content) })
            .setPositiveButton(android.R.string.ok, null)
            .create()
    }

    override fun onStart() {
        super.onStart()
        (requireDialog() as AlertDialog).applySettingsStyle()
    }
}

private class BatteryArcExample(context: Context, segmented: Boolean, top: BatteryTop) : View(context) {
    private val painter = IndicatorPainter()
    private val example = IndicatorAppearance(
        track = Color.WHITE, batteryPercent = 17, batteryColor = Color.WHITE,
        batteryTop = top, segmentedBattery = segmented,
        center = CenterIcon.None, bottom = BottomIcon.None, outline = null
    )

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, resolveSize((w * 152f / 256f).roundToInt(), heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        // Show the top 256 × 152 units of the 436-unit canvas, centred horizontally.
        val saved = canvas.save()
        val scale = width / 256f
        canvas.clipRect(0, 0, width, height)
        canvas.scale(scale, scale)
        canvas.translate((256f - 436f) / 2f, 0f)
        painter.draw(canvas, 436, 436, example, resources.displayMetrics.density)
        canvas.restoreToCount(saved)
    }
}
