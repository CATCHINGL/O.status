package com.catch7ng.ostatus

import android.content.Context
import android.graphics.Typeface
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

internal class SettingsPageLayout(
    context: Context,
    colour: Int,
    back: (() -> Unit)?
) : LinearLayout(context) {
    val stickyHeader = LinearLayout(context).apply {
        orientation = VERTICAL
        setPaddingRelative(dp(20), dp(4), dp(20), dp(8))
        setBackgroundResource(R.color.page_background)
        // Draw and hit-test before the rows scrolling underneath, without a shadow.
        translationZ = 1f
        outlineProvider = null
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = GONE
    }
    val body = LinearLayout(context).apply {
        orientation = VERTICAL
        setPaddingRelative(dp(20), dp(4), dp(20), dp(28))
    }
    val footer = FrameLayout(context)
    private val compactTitle = titleView(20f, colour).apply {
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    }
    private val expandedTitle = titleView(34f, colour).apply {
        gravity = Gravity.CENTER
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPaddingRelative(dp(24), 0, dp(24), 0)
    }
    private val scroll = TitleScroll(context)
    private val backButton = back?.let { action ->
        BackChevronView(context).apply { setOnClickListener { action() } }
    }
    private val snap = Runnable {
        val limit = expandedTitle.height
        if (!scroll.dragging && scroll.scrollY in 1 until limit) {
            scroll.smoothScrollTo(0, if (scroll.scrollY * 2 >= limit) limit else 0)
        }
    }

    init {
        orientation = VERTICAL
        isFocusableInTouchMode = true
        descendantFocusability = FOCUS_BEFORE_DESCENDANTS
        setBackgroundResource(R.color.page_background)
        val bar = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPaddingRelative(dp(8), 0, dp(20), 0)
            if (backButton != null) {
                addView(backButton, LayoutParams(dp(48), dp(48)))
            } else {
                compactTitle.setPaddingRelative(dp(12), 0, 0, 0)
            }
            addView(compactTitle, LayoutParams(0, -1, 1f))
        }
        addView(bar, LayoutParams(-1, dp(56)))
        scroll.addView(LinearLayout(context).apply {
            orientation = VERTICAL
            addView(expandedTitle, LayoutParams(-1, dp(1)))
            addView(stickyHeader, LayoutParams(-1, -2))
            addView(body, LayoutParams(-1, -2))
        })
        addView(scroll, LayoutParams(-1, 0, 1f))
        addView(footer, LayoutParams(-1, -2))
        updateHeaderHeight()
        drawTitle(0)
        ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(safe.left, safe.top, safe.right, maxOf(safe.bottom, ime.bottom))
            insets
        }
    }

    fun setTitle(value: CharSequence) {
        compactTitle.text = value
        expandedTitle.text = value
        backButton?.contentDescription = context.getString(R.string.back)
    }

    fun updateHeaderHeight() {
        // Use configuration height so opening the number keyboard doesn't resize the title.
        val available = resources.configuration.screenHeightDp
        val height = dp((available * .32f).toInt().coerceIn(84, 260))
        if (expandedTitle.layoutParams.height != height) {
            expandedTitle.layoutParams = expandedTitle.layoutParams.apply { this.height = height }
        }
    }

    fun scrollOffset() = scroll.scrollY

    fun restoreScroll(offset: Int) {
        scroll.addOnLayoutChangeListener(object : OnLayoutChangeListener {
            override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int,
                                        oldL: Int, oldT: Int, oldR: Int, oldB: Int) {
                scroll.removeOnLayoutChangeListener(this)
                scroll.scrollTo(0, offset)
                drawTitle(scroll.scrollY)
            }
        })
    }

    private fun titleView(size: Float, colour: Int) = TextView(context).apply {
        textSize = size
        gravity = Gravity.CENTER_VERTICAL
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(colour)
        isAccessibilityHeading = true
    }

    private fun drawTitle(y: Int) {
        val progress = (y.toFloat() / expandedTitle.layoutParams.height).coerceIn(0f, 1f)
        expandedTitle.alpha = (1f - progress * 2f).coerceAtLeast(0f)
        compactTitle.alpha = (progress * 2f - 1f).coerceAtLeast(0f)
        expandedTitle.importantForAccessibility = if (progress < .5f) IMPORTANT_FOR_ACCESSIBILITY_YES else IMPORTANT_FOR_ACCESSIBILITY_NO
        compactTitle.importantForAccessibility = if (progress >= .5f) IMPORTANT_FOR_ACCESSIBILITY_YES else IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun scheduleSnap() {
        removeCallbacks(snap)
        if (!scroll.dragging && scroll.scrollY in 1 until expandedTitle.height) postDelayed(snap, 120)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(snap)
        super.onDetachedFromWindow()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()

    private inner class TitleScroll(context: Context) : ScrollView(context) {
        var dragging = false
            private set

        init {
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            // Size the body before ScrollView measures its content so the title can fully collapse.
            val viewportHeight = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
                (MeasureSpec.getSize(heightMeasureSpec) - paddingTop - paddingBottom).coerceAtLeast(0)
            } else {
                0
            }
            if (body.minimumHeight != viewportHeight) body.minimumHeight = viewportHeight
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }

        // Leave a reachable row even when the keyboard makes the viewport very short.
        private val pinnedHeight: Int
            get() = minOf(stickyHeader.height, (height - dp(64)).coerceAtLeast(0))

        private fun positionHeader() {
            if (stickyHeader.visibility == VISIBLE) {
                stickyHeader.translationY = (scrollY + pinnedHeight - stickyHeader.bottom)
                    .coerceAtLeast(0).toFloat()
            }
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            super.onLayout(changed, l, t, r, b)
            positionHeader()
        }

        override fun computeScrollDeltaToGetChildRectOnScreen(rect: Rect): Int {
            val delta = super.computeScrollDeltaToGetChildRectOnScreen(rect)
            if (stickyHeader.visibility != VISIBLE || rect.top < body.top || rect.height() > height - pinnedHeight) {
                return delta
            }
            // Keep focused fields and keyboard navigation below the preview.
            return minOf(delta, rect.top - pinnedHeight - scrollY)
        }

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = true
                    this@SettingsPageLayout.removeCallbacks(snap)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
            }
            val handled = super.dispatchTouchEvent(event)
            if (!dragging) scheduleSnap()
            return handled
        }

        override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
            super.onScrollChanged(l, t, oldl, oldt)
            positionHeader()
            drawTitle(t)
            scheduleSnap()
        }
    }
}
