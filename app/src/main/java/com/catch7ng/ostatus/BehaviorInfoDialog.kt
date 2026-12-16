package com.catch7ng.ostatus

import android.app.Dialog
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.graphics.ColorUtils
import androidx.core.os.bundleOf
import java.text.NumberFormat

internal enum class BehaviorHelp(@StringRes val title: Int, @StringRes val help: Int, @StringRes val explanation: Int) {
    LOW_BATTERY(R.string.low_battery_percentage, R.string.low_battery_help, R.string.low_battery_explanation),
    CHARGING(R.string.charging_icon_enabled, R.string.charging_icon_help, R.string.charging_icon_explanation),
    SEGMENTED(R.string.segmented_battery, R.string.segmented_battery_help, R.string.segmented_battery_explanation),
    POWER_SAVE(R.string.power_save_colour_enabled, R.string.power_save_help, R.string.power_save_explanation),
    BURN_IN(R.string.burn_in_protection, R.string.position_offset_help, R.string.position_offset_explanation),
    DND(R.string.dnd_avoidance, R.string.dnd_avoidance_help, R.string.dnd_avoidance_explanation)
}

private const val TOPIC = "behavior_help"

internal fun SettingsPageActivity.behaviorRow(card: SettingsCard, topic: BehaviorHelp): SettingsRow {
    val help = helpButton(topic.help) {
        if (supportFragmentManager.findFragmentByTag(TOPIC) == null) {
            BehaviorInfoDialog().apply {
                arguments = bundleOf(TOPIC to topic.name)
            }.showNow(supportFragmentManager, TOPIC)
        }
    }
    return SettingsRow(this, getString(topic.title), primary, titleAction = help).also { card.addView(it) }
}

class BehaviorInfoDialog : AppCompatDialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val topic = BehaviorHelp.valueOf(requireNotNull(requireArguments().getString(TOPIC)))
        val builder = AlertDialog.Builder(requireContext())
            .setPositiveButton(android.R.string.ok, null)
        val frame = when (topic) {
            BehaviorHelp.BURN_IN, BehaviorHelp.DND ->
                return builder.setTitle(topic.help).setMessage(topic.explanation).create()
            BehaviorHelp.LOW_BATTERY, BehaviorHelp.CHARGING -> PreviewFrame.ARC
            BehaviorHelp.SEGMENTED -> PreviewFrame.TOP
            BehaviorHelp.POWER_SAVE -> PreviewFrame.FULL
        }

        val ctx = builder.context
        val host = requireActivity() as AppearanceActivity
        val percent = NumberFormat.getPercentInstance(resources.configuration.locales[0])
        val threshold = host.settings.lowBatteryThreshold
        fun label(level: Int) = percent.format(level / 100.0)
        val message = when (topic) {
            BehaviorHelp.LOW_BATTERY, BehaviorHelp.CHARGING -> getString(topic.explanation, label(threshold))
            else -> getString(topic.explanation)
        }

        val comparison = LinearLayout(ctx).apply { isBaselineAligned = false }
        val checks = topic != BehaviorHelp.POWER_SAVE
        val ground = when {
            checks -> PreviewGround.CHECKS
            ColorUtils.calculateLuminance(host.settings.primary(host.dark)) < 0.18 -> PreviewGround.LIGHT
            else -> PreviewGround.DARK
        }
        fun addCard(title: String, sample: IndicatorAppearance) {
            val background = if (ground == PreviewGround.LIGHT) Color.WHITE else Color.BLACK
            val card = if (checks) LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
            } else SettingsCard(ctx, background).apply {
                setPadding(0, host.dp(12), 0, host.dp(8))
            }
            card.addView(TextView(ctx).apply {
                text = title
                setTextColor(when (ground) {
                    PreviewGround.CHECKS -> host.primary
                    PreviewGround.LIGHT -> Color.BLACK
                    PreviewGround.DARK -> Color.WHITE
                })
                textSize = 16f
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(-1, -2, 1f).apply {
                if (checks) bottomMargin = host.dp(6)
            })
            val tile = IndicatorPreviewTile(ctx, ground, if (checks) host.separator else background,
                frame, host.indicatorSize)
            tile.sample.appearance = sample
            card.addView(tile, LinearLayout.LayoutParams(-1, -2))
            comparison.addView(card, LinearLayout.LayoutParams(0, -1, 1f).apply {
                if (comparison.childCount > 0) marginStart = host.dp(10)
            })
        }

        when (topic) {
            BehaviorHelp.LOW_BATTERY -> {
                for (level in listOf(threshold + 10, threshold)) {
                    addCard(label(level), host.previewSample {
                        batteryPercent = level
                        batteryPercentageEnabled = false
                        style = style.copy(lowBatteryPercentageEnabled = true)
                    })
                }
            }
            BehaviorHelp.CHARGING -> {
                addCard(getString(R.string.not_charging), host.previewSample { batteryPercent = threshold })
                addCard(getString(R.string.charging), host.previewSample {
                    batteryPercent = threshold
                    charging = true
                    style = style.copy(chargingIconEnabled = true)
                })
            }
            BehaviorHelp.SEGMENTED -> {
                for (segmented in listOf(true, false)) {
                    val title = getString(if (segmented) R.string.preview_on else R.string.preview_off)
                    addCard(title, host.previewSample {
                        batteryPercent = 74
                        batteryPercentageEnabled = true
                        style = style.copy(segmentedBattery = segmented)
                    })
                }
            }
            BehaviorHelp.POWER_SAVE -> {
                addCard(getString(R.string.preview_off), host.previewSample { batteryPercent = 50 })
                addCard(getString(R.string.preview_on), host.previewSample {
                    batteryPercent = 50
                    powerSaveMode = true
                    style = style.copy(powerSaveColourEnabled = true)
                })
            }
            BehaviorHelp.BURN_IN, BehaviorHelp.DND -> error("Text-only topic")
        }
        return builder.setTitle(topic.title).setPreviewContent(message, comparison).create()
    }

    override fun onStart() {
        super.onStart()
        (requireDialog() as AlertDialog).applySettingsStyle()
    }
}
