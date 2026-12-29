package com.ftracker.mobile.feature.accounts.domain

import kotlin.math.abs

enum class CardLook(val hex: String) {
    INK("#2A62C4"),
    PLUM("#8E2C59"),
    EMBER("#B65424"),
    TEAL("#1C6A5D");

    companion object {
        fun of(colorHex: String?, accountId: String): CardLook {
            return entries.firstOrNull { look -> look.hex.equals(colorHex, ignoreCase = true) }
                ?: entries[abs(accountId.hashCode() % entries.size)]
        }
    }
}
