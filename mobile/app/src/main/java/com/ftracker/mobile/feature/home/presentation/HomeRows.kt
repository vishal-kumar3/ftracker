package com.ftracker.mobile.feature.home.presentation

import android.content.res.ColorStateList
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.ItemHomeRowBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.CardLook

/** One line of a grouped Home card. A row shows either [iconRes] or a card colour [swatchColorRes]. */
data class HomeRow(
    val title: String,
    val subtitle: String,
    val value: String? = null,
    /** Marks [value] as the row's action rather than a figure. */
    val isValueUnderlined: Boolean = false,
    val iconRes: Int = 0,
    val iconTintRes: Int = R.color.c_text_secondary,
    val swatchColorRes: Int = 0,
    val trailingRes: Int = R.drawable.ic_chevron_right,
    val onClick: () -> Unit
)

fun LinearLayout.submitHomeRows(rows: List<HomeRow>): Unit {
    removeAllViews()
    val inflater: LayoutInflater = LayoutInflater.from(context)
    rows.forEachIndexed { index: Int, row: HomeRow ->
        val item: ItemHomeRowBinding = ItemHomeRowBinding.inflate(inflater, this, false)
        item.rowDivider.isVisible = index > 0
        item.rowTitle.text = row.title
        item.rowSubtitle.text = row.subtitle
        item.rowValue.text = row.value.orEmpty()
        item.rowValue.isVisible = row.value != null
        if (row.isValueUnderlined) {
            item.rowValue.paintFlags = item.rowValue.paintFlags or Paint.UNDERLINE_TEXT_FLAG
        }
        item.rowTrailing.setImageResource(row.trailingRes)
        if (row.swatchColorRes != 0) {
            val swatch: GradientDrawable = GradientDrawable()
            swatch.cornerRadius = resources.getDimension(R.dimen.home_chip_radius)
            swatch.setColor(ContextCompat.getColor(context, row.swatchColorRes))
            item.rowIcon.layoutParams = item.rowIcon.layoutParams.apply {
                width = resources.getDimensionPixelSize(R.dimen.home_swatch_width)
                height = resources.getDimensionPixelSize(R.dimen.home_swatch_height)
            }
            item.rowIcon.setImageDrawable(null)
            item.rowIcon.background = swatch
        } else {
            item.rowIcon.setImageResource(row.iconRes)
            item.rowIcon.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(context, row.iconTintRes))
        }
        item.rowContent.contentDescription = context.getString(
            R.string.home_row_description,
            row.title,
            row.subtitle,
            row.value.orEmpty()
        )
        item.rowContent.setOnClickListener { _: View -> row.onClick() }
        addView(item.root, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
}

fun cardColorRes(account: AccountEntity?): Int = when (account?.let { row -> CardLook.of(row.colorHex, row.id) }) {
    CardLook.INK, null -> R.color.card_ink
    CardLook.PLUM -> R.color.card_plum
    CardLook.EMBER -> R.color.card_ember
    CardLook.TEAL -> R.color.card_teal
}
