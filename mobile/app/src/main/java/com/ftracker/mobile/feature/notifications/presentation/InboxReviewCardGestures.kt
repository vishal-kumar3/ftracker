package com.ftracker.mobile.feature.notifications.presentation

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.animation.AnimationUtils
import android.widget.FrameLayout
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.components.TriageCardView
import com.ftracker.mobile.feature.notifications.domain.InboxSwipe
import com.ftracker.mobile.feature.notifications.domain.InboxSwipeCommit

data class InboxSwipeTarget(
    val transactionId: String,
    val categoryId: String?
)

class InboxSwipeFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {
    var gestures: InboxReviewCardGestures? = null

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        return gestures?.shouldIntercept(event) ?: super.onInterceptTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

class InboxReviewCardGestures(
    private val swipeArea: InboxSwipeFrameLayout,
    private val card: TriageCardView,
    private val currentTarget: () -> InboxSwipeTarget?,
    private val onCommit: (InboxSwipeCommit, InboxSwipeTarget) -> Unit
) {
    private val touchSlop: Int = ViewConfiguration.get(swipeArea.context).scaledTouchSlop
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var isDragging: Boolean = false
    private var isAnimating: Boolean = false
    private var isHeldOffScreen: Boolean = false
    private var hasFiredThreshold: Boolean = false
    private var progress: Float = 0f
    private var velocityTracker: VelocityTracker? = null
    private var animator: ValueAnimator? = null
    private val fallbackReset: Runnable = Runnable { reset() }

    fun attach(): Unit {
        swipeArea.gestures = this
        swipeArea.setOnTouchListener { view, event ->
            val wasDragging: Boolean = isDragging
            val handled: Boolean = handle(event)
            if (event.actionMasked == MotionEvent.ACTION_UP && !wasDragging) {
                view.performClick()
            }
            handled
        }
    }

    fun isLocked(): Boolean {
        return isAnimating || isHeldOffScreen
    }

    fun snapBack(onSettled: (() -> Unit)? = null): Unit {
        card.removeCallbacks(fallbackReset)
        isDragging = false
        val finish: () -> Unit = {
            isAnimating = false
            isHeldOffScreen = false
            onSettled?.invoke()
        }
        if (!ValueAnimator.areAnimatorsEnabled() || progress == 0f) {
            animator?.cancel()
            animator = null
            setProgress(0f)
            finish()
            return
        }
        isAnimating = true
        animateTo(0f, R.integer.motion_duration_standard, R.interpolator.motion_ease_standard, finish)
    }

    fun reset(): Unit {
        card.removeCallbacks(fallbackReset)
        val running: ValueAnimator? = animator
        animator = null
        running?.cancel()
        setProgress(0f)
        isDragging = false
        isAnimating = false
        isHeldOffScreen = false
        hasFiredThreshold = false
    }

    fun shouldIntercept(event: MotionEvent): Boolean {
        if (isAnimating || isHeldOffScreen) {
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> startTracking(event)
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                if (beginsHorizontalDrag(event)) {
                    return true
                }
            }
        }
        return false
    }

    private fun handle(event: MotionEvent): Boolean {
        if (isAnimating || isHeldOffScreen) {
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startTracking(event)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                if (!isDragging && !beginsHorizontalDrag(event)) {
                    return kotlin.math.abs(event.rawY - downY) <= kotlin.math.abs(event.rawX - downX)
                }
                val width: Int = card.width
                if (width > 0) {
                    setProgress(dragDx(event) / width)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.addMovement(event)
                velocityTracker?.computeCurrentVelocity(1000)
                val vx: Float = velocityTracker?.xVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null
                val dx: Float = progress * card.width
                val commit: InboxSwipeCommit? = if (isDragging && event.actionMasked != MotionEvent.ACTION_CANCEL) {
                    InboxSwipe.commit(dx, vx, card.width)
                } else {
                    null
                }
                isDragging = false
                if (commit == null) {
                    settleBack()
                } else {
                    finish(commit)
                }
                return true
            }
        }
        return false
    }

    private fun startTracking(event: MotionEvent): Unit {
        downX = event.rawX
        downY = event.rawY
        isDragging = false
        hasFiredThreshold = false
        velocityTracker?.recycle()
        velocityTracker = VelocityTracker.obtain()
        velocityTracker?.addMovement(event)
    }

    private fun beginsHorizontalDrag(event: MotionEvent): Boolean {
        val dx: Float = event.rawX - downX
        val dy: Float = event.rawY - downY
        if (kotlin.math.abs(dx) < touchSlop || kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
            return false
        }
        isDragging = true
        swipeArea.parent?.requestDisallowInterceptTouchEvent(true)
        return true
    }

    private fun dragDx(event: MotionEvent): Float {
        val raw: Float = event.rawX - downX
        val slop: Float = touchSlop.toFloat()
        return if (raw >= 0f) (raw - slop).coerceAtLeast(0f) else (raw + slop).coerceAtMost(0f)
    }

    private fun setProgress(value: Float): Unit {
        progress = value.coerceIn(-1f, 1f)
        card.setSwipeProgress(progress)
        val pastCommit: Boolean = kotlin.math.abs(progress) >= COMMIT_FRACTION
        if (isDragging && pastCommit && !hasFiredThreshold) {
            hasFiredThreshold = true
            HapticFeedbacks.performThreshold(card)
        }
        if (!pastCommit) {
            hasFiredThreshold = false
        }
    }

    private fun settleBack(): Unit {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            setProgress(0f)
            return
        }
        animateTo(0f, R.integer.motion_duration_quick, R.interpolator.motion_ease_decelerate, null)
    }

    private fun finish(commit: InboxSwipeCommit): Unit {
        val captured: InboxSwipeTarget = currentTarget() ?: run {
            settleBack()
            return
        }
        if (commit == InboxSwipeCommit.APPROVE) {
            HapticFeedbacks.performConfirm(card)
        } else {
            HapticFeedbacks.performReject(card)
        }
        val target: Float = if (commit == InboxSwipeCommit.APPROVE) 1f else -1f
        val fire: () -> Unit = {
            isAnimating = false
            isHeldOffScreen = true
            val now: InboxSwipeTarget? = currentTarget()
            if (now?.transactionId == captured.transactionId) {
                onCommit(commit, captured)
            }
            card.postDelayed(fallbackReset, FALLBACK_RESET_MS)
        }
        if (!ValueAnimator.areAnimatorsEnabled()) {
            setProgress(target)
            fire()
            return
        }
        isAnimating = true
        animateTo(target, R.integer.motion_duration_standard, R.interpolator.motion_ease_accelerate, fire)
    }

    private fun animateTo(target: Float, durationRes: Int, interpolatorRes: Int, onEnd: (() -> Unit)?): Unit {
        animator?.cancel()
        val next: ValueAnimator = ValueAnimator.ofFloat(progress, target)
        next.duration = card.resources.getInteger(durationRes).toLong()
        next.interpolator = AnimationUtils.loadInterpolator(card.context, interpolatorRes)
        next.addUpdateListener { update: ValueAnimator -> setProgress(update.animatedValue as Float) }
        next.addListener(object : AnimatorListenerAdapter() {
            private var isCancelled: Boolean = false

            override fun onAnimationCancel(animation: Animator): Unit {
                isCancelled = true
            }

            override fun onAnimationEnd(animation: Animator): Unit {
                if (!isCancelled && animator == next) {
                    animator = null
                    onEnd?.invoke()
                }
            }
        })
        animator = next
        next.start()
    }

    private companion object {
        private const val FALLBACK_RESET_MS: Long = 1000L
        // Same 0.3 fraction as InboxSwipe.commit. That constant stays private in domain.
        private const val COMMIT_FRACTION: Float = 0.3f
    }
}
