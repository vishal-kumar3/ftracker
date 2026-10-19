package com.ftracker.mobile.core.ui.components

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.LayoutInflater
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
        val visual: CategoryVisual = CategoryVisuals.forId(model.categoryId)
        binding.categoryKeyLabel.text = model.label
        binding.categoryKeyIcon.setImageResource(visual.iconRes)
        binding.categoryKeyIcon.imageTintList = ColorStateList.valueOf(
            ContextCompat.getColor(context, visual.fgRes)
        )
        binding.categoryKeyTile.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(context, visual.bgRes)
        )
        binding.categoryKeyShortcut.isVisible = model.shortcut != null
        binding.categoryKeyShortcut.text = model.shortcut?.let { shortcut: Int ->
            String.format(Locale.getDefault(), "%d", shortcut)
        }.orEmpty()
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
        val strokePx: Int = when (model.state) {
            CategoryKeyState.DEFAULT -> resources.getDimensionPixelSize(R.dimen.comp_stroke)
            CategoryKeyState.SUGGESTED -> resources.getDimensionPixelSize(R.dimen.comp_stroke_focus)
            CategoryKeyState.SELECTED -> 0
        }
        val strokeColor: Int = ContextCompat.getColor(
            context,
            if (model.state == CategoryKeyState.DEFAULT) R.color.c_border_subtle else R.color.c_accent_default
        )
        val fill: Int = ContextCompat.getColor(
            context,
            if (model.state == CategoryKeyState.SELECTED) R.color.c_accent_subtle else R.color.c_surface_raised
        )
        binding.categoryKeyCard.strokeWidth = strokePx
        binding.categoryKeyCard.strokeColor = strokeColor
        binding.categoryKeyCard.setCardBackgroundColor(fill)
        isSelected = model.state == CategoryKeyState.SELECTED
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
}
