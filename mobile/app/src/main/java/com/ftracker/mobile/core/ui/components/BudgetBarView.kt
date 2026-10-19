package com.ftracker.mobile.core.ui.components

import android.animation.ObjectAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.databinding.ComponentBudgetBarBinding
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import java.util.Locale

data class BudgetBarModel(
    val categoryId: String?,
    val label: String,
    val spentMinor: Long,
    val capMinor: Long,
    val paceFraction: Float?,
    val footnote: String?
)

class BudgetBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    private val binding: ComponentBudgetBarBinding = ComponentBudgetBarBinding.inflate(
        LayoutInflater.from(context),
        this
    )
    private var fillAnimator: ObjectAnimator? = null

    init {
        orientation = VERTICAL
        val pad: Int = resources.getDimensionPixelSize(R.dimen.space_16)
        setPadding(pad, pad, pad, pad)
        val shape: MaterialShapeDrawable = MaterialShapeDrawable(
            ShapeAppearanceModel.builder()
                .setAllCornerSizes(resources.getDimension(R.dimen.comp_radius_control_l))
                .build()
        )
        shape.fillColor = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.c_surface_raised))
        background = shape
    }

    fun bind(model: BudgetBarModel): Unit {
        val locale: Locale = Locale.getDefault()
        val visual: CategoryVisual = CategoryVisuals.forId(model.categoryId)
        val progress: BudgetProgress = BudgetProgress.of(model.spentMinor, model.capMinor)
        binding.budgetIcon.setImageResource(visual.iconRes)
        binding.budgetIcon.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(context, visual.fgRes))
        binding.budgetTile.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, visual.bgRes))
        binding.budgetName.text = model.label
        val spent: String = MoneyFormats.formatAbsolute(model.spentMinor, "INR", locale)
        val cap: String = MoneyFormats.formatAbsolute(model.capMinor, "INR", locale)
        binding.budgetSpent.text = spent
        binding.budgetCap.text = context.getString(R.string.component_budget_cap, cap)
        val indicator: Int = when (progress.state) {
            BudgetState.UNDER -> R.color.c_accent_default
            BudgetState.NEAR -> R.color.c_status_warning
            BudgetState.OVER -> R.color.c_status_overdue
        }
        binding.budgetTrack.setIndicatorColor(ContextCompat.getColor(context, indicator))
        animateFill(progress.percent.coerceAtMost(100))
        val pace: Float? = model.paceFraction
        binding.budgetPaceMarker.isVisible = pace != null
        if (pace != null) {
            binding.budgetPaceMarker.doOnLayout {
                placePaceMarker(pace)
            }
        }
        val isOver: Boolean = progress.state == BudgetState.OVER
        binding.budgetOverIcon.isVisible = isOver
        val remaining: String = MoneyFormats.formatAbsolute(progress.remainingMinor, "INR", locale)
        val over: String = MoneyFormats.formatAbsolute(progress.overMinor, "INR", locale)
        binding.budgetFooter.text = if (isOver) {
            context.getString(R.string.component_budget_over, over)
        } else if (model.footnote.isNullOrBlank()) {
            context.getString(R.string.component_budget_left, remaining)
        } else {
            context.getString(R.string.component_budget_left_note, remaining, model.footnote)
        }
        binding.budgetFooter.setTextColor(
            ContextCompat.getColor(context, if (isOver) R.color.c_status_overdue else R.color.c_text_secondary)
        )
        binding.budgetPercent.text = context.getString(R.string.component_budget_percent, progress.percent)
        contentDescription = context.getString(R.string.component_budget_a11y, model.label, progress.percent)
    }

    private fun placePaceMarker(paceFraction: Float): Unit {
        val trackWidth: Float = binding.budgetTrack.width.toFloat()
        val markerWidth: Float = binding.budgetPaceMarker.width.toFloat()
        val fraction: Float = paceFraction.coerceIn(0f, 1f)
        val fromLeft: Float = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) {
            trackWidth - (fraction * trackWidth)
        } else {
            fraction * trackWidth
        }
        binding.budgetPaceMarker.translationX = fromLeft - markerWidth / 2f
    }

    private fun animateFill(target: Int): Unit {
        val bar: LinearProgressIndicator = binding.budgetTrack
        bar.isIndeterminate = false
        bar.max = 100
        fillAnimator?.cancel()
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) {
            bar.progress = target
            return
        }
        fillAnimator = ObjectAnimator.ofInt(bar, "progress", 0, target).apply {
            duration = resources.getInteger(R.integer.motion_duration_emphasized).toLong()
            interpolator = AnimationUtils.loadInterpolator(context, R.interpolator.motion_ease_emphasized)
            start()
        }
    }
}
