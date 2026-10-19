package com.ftracker.mobile.core.ui.components

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.Gravity
import android.view.ViewGroup
import androidx.annotation.DimenRes
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.ContextCompat
import androidx.core.content.withStyledAttributes
import com.ftracker.mobile.R
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel

enum class BankMarkSize(@DimenRes val dimenRes: Int) {
    SMALL(R.dimen.comp_tile_xs),
    MEDIUM(R.dimen.comp_tile_md),
    LARGE(R.dimen.comp_tile_xl)
}

class BankMarkView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.textViewStyle
) : AppCompatTextView(context, attrs, defStyleAttr) {
    var markSize: BankMarkSize = BankMarkSize.MEDIUM
        set(value) {
            field = value
            applySize()
        }

    init {
        gravity = Gravity.CENTER
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setTextAppearance(R.style.TextAppearance_Ftracker_Label_M)
        maxLines = 1
        context.withStyledAttributes(attrs, R.styleable.BankMarkView) {
            markSize = BankMarkSize.entries[
                getInt(R.styleable.BankMarkView_bankMarkSize, BankMarkSize.MEDIUM.ordinal)
            ]
        }
    }

    fun bind(bankCode: String?): Unit {
        val mark: BankMark = BankMarks.forCode(bankCode)
        text = mark.monogram
        setTextColor(ContextCompat.getColor(context, mark.fgRes))
        val shape: MaterialShapeDrawable = MaterialShapeDrawable(
            ShapeAppearanceModel.builder()
                .setAllCornerSizes(resources.getDimension(R.dimen.radius_sm))
                .build()
        )
        shape.fillColor = ColorStateList.valueOf(ContextCompat.getColor(context, mark.bgRes))
        background = shape
        applySize()
    }

    override fun onAttachedToWindow(): Unit {
        super.onAttachedToWindow()
        applySize()
    }

    private fun applySize(): Unit {
        val px: Int = resources.getDimensionPixelSize(markSize.dimenRes)
        minimumWidth = px
        minimumHeight = px
        val params: ViewGroup.LayoutParams = layoutParams ?: return
        params.width = px
        params.height = px
        layoutParams = params
    }
}
