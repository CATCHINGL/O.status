package com.catch7ng.ostatus

import android.app.Dialog
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import kotlin.math.roundToInt

class IndicatorColourInfoDialog : AppCompatDialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.auto_theme)
            .setMessage(R.string.shizuku_explanation)
            .setPositiveButton(android.R.string.ok, null)
            .create()

    override fun onStart() {
        super.onStart()
        (requireDialog() as AlertDialog).applySettingsStyle()
    }
}

internal fun AlertDialog.Builder.setPreviewContent(
    message: CharSequence, preview: View, previewHeight: Int = LinearLayout.LayoutParams.WRAP_CONTENT
): AlertDialog.Builder {
    val ctx = context
    fun dp(value: Int) = (value * ctx.resources.displayMetrics.density).roundToInt()
    val content = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(24), dp(12), dp(24), dp(4))
        addView(TextView(ctx).apply {
            text = message
            textSize = 15f
        })
        addView(preview, LinearLayout.LayoutParams(-1, previewHeight).apply { topMargin = dp(16) })
    }
    return setView(ScrollView(ctx).apply { addView(content) })
}

// Use the dialog theme for contrast in both day and night mode.
internal fun AlertDialog.applySettingsStyle() {
    window?.decorView?.let(GeistTypography::apply)
    val attrs = context.obtainStyledAttributes(intArrayOf(android.R.attr.textColorPrimary))
    val colour = try { attrs.getColorStateList(0) } finally { attrs.recycle() }
    if (colour != null) {
        for (which in listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) {
            getButton(which)?.setTextColor(colour)
        }
    }
}
