package com.ftracker.mobile.core.ui.components

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.LinearLayout
import com.ftracker.mobile.databinding.ComponentSheetHeaderBinding

class SheetHeaderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    private val binding: ComponentSheetHeaderBinding = ComponentSheetHeaderBinding.inflate(
        LayoutInflater.from(context),
        this
    )
    private var onCloseClick: (() -> Unit)? = null

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        binding.sheetClose.isClickable = true
        binding.sheetClose.isFocusable = true
        val ripple: android.util.TypedValue = android.util.TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
        binding.sheetClose.setBackgroundResource(ripple.resourceId)
        binding.sheetClose.setOnClickListener { onCloseClick?.invoke() }
    }

    fun bind(title: String): Unit {
        binding.sheetTitle.text = title
    }

    fun setOnCloseClick(listener: (() -> Unit)?): Unit {
        onCloseClick = listener
    }
}
