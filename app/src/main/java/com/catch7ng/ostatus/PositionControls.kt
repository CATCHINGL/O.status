package com.catch7ng.ostatus

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.text.NumberFormat
import kotlin.math.ceil

internal class PositionControls(
    private val host: SettingsPageActivity,
    private val onPositionChanged: () -> Unit,
    private val onAppearanceChanged: () -> Unit
) {
    private val resources get() = host.resources
    private val primary get() = host.primary
    private val secondary get() = host.secondary
    private val cardColor get() = host.cardColor
    private val separator get() = host.separator
    private fun dp(value: Int) = host.dp(value)
    private fun getString(id: Int, vararg args: Any) = host.getString(id, *args)

    private enum class PositionValue(
        val label: Int, val key: String, val default: Float, val range: ClosedFloatingPointRange<Float>,
        val step: Float,
        val affectsPosition: Boolean = true
    ) {
        SIZE(R.string.size, "duo_scale_v3_pct", 100, 50..250, 5),
        HORIZONTAL(R.string.horizontal, "duo_h_offset", 0, -10_000..10_000),
        VERTICAL(R.string.vertical, "duo_v_offset_v2", 0, -10_000..10_000),
        DND(R.string.dnd_avoidance_distance, DndAvoidance.DISTANCE,
            DndAvoidance.DEFAULT_DISTANCE, 0..DndAvoidance.MAX_DISTANCE),
        OUTLINE(R.string.outline_width, OutlineWidth.KEY,
            OutlineWidth.DEFAULT, OutlineWidth.range, OutlineWidth.STEP, affectsPosition = false),
        LOW_BATTERY(R.string.low_battery_threshold, AppearanceSettings.LOW_BATTERY_THRESHOLD,
            AppearanceSettings.DEFAULT_LOW_BATTERY_THRESHOLD, AppearanceSettings.lowBatteryRange,
            affectsPosition = false);

        constructor(
            label: Int, key: String, default: Int, range: IntRange, step: Int = 1, affectsPosition: Boolean = true
        ) : this(label, key, default.toFloat(), range.first.toFloat()..range.last.toFloat(), step.toFloat(), affectsPosition)
    }

    private val prefs by lazy { host.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    private val controlFill get() = if (host.dark) Color.rgb(58, 58, 60) else Color.rgb(229, 229, 234)
    private val numberFields = mutableMapOf<PositionValue, EditText>()
    private var editingField: EditText? = null
    private lateinit var dndSwitch: OStatusSwitch
    private lateinit var dndDistance: ExpandableSetting
    private lateinit var positionSegments: SettingsPageActivity.Segments<String>

    fun finishEditOnOutsideTouch(event: MotionEvent) {
        val field = editingField
        if (event.actionMasked == MotionEvent.ACTION_DOWN && field != null) {
            val location = IntArray(2)
            field.getLocationOnScreen(location)
            val bounds = Rect(location[0], location[1], location[0] + field.width, location[1] + field.height)
            if (!bounds.contains(event.rawX.toInt(), event.rawY.toInt())) {
                finishNumberEdit()
            }
        }
    }

    fun addLayout(content: LinearLayout) {
        positionSegments = host.Segments(listOf("left", "right"), selectedSide(),
            { getString(if (it == "left") R.string.left else R.string.right) }) { side ->
            prefs.edit().putString("duo_side", side).apply()
            applyNow()
        }
        content.addView(positionSegments, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(18) })

        content.addView(SettingsCard(host, cardColor).apply {
            addView(controlRow(PositionValue.SIZE))
        })
        val help = host.helpButton(R.string.position_offset_help) {
            if (host.supportFragmentManager.findFragmentByTag("offset_help") == null) {
                PositionShiftInfoDialog().showNow(host.supportFragmentManager, "offset_help")
            }
        }
        host.addSectionTitle(content, R.string.position_offset, help)
        content.addView(SettingsCard(host, cardColor, separator).apply {
            addView(controlRow(PositionValue.HORIZONTAL))
            addView(controlRow(PositionValue.VERTICAL))
        })
    }

    fun addPositionReset(content: LinearLayout) {
        content.addView(Button(host).apply {
            setText(R.string.reset_to_default)
            textSize = 16f
            isAllCaps = false
            stateListAnimator = null
            setTextColor(primary)
            background = rounded(cardColor, 14)
            setOnClickListener { resetPosition() }
        }, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(20) })
    }

    fun outlineWidthRow(): View = controlRow(PositionValue.OUTLINE)

    fun lowBatteryThresholdRow(): View = controlRow(PositionValue.LOW_BATTERY)

    fun finishOutlineWidthEdit() {
        if (editingField === numberFields[PositionValue.OUTLINE]) finishNumberEdit()
    }

    fun addDndAvoidance(card: SettingsCard) {
        val description = TextView(host).apply {
            setText(R.string.dnd_avoidance_hint)
            textSize = 13f
            setTextColor(secondary)
            setPaddingRelative(0, dp(3), dp(6), 0)
        }
        val title = SettingsRow(host, getString(R.string.dnd_avoidance), primary, description)
        val initiallyEnabled = DndAvoidance.isEnabled(prefs)
        dndDistance = ExpandableSetting(controlRow(PositionValue.DND), initiallyEnabled)
        dndSwitch = title.addToggle(initiallyEnabled) { enabled ->
            if (!enabled && editingField === numberFields[PositionValue.DND]) {
                finishNumberEdit()
            }
            prefs.edit().putBoolean(DndAvoidance.ENABLED, enabled).apply()
            dndDistance.setExpanded(enabled)
            applyNow()
            true
        }
        card.addView(title)
        card.addView(dndDistance)
    }

    private fun resetPosition() {
        finishNumberEdit()
        val edit = prefs.edit().putString("duo_side", "right").remove(DndAvoidance.ENABLED)
        for (control in PositionValue.entries) {
            if (control.affectsPosition) edit.remove(control.key)
        }
        edit.apply()
        for ((control, field) in numberFields) showNumber(field, control)
        val dndEnabled = DndAvoidance.isEnabled(prefs)
        dndSwitch.isOn = dndEnabled
        dndDistance.setExpanded(dndEnabled)
        positionSegments.selection = selectedSide()
        applyNow()
    }

    private fun selectedSide() = if (prefs.getString("duo_side", "right") == "left") "left" else "right"

    private fun controlRow(control: PositionValue): SettingsRow {
        val title = getString(control.label)
        val field = numberField(control)
        numberFields[control] = field
        val lower = formatNumber(control, control.range.start)
        val upper = formatNumber(control, control.range.endInclusive)
        val sample = when (control) {
            // Geist has proportional digits. For example, 200% is wider than 250%.
            PositionValue.SIZE, PositionValue.LOW_BATTERY -> upper.map { if (it.isDigit()) '0' else it }.joinToString("")
            PositionValue.OUTLINE -> String.format(resources.configuration.locales[0], "%.2f", control.range.endInclusive)
            else -> upper
        }
        val controls = object : LinearLayout(host) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                // Geist is applied after the page is populated. Size against the final font,
                // keeping the stepper stationary while editing or changing the value.
                val paint = field.paint
                val digit = paint.measureText("0")
                val bounds = maxOf(paint.measureText(lower), paint.measureText(upper))
                // Six wide digits leave room for a signed four-digit offset and still fit ±10000.
                val target = when (control) {
                    PositionValue.HORIZONTAL, PositionValue.VERTICAL -> 6 * digit
                    else -> paint.measureText(sample) + digit
                }
                val preferred = maxOf(dp(48), ceil(maxOf(bounds, target)).toInt())
                val total = resolveSize(preferred + 3 * dp(48), widthMeasureSpec)
                field.layoutParams.width = minOf(preferred, (total - 3 * dp(36)).coerceAtLeast(0))
                super.onMeasure(MeasureSpec.makeMeasureSpec(total, MeasureSpec.EXACTLY), heightMeasureSpec)
            }
        }.apply {
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            fun buttonParams() = LinearLayout.LayoutParams(0, dp(48), 1f)
            addView(ImageButton(context).apply {
                setImageResource(R.drawable.ic_reset_value)
                scaleType = ImageView.ScaleType.CENTER
                setColorFilter(secondary)
                val ripple = TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
                setBackgroundResource(ripple.resourceId)
                setPadding(0, 0, 0, 0)
                contentDescription = getString(R.string.reset_position_value, title)
                tooltipText = contentDescription
                setOnClickListener {
                    finishNumberEdit()
                    saveNumber(control, control.default)
                    showNumber(field, control)
                }
            }, buttonParams())
            addView(stepButton(control, -1), buttonParams())
            addView(field, LinearLayout.LayoutParams(-2, -2))
            addView(stepButton(control, 1), buttonParams())
        }
        return SettingsRow(host, title, primary).apply {
            minimumHeight = dp(62)
            setPaddingRelative(dp(16), dp(8), dp(12), dp(8))
            label.labelFor = field.id
            addView(controls, LinearLayout.LayoutParams(-2, -2))
        }
    }

    private fun numberField(control: PositionValue): EditText = EditText(host).apply {
        id = View.generateViewId()
        isSingleLine = true
        textSize = 15f
        gravity = Gravity.CENTER
        minimumHeight = dp(48)
        setPadding(0, 0, 0, 0)
        setTextColor(primary)
        val numberFlags = when {
            control == PositionValue.OUTLINE -> InputType.TYPE_NUMBER_FLAG_DECIMAL
            control.range.start < 0f -> InputType.TYPE_NUMBER_FLAG_SIGNED
            else -> 0
        }
        setRawInputType(InputType.TYPE_CLASS_NUMBER or numberFlags)
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        filters = arrayOf(InputFilter.LengthFilter(12))
        background = null
        showNumber(this, control)
        setOnFocusChangeListener { _, editing ->
            if (editing) {
                editingField = this
                if (control == PositionValue.OUTLINE) showNumber(this, control)
                else setText(readNumber(control).toInt().toString())
                selectAll()
            } else {
                if (editingField === this) editingField = null
                parseNumber(control, text.toString())?.let { saveNumber(control, it) }
                showNumber(this, control)
            }
        }
        setOnEditorActionListener { _, action, key ->
            if (action == EditorInfo.IME_ACTION_DONE || key?.keyCode == KeyEvent.KEYCODE_ENTER) {
                if (key == null || key.action == KeyEvent.ACTION_DOWN) finishNumberEdit()
                true
            } else false
        }
    }

    fun finishNumberEdit() {
        val field = editingField ?: return
        field.clearFocus()
        host.focusPage()
        host.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(field.windowToken, 0)
    }

    private fun parseNumber(control: PositionValue, text: String): Float? {
        if (control == PositionValue.OUTLINE) {
            return OutlineWidth.parse(text, resources.configuration.locales[0])
        }
        return text.trim().replace('−', '-').toLongOrNull()?.toFloat()?.coerceIn(control.range)
    }

    private fun storedNumber(control: PositionValue): Float =
        if (control == PositionValue.OUTLINE) OutlineWidth.read(prefs)
        else prefs.getInt(control.key, control.default.toInt()).toFloat()

    private fun readNumber(control: PositionValue) = storedNumber(control).coerceIn(control.range)

    private fun showNumber(field: EditText, control: PositionValue) {
        field.setText(formatNumber(control, readNumber(control)))
    }

    private fun formatNumber(control: PositionValue, value: Float): String {
        val locale = resources.configuration.locales[0]
        return when (control) {
            PositionValue.SIZE, PositionValue.LOW_BATTERY ->
                NumberFormat.getPercentInstance(locale).format(value / 100.0)
            PositionValue.OUTLINE -> OutlineWidth.format(value, locale)
            PositionValue.DND -> String.format(locale, "%d", value.toInt())
            else -> String.format(locale, if (value > 0) "%+d" else "%d", value.toInt())
        }
    }

    private fun saveNumber(control: PositionValue, value: Float) {
        if (storedNumber(control) == value) return
        if (control == PositionValue.OUTLINE) prefs.edit().putFloat(control.key, value).apply()
        else prefs.edit().putInt(control.key, value.toInt()).apply()
        if (control.affectsPosition) applyNow() else onAppearanceChanged()
    }

    private fun stepButton(control: PositionValue, direction: Int): View {
        val handler = Handler(Looper.getMainLooper())
        var repeated = false
        fun step() {
            finishNumberEdit()
            val value = (readNumber(control) + direction * control.step).coerceIn(control.range)
            saveNumber(control, if (control == PositionValue.OUTLINE) OutlineWidth.roundStep(value) else value)
            showNumber(numberFields.getValue(control), control)
        }
        val repeater = object : Runnable {
            override fun run() {
                repeated = true
                step()
                handler.postDelayed(this, 80)
            }
        }
        val button = TextView(host).apply {
            text = if (direction < 0) "−" else "+"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(primary)
            val circle = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(controlFill)
            }
            background = LayerDrawable(arrayOf(circle)).apply {
                setLayerSize(0, dp(36), dp(36))
                setLayerGravity(0, Gravity.CENTER)
            }
            contentDescription = getString(
                if (direction < 0) R.string.decrease_position_value else R.string.increase_position_value,
                getString(control.label)
            )
            isFocusable = true
            setOnClickListener { step() }
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        repeated = false
                        view.isPressed = true
                        handler.postDelayed(repeater, 420)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        handler.removeCallbacks(repeater)
                        view.isPressed = false
                        if (event.actionMasked == MotionEvent.ACTION_UP && !repeated) view.performClick()
                    }
                }
                true
            }
        }
        button.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) = Unit
            override fun onViewDetachedFromWindow(view: View) { handler.removeCallbacks(repeater) }
        })
        return button
    }

    private fun rounded(colour: Int, radius: Int) = GradientDrawable().apply {
        setColor(colour)
        cornerRadius = dp(radius).toFloat()
    }

    private fun applyNow() {
        onPositionChanged()
        if (prefs.getBoolean("duo_enabled", true) && Settings.canDrawOverlays(host)) {
            ContextCompat.startForegroundService(host, Intent(host, StatusBarService::class.java))
        }
    }
}
