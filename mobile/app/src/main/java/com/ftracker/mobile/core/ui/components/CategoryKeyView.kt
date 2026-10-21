package com.ftracker.mobile.core.ui.components

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.animation.AnimationUtils
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.core.content.withStyledAttributes
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.ComponentCategoryKeyBinding
import java.util.Locale

enum class CategoryKeyState { DEFAULT, SUGGESTED, SELECTED }

data class CategoryKeyModel(
    val categoryId: String?,
    val label: String,
    val shortcut: Int?,
    val state: CategoryKeyState
)

class CategoryKeyView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {
    private val binding: ComponentCategoryKeyBinding = ComponentCategoryKeyBinding.inflate(
        LayoutInflater.from(context),
        this
    )
    private val colorEvaluator: ArgbEvaluator = ArgbEvaluator()
    private var model: CategoryKeyModel? = null
    private var colorAnimator: ValueAnimator? = null
    private var isApplyingColors: Boolean = false
    private var wasPressed: Boolean = false

    init {
        minimumWidth = resources.getDimensionPixelSize(R.dimen.size_touch_min)
        minimumHeight = resources.getDimensionPixelSize(R.dimen.size_touch_min)
        isClickable = true
        isFocusable = true
        context.withStyledAttributes(attrs = intArrayOf(android.R.attr.selectableItemBackground)) {
            foreground = getDrawable(0)
        }
    }

    fun bind(model: CategoryKeyModel): Unit {
        val previous: CategoryKeyModel? = this.model
        this.model = model
        val visual: CategoryVisual = CategoryVisuals.forId(model.categoryId)
        binding.categoryKeyLabel.text = model.label
        binding.categoryKeyIcon.setImageResource(visual.iconRes)
        binding.categoryKeyIcon.imageTintList = ColorStateList.valueOf(
            ContextCompat.getColor(context, visual.fgRes)
        )
        binding.categoryKeyTile.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(context, visual.bgRes)
        )
        val isSelected: Boolean = model.state == CategoryKeyState.SELECTED
        binding.categoryKeyShortcut.isVisible = model.shortcut != null && !isSelected
        binding.categoryKeyShortcut.text = model.shortcut?.let { shortcut: Int ->
            String.format(Locale.getDefault(), "%d", shortcut)
        }.orEmpty()
        binding.categoryKeyCheck.isVisible = isSelected
        binding.categoryKeyBadge.isVisible = model.state == CategoryKeyState.SUGGESTED
        if (model.state == CategoryKeyState.SUGGESTED) {
            val accent: ColorStateList = ColorStateList.valueOf(
                ContextCompat.getColor(context, R.color.c_accent_on_subtle)
            )
            binding.categoryKeyBadge.chipIconTint = accent
            binding.categoryKeyBadge.setTextColor(accent)
            binding.categoryKeyBadge.chipBackgroundColor = ColorStateList.valueOf(
                ContextCompat.getColor(context, R.color.c_accent_subtle)
            )
        }
        val animate: Boolean = previous != null &&
            previous.state != CategoryKeyState.SELECTED &&
            model.state == CategoryKeyState.SELECTED &&
            !isPressed
        applyModelColors(animate)
        this.isSelected = isSelected
        ViewCompat.setStateDescription(
            this,
            if (isSelected) context.getString(R.string.component_selected) else null
        )
        val likely: String? = if (model.state == CategoryKeyState.SUGGESTED) {
            context.getString(R.string.component_likely)
        } else {
            null
        }
        val shortcut: String? = model.shortcut?.let { number: Int ->
            context.getString(R.string.component_shortcut, number)
        }
        contentDescription = joinContentDescription(listOf(model.label, likely, shortcut))
    }

    fun boundModel(): CategoryKeyModel? = model

    override fun setEnabled(enabled: Boolean): Unit {
        super.setEnabled(enabled)
        alpha = if (enabled) 1f else disabledAlpha()
    }

    override fun drawableStateChanged(): Unit {
        super.drawableStateChanged()
        if (isApplyingColors || model == null || isPressed == wasPressed) {
            return
        }
        wasPressed = isPressed
        if (isPressed) {
            colorAnimator?.cancel()
            applyColors(
                fill = ContextCompat.getColor(context, R.color.c_surface_sunken),
                stroke = ContextCompat.getColor(context, R.color.c_border_strong),
                strokeWidth = resources.getDimensionPixelSize(R.dimen.comp_stroke),
                label = binding.categoryKeyLabel.currentTextColor
            )
        } else {
            applyModelColors(animate = false)
        }
    }

    override fun onDetachedFromWindow(): Unit {
        colorAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    private fun applyModelColors(animate: Boolean): Unit {
        val current: CategoryKeyModel = model ?: return
        val target: KeyColors = colorsFor(current.state)
        binding.categoryKeyCard.strokeWidth = target.strokeWidth
        val canTween: Boolean = animate && ValueAnimator.areAnimatorsEnabled()
        if (!canTween) {
            colorAnimator?.cancel()
            applyColors(target.fill, target.stroke, target.strokeWidth, target.label)
            binding.categoryKeyCard.scaleX = 1f
            binding.categoryKeyCard.scaleY = 1f
            return
        }
        val fromFill: Int = binding.categoryKeyCard.cardBackgroundColor.defaultColor
        val fromStroke: Int = binding.categoryKeyCard.strokeColor
        val fromLabel: Int = binding.categoryKeyLabel.currentTextColor
        colorAnimator?.cancel()
        binding.categoryKeyCard.scaleX = SELECTED_SCALE_FROM
        binding.categoryKeyCard.scaleY = SELECTED_SCALE_FROM
        val animator: ValueAnimator = ValueAnimator.ofFloat(0f, 1f)
        animator.duration = resources.getInteger(R.integer.motion_duration_quick).toLong()
        animator.interpolator = AnimationUtils.loadInterpolator(context, R.interpolator.motion_ease_standard)
        animator.addUpdateListener { update: ValueAnimator ->
            val fraction: Float = update.animatedFraction
            applyColors(
                fill = colorEvaluator.evaluate(fraction, fromFill, target.fill) as Int,
                stroke = colorEvaluator.evaluate(fraction, fromStroke, target.stroke) as Int,
                strokeWidth = target.strokeWidth,
                label = colorEvaluator.evaluate(fraction, fromLabel, target.label) as Int
            )
            val scale: Float = SELECTED_SCALE_FROM + (1f - SELECTED_SCALE_FROM) * fraction
            binding.categoryKeyCard.scaleX = scale
            binding.categoryKeyCard.scaleY = scale
        }
        colorAnimator = animator
        animator.start()
    }

    private fun applyColors(fill: Int, stroke: Int, strokeWidth: Int, label: Int): Unit {
        isApplyingColors = true
        binding.categoryKeyCard.strokeWidth = strokeWidth
        binding.categoryKeyCard.strokeColor = stroke
        binding.categoryKeyCard.setCardBackgroundColor(fill)
        binding.categoryKeyLabel.setTextColor(label)
        isApplyingColors = false
    }

    private fun colorsFor(state: CategoryKeyState): KeyColors {
        val fillRes: Int = if (state == CategoryKeyState.SELECTED) {
            R.color.c_accent_subtle
        } else {
            R.color.c_surface_raised
        }
        val strokeRes: Int = if (state == CategoryKeyState.DEFAULT) {
            R.color.c_border_subtle
        } else {
            R.color.c_accent_default
        }
        val strokeWidth: Int = if (state == CategoryKeyState.DEFAULT) {
            resources.getDimensionPixelSize(R.dimen.comp_stroke)
        } else {
            resources.getDimensionPixelSize(R.dimen.comp_stroke_focus)
        }
        val labelRes: Int = if (state == CategoryKeyState.SELECTED) {
            R.color.c_accent_on_subtle
        } else {
            R.color.c_text_primary
        }
        return KeyColors(
            fill = ContextCompat.getColor(context, fillRes),
            stroke = ContextCompat.getColor(context, strokeRes),
            strokeWidth = strokeWidth,
            label = ContextCompat.getColor(context, labelRes)
        )
    }

    private fun disabledAlpha(): Float {
        val value: TypedValue = TypedValue()
        resources.getValue(R.dimen.alpha_disabled, value, true)
        return value.float
    }

    private data class KeyColors(
        val fill: Int,
        val stroke: Int,
        val strokeWidth: Int,
        val label: Int
    )

    private companion object {
        private const val SELECTED_SCALE_FROM: Float = 0.96f
    }
}
