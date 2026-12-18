package com.catch7ng.ostatus

import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat

abstract class SettingsPageActivity : AppCompatActivity() {
    @get:StringRes protected abstract val pageTitle: Int
    protected abstract fun addSettings(content: LinearLayout)
    protected open val showBackButton = true
    protected open fun createFooter(): View? = null
    private lateinit var page: SettingsPageLayout
    protected val stickyHeader get() = page.stickyHeader
    private var displayedLocales = ""

    internal val dark get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    internal val cardColor get() = if (dark) Color.rgb(28, 28, 30) else Color.WHITE
    internal val primary get() = if (dark) Color.WHITE else Color.BLACK
    internal val secondary get() = if (dark) Color.rgb(142, 142, 147) else Color.rgb(99, 99, 102)
    internal val separator get() = if (dark) Color.rgb(56, 56, 58) else Color.rgb(229, 229, 234)

    internal fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    internal fun addSectionTitle(parent: LinearLayout, @StringRes title: Int, action: View? = null) {
        val label = TextView(this).apply {
            setText(title)
            textSize = 12f
            setTextColor(secondary)
            isAccessibilityHeading = true
        }
        if (action == null) {
            label.setPaddingRelative(dp(16), dp(18), 0, dp(6))
            parent.addView(label)
        } else {
            parent.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPaddingRelative(dp(16), 0, 0, 0)
                addView(label, LinearLayout.LayoutParams(-2, -2))
                addView(action, LinearLayout.LayoutParams(dp(48), dp(48)))
            })
        }
    }

    internal fun helpButton(@StringRes description: Int, vararg args: Any, open: () -> Unit) = ImageButton(this).apply {
        setImageResource(R.drawable.ic_circle_exclamation)
        setColorFilter(secondary)
        val ripple = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
        setBackgroundResource(ripple.resourceId)
        // Leave about 8dp between the title and the circle within the 48dp touch target.
        setPaddingRelative(0, 0, dp(18), 0)
        contentDescription = getString(description, *args)
        setOnClickListener { open() }
    }

    protected fun choiceGroup() = RadioGroup(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply { setColor(cardColor); cornerRadius = dp(14).toFloat() }
        clipToOutline = true
        setPadding(dp(12), 0, dp(12), 0)
        dividerDrawable = GradientDrawable().apply { setColor(separator); setSize(1, 1) }
        showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
    }

    protected fun choiceRow(label: String) = RadioButton(this).apply {
        id = View.generateViewId()
        text = label
        textSize = 16f
        setTextColor(primary)
        buttonTintList = ColorStateList.valueOf(primary)
        minHeight = dp(54)
        setPaddingRelative(dp(8), dp(8), dp(8), dp(8))
    }

    internal inner class Segments<T>(
        private val options: List<T>,
        initial: T,
        label: (T) -> String,
        icon: ((T) -> Bitmap)? = null,
        onSelect: (T) -> Unit
    ) : LinearLayout(this@SettingsPageActivity) {
        var selection = initial
            set(value) {
                field = value
                updateSelection()
            }

        init {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            val vertical = if (icon == null) dp(3) else 0
            setPadding(dp(3), vertical, dp(3), vertical)
            background = GradientDrawable().apply {
                setColor(if (dark) Color.rgb(44, 44, 46) else Color.rgb(229, 229, 234))
                cornerRadius = dp(12).toFloat()
            }
            for (option in options) {
                val button = if (icon != null) ImageButton(context).apply {
                    scaleType = ImageView.ScaleType.CENTER
                    setImageBitmap(icon(option))
                    contentDescription = label(option)
                    tooltipText = contentDescription
                    setPadding(0, 0, 0, 0)
                    minimumHeight = dp(48)
                } else TextView(context).apply {
                    text = label(option)
                    textSize = 15f
                    gravity = Gravity.CENTER
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setPadding(dp(4), dp(4), dp(4), dp(4))
                }
                button.isFocusable = true
                button.setOnClickListener {
                    if (selection != option) {
                        selection = option
                        onSelect(option)
                    }
                }
                addView(button, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            }
            updateSelection()
        }

        private fun updateSelection() {
            options.forEachIndexed { index, option ->
                val button = getChildAt(index)
                button.isSelected = option == selection
                val tint = if (button.isSelected) primary else secondary
                when (button) {
                    is TextView -> button.setTextColor(tint)
                    is ImageButton -> button.setColorFilter(tint)
                }
                button.background = if (button.isSelected) GradientDrawable().apply {
                    setColor(cardColor)
                    cornerRadius = dp(9).toFloat()
                }.let { fill ->
                    if (button is ImageButton) InsetDrawable(fill, 0, dp(3), 0, dp(3)) else fill
                } else null
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT < 35) {
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.TRANSPARENT
        }
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        page = SettingsPageLayout(this, primary, if (showBackButton) {
            { onBackPressedDispatcher.onBackPressed() }
        } else null)
        renderPage()
        setContentView(page)
        savedInstanceState?.let { page.restoreScroll(it.getInt("page_scroll")) }
    }

    internal fun focusPage() { page.requestFocus() }

    protected fun refreshPage() {
        val scroll = page.scrollOffset()
        renderPage()
        page.restoreScroll(scroll)
    }

    private fun renderPage() {
        displayedLocales = resources.configuration.locales.toLanguageTags()
        page.layoutDirection = resources.configuration.layoutDirection
        page.setTitle(getText(pageTitle))
        stickyHeader.removeAllViews()
        page.body.removeAllViews()
        addSettings(page.body)
        page.footer.removeAllViews()
        createFooter()?.let { page.footer.addView(it) }
        stickyHeader.visibility = if (stickyHeader.childCount > 0) View.VISIBLE else View.GONE
        GeistTypography.apply(page)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::page.isInitialized) page.updateHeaderHeight()
        updateLocale()
    }

    override fun onLocalesChanged(locales: LocaleListCompat) {
        super.onLocalesChanged(locales)
        updateLocale()
    }

    private fun updateLocale() {
        if (::page.isInitialized && displayedLocales != resources.configuration.locales.toLanguageTags()) {
            refreshPage()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("page_scroll", page.scrollOffset())
        super.onSaveInstanceState(outState)
    }
}
