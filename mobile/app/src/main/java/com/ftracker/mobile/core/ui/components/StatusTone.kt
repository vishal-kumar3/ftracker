package com.ftracker.mobile.core.ui.components

import android.content.res.ColorStateList
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.google.android.material.chip.Chip

enum class StatusTone(
    @DrawableRes val iconRes: Int,
    @ColorRes val fgRes: Int,
    @ColorRes val bgRes: Int
) {
    NEUTRAL(
        iconRes = com.ftracker.mobile.R.drawable.ic_info,
        fgRes = com.ftracker.mobile.R.color.c_text_secondary,
        bgRes = com.ftracker.mobile.R.color.c_surface_sunken
    ),
    ACCENT(
        iconRes = com.ftracker.mobile.R.drawable.ic_sparkles,
        fgRes = com.ftracker.mobile.R.color.c_accent_on_subtle,
        bgRes = com.ftracker.mobile.R.color.c_accent_subtle
    ),
    CREDIT(
        iconRes = com.ftracker.mobile.R.drawable.ic_arrow_down_left,
        fgRes = com.ftracker.mobile.R.color.c_money_credit,
        bgRes = com.ftracker.mobile.R.color.c_money_credit_subtle
    ),
    WARNING(
        iconRes = com.ftracker.mobile.R.drawable.ic_clock,
        fgRes = com.ftracker.mobile.R.color.c_status_warning,
        bgRes = com.ftracker.mobile.R.color.c_status_warning_subtle
    ),
    OVERDUE(
        iconRes = com.ftracker.mobile.R.drawable.ic_triangle_alert,
        fgRes = com.ftracker.mobile.R.color.c_status_overdue,
        bgRes = com.ftracker.mobile.R.color.c_status_overdue_subtle
    ),
    DUPLICATE(
        iconRes = com.ftracker.mobile.R.drawable.ic_layers,
        fgRes = com.ftracker.mobile.R.color.c_status_duplicate,
        bgRes = com.ftracker.mobile.R.color.c_status_duplicate_subtle
    )
}

fun Chip.bindStatus(tone: StatusTone, label: CharSequence): Unit {
    val fg: ColorStateList = ColorStateList.valueOf(ContextCompat.getColor(context, tone.fgRes))
    text = label
    setChipIconResource(tone.iconRes)
    chipIconTint = fg
    setTextColor(fg)
    chipBackgroundColor = ColorStateList.valueOf(ContextCompat.getColor(context, tone.bgRes))
    chipStrokeWidth = 0f
}
