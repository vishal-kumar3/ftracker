package com.ftracker.mobile.feature.accounts.presentation

import com.ftracker.mobile.R
import com.ftracker.mobile.feature.accounts.domain.CardLook

fun CardLook.artRes(): Int {
    return when (this) {
        CardLook.INK -> R.drawable.art_card_ink
        CardLook.PLUM -> R.drawable.art_card_plum
        CardLook.EMBER -> R.drawable.art_card_ember
        CardLook.TEAL -> R.drawable.art_card_teal
        CardLook.SLATE -> R.drawable.art_card_slate
        CardLook.GRAPHITE -> R.drawable.art_card_graphite
        CardLook.OLIVE -> R.drawable.art_card_olive
        CardLook.ROYAL -> R.drawable.art_card_royal
        CardLook.CRIMSON -> R.drawable.art_card_crimson
        CardLook.BRONZE -> R.drawable.art_card_bronze
        CardLook.MIDNIGHT -> R.drawable.art_card_midnight
        CardLook.STEEL -> R.drawable.art_card_steel
    }
}

fun CardLook.colorRes(): Int {
    return when (this) {
        CardLook.INK -> R.color.card_ink
        CardLook.PLUM -> R.color.card_plum
        CardLook.EMBER -> R.color.card_ember
        CardLook.TEAL -> R.color.card_teal
        CardLook.SLATE -> R.color.card_slate
        CardLook.GRAPHITE -> R.color.card_graphite
        CardLook.OLIVE -> R.color.card_olive
        CardLook.ROYAL -> R.color.card_royal
        CardLook.CRIMSON -> R.color.card_crimson
        CardLook.BRONZE -> R.color.card_bronze
        CardLook.MIDNIGHT -> R.color.card_midnight
        CardLook.STEEL -> R.color.card_steel
    }
}

fun CardLook.labelRes(): Int {
    return when (this) {
        CardLook.INK -> R.string.accounts_card_look_ink
        CardLook.PLUM -> R.string.accounts_card_look_plum
        CardLook.EMBER -> R.string.accounts_card_look_ember
        CardLook.TEAL -> R.string.accounts_card_look_teal
        CardLook.SLATE -> R.string.accounts_card_look_slate
        CardLook.GRAPHITE -> R.string.accounts_card_look_graphite
        CardLook.OLIVE -> R.string.accounts_card_look_olive
        CardLook.ROYAL -> R.string.accounts_card_look_royal
        CardLook.CRIMSON -> R.string.accounts_card_look_crimson
        CardLook.BRONZE -> R.string.accounts_card_look_bronze
        CardLook.MIDNIGHT -> R.string.accounts_card_look_midnight
        CardLook.STEEL -> R.string.accounts_card_look_steel
    }
}
