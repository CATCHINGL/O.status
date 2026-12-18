package com.catch7ng.ostatus

import android.app.Dialog
import android.os.Bundle
import android.text.Annotation
import android.text.SpannableString
import android.text.style.DynamicDrawableSpan
import android.text.style.ImageSpan
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.os.bundleOf
import java.text.NumberFormat
import kotlin.math.roundToInt

class ColourPartInfoDialog : AppCompatDialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val part = ColourPart.valueOf(requireNotNull(requireArguments().getString("part")))
        val explanation = requireNotNull(part.explanation)
        val builder = AlertDialog.Builder(requireContext())
            .setTitle(part.label)
            .setPositiveButton(android.R.string.ok, null)
        if (part == ColourPart.PRIMARY) return builder.setMessage(explanation).create()

        val host = requireActivity() as AppearanceActivity
        val message = if (part == ColourPart.LOW_BATTERY) {
            val percent = NumberFormat.getPercentInstance(resources.configuration.locales[0])
            getString(explanation, percent.format(host.settings.lowBatteryThreshold / 100.0))
        } else getString(explanation)

        val frame = when (part) {
            ColourPart.BOLT, ColourPart.NUMBER -> PreviewFrame.TOP
            ColourPart.MOBILE, ColourPart.AIRPLANE -> PreviewFrame.BOTTOM
            else -> PreviewFrame.FULL
        }
        val preview = IndicatorPreviewTile(builder.context, PreviewGround.CHECKS, host.separator,
            frame, host.indicatorSize)
        preview.sample.indicatorSize = host.dp(108)
        preview.sample.widgetBackground = host.previewBackground
        preview.sample.appearance = sample(part, host)
        return builder.setPreviewContent(message, preview, previewHeight = host.dp(128)).create()
    }

    // Make the selected part visible without changing the user's switches.
    private fun sample(part: ColourPart, host: AppearanceActivity): IndicatorAppearance {
        val scene = when (part) {
            ColourPart.MOBILE -> PreviewScene.MOBILE
            ColourPart.SIGNAL -> PreviewScene.DUAL_SIM
            ColourPart.AIRPLANE -> PreviewScene.AIRPLANE
            ColourPart.WIFI -> PreviewScene.WIFI
            else -> null
        }
        return host.previewSample(scene) {
            when (part) {
                ColourPart.CHARGING -> charging = true
                ColourPart.BOLT -> {
                    charging = true
                    style = style.copy(chargingIconEnabled = true)
                }
                ColourPart.POWER_SAVE -> {
                    powerSaveMode = true
                    style = style.copy(powerSaveColourEnabled = true)
                }
                ColourPart.NUMBER -> batteryPercentageEnabled = true
                ColourPart.LOW_BATTERY -> batteryPercent = style.lowBatteryThreshold
                ColourPart.SIGNAL -> mobileDataConnected = false
                else -> Unit
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val alert = requireDialog() as AlertDialog
        alert.applySettingsStyle()
        alert.findViewById<TextView>(android.R.id.message)?.showInheritanceIcon()
    }

    // The translated annotation supplies both the inline position and the spoken label.
    private fun TextView.showInheritanceIcon() {
        val message = SpannableString(text)
        val marker = message.getSpans(0, message.length, Annotation::class.java)
            .firstOrNull { it.key == "icon" && it.value == "inherit" } ?: return
        val link = context.getDrawable(R.drawable.ic_inherit_colour)?.mutate() ?: return
        val size = textSize.roundToInt()
        link.setBounds(0, 0, size, size)
        link.setTint(currentTextColor)
        message.setSpan(ImageSpan(link, DynamicDrawableSpan.ALIGN_CENTER),
            message.getSpanStart(marker), message.getSpanEnd(marker), message.getSpanFlags(marker))
        message.removeSpan(marker)
        text = message
    }

    companion object {
        internal fun create(part: ColourPart) = ColourPartInfoDialog().apply {
            arguments = bundleOf("part" to part.name)
        }
    }
}
