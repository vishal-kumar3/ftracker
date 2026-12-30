package com.ftracker.mobile.core.ui.components

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.LinearLayout
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.ComponentEmptyStateBinding

enum class EmptyStateKind(
    @DrawableRes val iconRes: Int,
    @ColorRes val iconColorRes: Int,
    @ColorRes val ringColorRes: Int
) {
    INBOX_ZERO(R.drawable.ic_party_popper, R.color.c_brand_marigold, R.color.c_brand_marigold_subtle),
    NO_RESULTS(R.drawable.ic_search, R.color.c_text_secondary, R.color.c_surface_sunken),
    CAPTURE_OFF(R.drawable.ic_bell, R.color.c_accent_default, R.color.c_accent_subtle)
}

data class EmptyStateModel(
    val kind: EmptyStateKind,
    val title: String,
    val body: String,
    val actionLabel: String?,
    val showIcon: Boolean = true
)

class EmptyStateView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    private val binding: ComponentEmptyStateBinding = ComponentEmptyStateBinding.inflate(
        LayoutInflater.from(context),
        this
    )
    private var onActionClick: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        val horizontal: Int = resources.getDimensionPixelSize(R.dimen.space_24)
        val vertical: Int = resources.getDimensionPixelSize(R.dimen.space_32)
        setPadding(horizontal, vertical, horizontal, vertical)
        binding.emptyAction.setOnClickListener { onActionClick?.invoke() }
    }

    fun setOnActionClick(listener: (() -> Unit)?): Unit {
        onActionClick = listener
    }

    fun bind(model: EmptyStateModel): Unit {
        binding.emptyIcon.setImageResource(model.kind.iconRes)
        binding.emptyIcon.imageTintList = ColorStateList.valueOf(
            ContextCompat.getColor(context, model.kind.iconColorRes)
        )
        binding.emptyOuter.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(context, model.kind.ringColorRes)
        )
        binding.emptyOuter.isVisible = model.showIcon
        binding.emptyTitle.text = model.title
        binding.emptyBody.text = model.body
        binding.emptyAction.isVisible = !model.actionLabel.isNullOrBlank()
        binding.emptyAction.text = model.actionLabel.orEmpty()
    }
}
