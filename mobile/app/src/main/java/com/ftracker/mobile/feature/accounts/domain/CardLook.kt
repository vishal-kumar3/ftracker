package com.ftracker.mobile.feature.accounts.domain

enum class CardLook(val hex: String) {
    INK("#2A62C4"),
    PLUM("#8E2C59"),
    EMBER("#B65424"),
    TEAL("#1C6A5D"),
    SLATE("#3B4A5E"),
    GRAPHITE("#33363F"),
    OLIVE("#3F5E22"),
    ROYAL("#4B2A8C"),
    CRIMSON("#9B1C2C"),
    BRONZE("#7A4D00"),
    MIDNIGHT("#111A2E"),
    STEEL("#1F4E79");

    companion object {
        /** Saved look, or a stable fallback for accounts with none. */
        // ponytail: legacy accounts with no saved look hash into 12 buckets, so two may share one; backfill a saved look to fix it.
        fun of(colorHex: String?, accountId: String): CardLook {
            return entries.firstOrNull { look -> look.hex.equals(colorHex, ignoreCase = true) }
                ?: entries[accountId.hashCode().mod(entries.size)]
        }

        /** The look used least by [usedLooks]; enum order breaks ties, so a new card gets an unused look while one is free. */
        fun leastUsed(usedLooks: List<CardLook>): CardLook {
            return entries.minBy { look -> usedLooks.count { used -> used == look } }
        }
    }
}
