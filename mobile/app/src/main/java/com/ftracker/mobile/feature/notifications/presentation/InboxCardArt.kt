package com.ftracker.mobile.feature.notifications.presentation

import androidx.annotation.DrawableRes
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.ftracker.mobile.feature.accounts.presentation.artRes

/** Same art as the account's card on Home; [seed] keeps it stable for a row with no account yet. */
@DrawableRes
fun inboxCardArt(account: AccountEntity?, seed: String): Int =
    CardLook.of(account?.colorHex, account?.id ?: seed).artRes()
