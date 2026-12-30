package com.ftracker.mobile.feature.notifications.presentation

import androidx.annotation.DrawableRes
import com.ftracker.mobile.R
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.CardLook

/** Same art as the account's card on Home; [seed] keeps it stable for a row with no account yet. */
@DrawableRes
fun inboxCardArt(account: AccountEntity?, seed: String): Int =
    when (CardLook.of(account?.colorHex, account?.id ?: seed)) {
        CardLook.INK -> R.drawable.art_card_ink
        CardLook.PLUM -> R.drawable.art_card_plum
        CardLook.EMBER -> R.drawable.art_card_ember
        CardLook.TEAL -> R.drawable.art_card_teal
    }
