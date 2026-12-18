package com.catch7ng.ostatus

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.util.TypedValue
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialogFragment
import java.util.Locale

internal fun colourCode(colour: Int): String =
    if (Color.alpha(colour) == 255) String.format(Locale.ROOT, "#%06X", colour and 0xFFFFFF)
    else String.format(Locale.ROOT, "#%08X", colour)

class IndicatorColourEditor : AppCompatDialogFragment() {
    private val part get() = ColourPart.valueOf(requireArguments().getString("part")!!)
    private lateinit var input: EditText

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val builder = AlertDialog.Builder(requireContext())
        val ctx = builder.context
        val padding = (24 * resources.displayMetrics.density).toInt()
        input = EditText(ctx).apply {
            isSingleLine = true
            minHeight = padding * 2
            val colours = ctx.obtainStyledAttributes(intArrayOf(android.R.attr.textColorPrimary, android.R.attr.textColorSecondary))
            try {
                val primary = colours.getColor(0, currentTextColor)
                val secondary = colours.getColor(1, currentHintTextColor)
                setTextColor(primary)
                setHintTextColor(secondary)
                backgroundTintList = android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
                    intArrayOf(primary, secondary)
                )
                textCursorDrawable = textCursorDrawable?.mutate()?.apply { setTint(primary) }
            } finally { colours.recycle() }
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            filters = arrayOf(InputFilter.LengthFilter(9))
            hint = "#RRGGBB / #AARRGGBB"
            setText(savedInstanceState?.getString("draft") ?: colourCode(requireArguments().getInt("colour")))
            selectAll()
        }
        val holder = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding / 2, padding, 0)
            val palette = listOf("#000000", "#808080", "#FFFFFF", "#3478F6", "#34C759", "#FFCC00", "#FF3B30", "#AF52DE")
            for (colours in palette.chunked(4)) {
                val strip = LinearLayout(ctx)
                for (hex in colours) {
                    val side = padding
                    val chip = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setSize(side, side)
                        setColor(Color.parseColor(hex))
                        setStroke((side / 20).coerceAtLeast(1), Color.GRAY)
                    }
                    val button = ImageButton(ctx).apply {
                        val ripple = TypedValue()
                        ctx.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
                        setBackgroundResource(ripple.resourceId)
                        setPadding(0, 0, 0, 0)
                        scaleType = ImageView.ScaleType.CENTER
                        setImageDrawable(chip)
                        contentDescription = hex
                        setOnClickListener { input.setText(hex); input.selectAll(); input.error = null }
                    }
                    strip.addView(button, LinearLayout.LayoutParams(0, side * 2, 1f))
                }
                addView(strip)
            }
            addView(input, LinearLayout.LayoutParams(-1, -2))
        }
        return builder.setTitle(part.label).setView(holder)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(if (part.canInherit)
                R.string.inherit_colour else R.string.reset_to_default) { _, _ ->
                (requireActivity() as AppearanceActivity).saveColour(part, null)
            }.create()
    }

    override fun onStart() {
        super.onStart()
        val alert = requireDialog() as AlertDialog
        alert.applySettingsStyle()
        if (part.canInherit) {
            alert.getButton(AlertDialog.BUTTON_NEUTRAL).apply {
                val link = context.getDrawable(R.drawable.ic_inherit_colour)?.mutate()
                link?.setTint(currentTextColor)
                setCompoundDrawablesRelativeWithIntrinsicBounds(link, null, null, null)
                compoundDrawablePadding = (4 * resources.displayMetrics.density).toInt()
            }
        }
        alert.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val hex = input.text.toString().trim().removePrefix("#")
            if (!hex.matches(Regex("(?:[0-9a-fA-F]{6}|[0-9a-fA-F]{8})"))) {
                input.error = getString(R.string.invalid_colour)
            } else {
                (requireActivity() as AppearanceActivity).saveColour(part, Color.parseColor("#" + hex))
                dismiss()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("draft", input.text.toString())
    }

    companion object {
        internal fun create(part: ColourPart, colour: Int) = IndicatorColourEditor().apply {
            arguments = Bundle().apply { putString("part", part.name); putInt("colour", colour) }
        }
    }
}
