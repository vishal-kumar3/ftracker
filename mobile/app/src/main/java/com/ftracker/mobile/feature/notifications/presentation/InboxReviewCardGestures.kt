package com.ftracker.mobile.feature.notifications.presentation

import android.animation.ValueAnimator
import android.util.TypedValue
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.feature.notifications.domain.InboxSwipe
import com.ftracker.mobile.feature.notifications.domain.InboxSwipeCommit
import com.google.android.material.R as MaterialR

class InboxReviewCardGestures(
    private val swipeArea: View,
    private val card: View,
    private val hint: TextView,
    private val onApprove: () -> Unit,
    private val onDiscard: () -> Unit
) {
    private val touchSlop: Int = ViewConfiguration.get(swipeArea.context).scaledTouchSlop
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var isDragging: Boolean = false
    private var isAnimating: Boolean = false
    private var velocityTracker: VelocityTracker? = null
    private val approveOverlay: Int
    private val discardOverlay: Int

    init {
        val typedValue: TypedValue = TypedValue()
        swipeArea.context.theme.resolveAttribute(MaterialR.attr.colorPrimary, typedValue, true)
        approveOverlay = ColorUtils.setAlphaComponent(typedValue.data, (255 * 0.4f).toInt())
        swipeArea.context.theme.resolveAttribute(MaterialR.attr.colorError, typedValue, true)
        discardOverlay = ColorUtils.setAlphaComponent(typedValue.data, (255 * 0.4f).toInt())
    }

    fun attach(): Unit {
        swipeArea.setOnTouchListener { _, event -> handle(event) }
    }

    fun reset(): Unit {
        card.animate().cancel()
        card.translationX = 0f
        card.alpha = 1f
        hint.isVisible = false
        isDragging = false
        isAnimating = false
    }

    private fun handle(event: MotionEvent): Boolean {
        if (isAnimating) {
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                isDragging = false
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain()
                velocityTracker?.addMovement(event)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                val dx: Float = event.rawX - downX
                val dy: Float = event.rawY - downY
                if (!isDragging) {
                    if (kotlin.math.abs(dx) < touchSlop) {
                        return true
                    }
                    if (kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
                        return false
                    }
                    isDragging = true
                }
                card.translationX = dx
                hint.isVisible = kotlin.math.abs(dx) > touchSlop
                if (dx >= 0f) {
                    hint.setText(R.string.inbox_swipe_approve)
                    hint.setBackgroundColor(approveOverlay)
                } else {
                    hint.setText(R.string.inbox_discard)
                    hint.setBackgroundColor(discardOverlay)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.addMovement(event)
                velocityTracker?.computeCurrentVelocity(1000)
                val vx: Float = velocityTracker?.xVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null
                val dx: Float = card.translationX
                val commit: InboxSwipeCommit? = if (
                    isDragging && event.actionMasked != MotionEvent.ACTION_CANCEL
                ) {
                    InboxSwipe.commit(dx, vx, card.width)
                } else {
                    null
                }
                isDragging = false
                if (commit == null) {
                    settleBack()
                    return true
                }
                finish(dx, commit)
                return true
            }
        }
        return false
    }

    private fun settleBack(): Unit {
        hint.isVisible = false
        if (!ValueAnimator.areAnimatorsEnabled()) {
            card.translationX = 0f
            return
        }
        card.animate().translationX(0f).setDuration(ANIMATION_MS).start()
    }

    private fun finish(dx: Float, commit: InboxSwipeCommit): Unit {
        HapticFeedbacks.performConfirm(card)
        val target: Float = if (dx >= 0f) card.width.toFloat() else -card.width.toFloat()
        val action: () -> Unit = if (commit == InboxSwipeCommit.APPROVE) onApprove else onDiscard
        if (!ValueAnimator.areAnimatorsEnabled()) {
            action()
            reset()
            return
        }
        isAnimating = true
        card.animate()
            .translationX(target)
            .alpha(0f)
            .setDuration(ANIMATION_MS)
            .withEndAction {
                action()
                reset()
            }
            .start()
    }

    companion object {
        private const val ANIMATION_MS: Long = 200L
    }
}
