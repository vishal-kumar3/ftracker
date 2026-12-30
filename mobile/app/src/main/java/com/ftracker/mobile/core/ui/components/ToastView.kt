package com.ftracker.mobile.core.ui.components

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityManager
import android.view.animation.AnimationUtils
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.ComponentToastBinding
import com.google.android.material.card.MaterialCardView
import kotlin.math.abs

enum class ToastType { UNDO, SUCCESS, ERROR }

data class ToastModel(
    val type: ToastType,
    val message: String,
    val actionLabel: String?
)

class ToastView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.materialCardViewStyle
) : MaterialCardView(context, attrs, defStyleAttr) {
    private val binding: ComponentToastBinding = ComponentToastBinding.inflate(
        LayoutInflater.from(context),
        this
    )
    private val dismissRunnable: Runnable = Runnable { dismiss() }
    private val touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop
    private var onAction: (() -> Unit)? = null
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var swiping: Boolean = false

    init {
        cardElevation = 0f
        radius = resources.getDimension(R.dimen.radius_full)
        setCardBackgroundColor(ContextCompat.getColor(context, R.color.c_surface_inverse))
        isVisible = false
        binding.toastAction.setOnClickListener {
            onAction?.invoke()
            dismiss()
        }
        binding.toastMessage.setOnClickListener { dismiss() }
        binding.toastIcon.setOnClickListener { dismiss() }
    }

    fun show(model: ToastModel, onAction: (() -> Unit)?): Unit {
        removeCallbacks(dismissRunnable)
        animate().cancel()
        binding.toastCountdown.animate().cancel()
        this.onAction = onAction
        bindModel(model)
        val isAnimated: Boolean = ValueAnimator.areAnimatorsEnabled()
        isVisible = true
        binding.toastCountdown.isVisible = model.type == ToastType.UNDO && isAnimated
        val holdMs: Long = recommendedHoldMs()
        if (isAnimated) {
            alpha = 0f
            translationY = resources.getDimension(R.dimen.space_16)
            translationX = 0f
            animate().alpha(1f).translationY(0f)
                .setDuration(resources.getInteger(R.integer.motion_duration_standard).toLong())
                .setInterpolator(AnimationUtils.loadInterpolator(context, R.interpolator.motion_ease_decelerate))
                .start()
            binding.toastCountdown.pivotX = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                binding.toastCountdown.width.toFloat()
            } else {
                0f
            }
            binding.toastCountdown.scaleX = 1f
            binding.toastCountdown.animate().scaleX(0f).setDuration(holdMs)
                .setInterpolator(AnimationUtils.loadInterpolator(context, R.interpolator.motion_ease_linear))
                .start()
        } else {
            alpha = 1f
            translationY = 0f
            translationX = 0f
        }
        if (model.type != ToastType.ERROR) {
            postDelayed(dismissRunnable, holdMs)
        }
    }

    override fun onDetachedFromWindow(): Unit {
        removeCallbacks(dismissRunnable)
        animate().cancel()
        binding.toastCountdown.animate().cancel()
        super.onDetachedFromWindow()
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                swiping = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (isSwipeDismiss(event)) {
                    swiping = true
                    return true
                }
            }
        }
        return super.onInterceptTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                swiping = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isSwipeDismiss(event)) {
                    swiping = true
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (swiping) {
                    dismiss()
                }
                swiping = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    fun dismiss(): Unit {
        removeCallbacks(dismissRunnable)
        binding.toastCountdown.animate().cancel()
        animate().cancel()
        swiping = false
        translationX = 0f
        if (!isVisible) {
            return
        }
        if (!ValueAnimator.areAnimatorsEnabled()) {
            isVisible = false
            return
        }
        animate().alpha(0f).translationY(0f)
            .setDuration(resources.getInteger(R.integer.motion_duration_quick).toLong())
            .setInterpolator(AnimationUtils.loadInterpolator(context, R.interpolator.motion_ease_accelerate))
            .withEndAction { isVisible = false }
            .start()
    }

    private fun isSwipeDismiss(event: MotionEvent): Boolean {
        val dx: Float = event.x - downX
        val dy: Float = event.y - downY
        val horizontal: Boolean = abs(dx) > touchSlop && abs(dx) > abs(dy)
        val down: Boolean = dy > touchSlop && dy > abs(dx)
        return horizontal || down
    }

    private fun bindModel(model: ToastModel): Unit {
        val iconRes: Int = when (model.type) {
            ToastType.UNDO -> R.drawable.ic_undo_2
            ToastType.SUCCESS -> R.drawable.ic_circle_check
            ToastType.ERROR -> R.drawable.ic_wifi_off
        }
        binding.toastIcon.setImageResource(iconRes)
        binding.toastMessage.text = model.message
        val label: String? = model.actionLabel
        binding.toastAction.isVisible = !label.isNullOrBlank()
        binding.toastAction.text = label.orEmpty()
    }

    private fun recommendedHoldMs(): Long {
        val token: Int = resources.getInteger(R.integer.motion_duration_toast_hold)
        val manager: AccessibilityManager? = context.getSystemService(AccessibilityManager::class.java)
        if (manager == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return token.toLong()
        }
        return manager.getRecommendedTimeoutMillis(
            token,
            AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS
        ).toLong()
    }
}
