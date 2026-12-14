package com.catch7ng.ostatus

import android.animation.ValueAnimator
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.core.animation.doOnEnd
import kotlin.math.roundToInt

internal class ExpandableSetting(
    private val content: View,
    initiallyExpanded: Boolean
) : FrameLayout(content.context) {
    private var expanded = initiallyExpanded
    private var progress = 1f
    private var animator: ValueAnimator? = null

    init {
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        settle()
    }

    fun setExpanded(value: Boolean) {
        if (expanded == value) return
        expanded = value
        cancelAnimation()
        val target = targetProgress()
        if (progress == target || !isAttachedToWindow || !ValueAnimator.areAnimatorsEnabled()) {
            settle()
            return
        }

        visibility = VISIBLE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        val motion = ValueAnimator.ofFloat(progress, target).apply {
            duration = 300L
            interpolator = DecelerateInterpolator()
            addUpdateListener { updateProgress(it.animatedValue as Float) }
            doOnEnd {
                if (animator === it) {
                    animator = null
                    settle()
                }
            }
        }
        animator = motion
        motion.start()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (progress < 1f) {
            setMeasuredDimension(measuredWidthAndState, (measuredHeight * progress).roundToInt())
        }
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean =
        animator != null || super.onInterceptTouchEvent(event)

    override fun onDetachedFromWindow() {
        cancelAnimation()
        settle()
        super.onDetachedFromWindow()
    }

    private fun targetProgress() = if (expanded) 1f else 0f

    private fun updateProgress(value: Float) {
        if (progress == value) return
        progress = value
        content.alpha = value
        requestLayout()
    }

    private fun cancelAnimation() {
        val previous = animator
        animator = null
        previous?.cancel()
    }

    private fun settle() {
        updateProgress(targetProgress())
        visibility = if (expanded) VISIBLE else GONE
        importantForAccessibility = if (expanded) IMPORTANT_FOR_ACCESSIBILITY_AUTO
            else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        descendantFocusability = if (expanded) FOCUS_AFTER_DESCENDANTS else FOCUS_BLOCK_DESCENDANTS
    }
}
