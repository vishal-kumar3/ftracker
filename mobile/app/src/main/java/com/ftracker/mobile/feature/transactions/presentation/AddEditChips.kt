package com.ftracker.mobile.feature.transactions.presentation

import android.view.LayoutInflater
import androidx.annotation.DrawableRes
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.components.CategoryVisuals
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/** Pill chips shared by the Add screen and the Edit sheet. */
internal fun ChipGroup.addPillChip(
    label: CharSequence,
    @DrawableRes iconRes: Int?,
    checked: Boolean,
    checkable: Boolean = true,
    onClick: () -> Unit
): Chip {
    val chip: Chip = LayoutInflater.from(context).inflate(R.layout.view_addedit_chip, this, false) as Chip
    chip.text = label
    chip.isCheckable = checkable
    chip.isChecked = checked
    chip.isChipIconVisible = iconRes != null
    iconRes?.let { res -> chip.setChipIconResource(res) }
    chip.setOnClickListener { onClick() }
    addView(chip)
    return chip
}

internal fun ChipGroup.addCategoryChip(category: LedgerCategory, checked: Boolean, onClick: () -> Unit): Chip {
    val iconRes: Int? = if (category.emoji == null) CategoryVisuals.forId(category.id).iconRes else null
    return addPillChip(category.displayLabel, iconRes, checked, onClick = onClick)
}
