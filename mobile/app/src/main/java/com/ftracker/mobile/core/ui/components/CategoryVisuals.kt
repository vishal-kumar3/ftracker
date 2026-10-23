package com.ftracker.mobile.core.ui.components

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.ftracker.mobile.R
import com.google.android.material.chip.Chip

data class CategoryVisual(
    @DrawableRes val iconRes: Int,
    @ColorRes val fgRes: Int,
    @ColorRes val bgRes: Int
)

object CategoryVisuals {
    val UNCATEGORISED: CategoryVisual = CategoryVisual(
        iconRes = R.drawable.ic_tag,
        fgRes = R.color.c_text_tertiary,
        bgRes = R.color.c_surface_sunken
    )

    private val OTHER: CategoryVisual = CategoryVisual(
        iconRes = R.drawable.ic_circle_dashed,
        fgRes = R.color.c_cat_other,
        bgRes = R.color.c_cat_other_bg
    )

    private val CREDIT: CategoryVisual = CategoryVisual(
        iconRes = R.drawable.ic_arrow_down_left,
        fgRes = R.color.c_money_credit,
        bgRes = R.color.c_money_credit_subtle
    )

    private val BY_ID: Map<String, CategoryVisual> = mapOf(
        "dining" to CategoryVisual(R.drawable.ic_utensils, R.color.c_cat_dining, R.color.c_cat_dining_bg),
        "groceries" to CategoryVisual(R.drawable.ic_shopping_cart, R.color.c_cat_groceries, R.color.c_cat_groceries_bg),
        "transport" to CategoryVisual(R.drawable.ic_car, R.color.c_cat_transport, R.color.c_cat_transport_bg),
        "shopping" to CategoryVisual(R.drawable.ic_shopping_bag, R.color.c_cat_shopping, R.color.c_cat_shopping_bg),
        "bills" to CategoryVisual(R.drawable.ic_receipt, R.color.c_cat_bills, R.color.c_cat_bills_bg),
        "health" to CategoryVisual(R.drawable.ic_heart_pulse, R.color.c_cat_health, R.color.c_cat_health_bg),
        "entertainment" to CategoryVisual(R.drawable.ic_clapperboard, R.color.c_cat_entertainment, R.color.c_cat_entertainment_bg),
        "other" to OTHER,
        "income" to CREDIT,
        "transfer" to CategoryVisual(R.drawable.ic_arrow_left_right, R.color.c_cat_other, R.color.c_cat_other_bg),
        "refund" to CategoryVisual(R.drawable.ic_rotate_ccw, R.color.c_money_credit, R.color.c_money_credit_subtle),
        "cashback" to CREDIT,
        "repayment" to CategoryVisual(R.drawable.ic_arrow_left_right, R.color.c_cat_other, R.color.c_cat_other_bg)
    )

    fun forId(id: String?): CategoryVisual {
        if (id == null) {
            return UNCATEGORISED
        }
        return BY_ID[id] ?: OTHER
    }

    /** A custom category's emoji replaces the icon on an `other-bg` tile; otherwise the visual's icon shows. */
    fun bindTile(tile: View, icon: ImageView, emojiView: TextView, visual: CategoryVisual, emoji: String?): Unit {
        val context: Context = tile.context
        emojiView.isVisible = emoji != null
        emojiView.text = emoji.orEmpty()
        icon.isVisible = emoji == null
        if (emoji == null) {
            icon.setImageResource(visual.iconRes)
            icon.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(context, visual.fgRes))
        }
        val bgRes: Int = if (emoji != null) OTHER.bgRes else visual.bgRes
        tile.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, bgRes))
    }
}

fun Chip.bindCategory(categoryId: String?, label: CharSequence, emoji: String? = null): Unit {
    val visual: CategoryVisual = CategoryVisuals.forId(categoryId)
    val fg: ColorStateList = ColorStateList.valueOf(ContextCompat.getColor(context, visual.fgRes))
    text = if (emoji != null) "$emoji $label" else label
    isChipIconVisible = emoji == null
    setChipIconResource(visual.iconRes)
    chipIconTint = fg
    setTextColor(fg)
    chipBackgroundColor = ColorStateList.valueOf(ContextCompat.getColor(context, visual.bgRes))
    chipStrokeWidth = if (categoryId == null) resources.getDimension(R.dimen.comp_stroke) else 0f
    chipStrokeColor = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.c_border_strong))
}
