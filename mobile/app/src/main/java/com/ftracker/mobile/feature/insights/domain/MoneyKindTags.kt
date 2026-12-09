package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.core.transactions.MoneyInSignals
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionTags

/** Well-known money-kind tags the user can set (also mirrored in web `moneyKinds.ts`). */
object MoneyKindTags {
    const val OWN_TRANSFER: String = "own_transfer"
    const val INVESTMENT: String = "investment"
    const val SPLIT_PAYBACK: String = "split_payback"
    const val ONE_OFF: String = "one_off"

    /** Correction stored on the row: "Not a one-off" overrides the automatic flag. */
    const val NOT_ONE_OFF: String = "not_one_off"

    /** Correction stored on one of a merchant's spends: the insight strip stops calling that merchant recurring. */
    const val NOT_RECURRING: String = "not_recurring"

    /** The tags a user can toggle on a bridge line, in display order. */
    val USER_KINDS: List<String> = listOf(OWN_TRANSFER, INVESTMENT, SPLIT_PAYBACK, ONE_OFF)

    /** Debits can be transfers, investments or one-offs; only credits can be a friend paying back. */
    fun kindsFor(type: String): List<String> =
        if (type == "CREDIT") listOf(SPLIT_PAYBACK) else listOf(OWN_TRANSFER, INVESTMENT, ONE_OFF)

    fun isBillPayment(tags: List<String>): Boolean =
        tags.contains(MoneyInSignals.TAG_REPAYMENT) || tags.contains(MoneyInSignals.TAG_BILL_PAYMENT)

    /**
     * New tag list after the user picks [selected] kinds. Unticking a one-off that was only auto-flagged
     * ([wasOneOff] without the tag) stores [NOT_ONE_OFF]; ticking it again clears that and stores [ONE_OFF].
     * Money kinds (and [NOT_ONE_OFF]) go first so the [TransactionTags.MAX_TAGS] cap can never drop them.
     */
    fun apply(tags: List<String>, selected: Set<String>, wasOneOff: Boolean): List<String> {
        val kinds: MutableList<String> = USER_KINDS.filter { kind: String -> kind in selected }.toMutableList()
        if (ONE_OFF !in selected && wasOneOff) {
            kinds.add(NOT_ONE_OFF)
        }
        val others: List<String> = tags.filter { tag: String -> tag !in USER_KINDS && tag != NOT_ONE_OFF }
        return (kinds + others).take(TransactionTags.MAX_TAGS)
    }

    /**
     * Tags to save from a correction UI. The one-off state is only touched when the user changed that box
     * ([oneOffChanged]): an auto-flagged one-off (shown ticked, no [ONE_OFF] tag) stays automatic when the user
     * only changes another kind, so neither [ONE_OFF] nor [NOT_ONE_OFF] is written.
     */
    fun applyCorrection(
        tags: List<String>,
        selected: Set<String>,
        wasOneOff: Boolean,
        oneOffChanged: Boolean
    ): List<String> {
        val autoFlagged: Boolean = wasOneOff && !tags.contains(ONE_OFF)
        return if (autoFlagged && !oneOffChanged) {
            apply(tags, selected - ONE_OFF, wasOneOff = false)
        } else {
            apply(tags, selected, wasOneOff)
        }
    }

    /**
     * The newest of [rows] that can take one more tag, so "Not recurring" never pushes out a tag the user set.
     * Null when every row is already at [TransactionTags.MAX_TAGS]. One tagged row is enough to dismiss the merchant.
     */
    fun notRecurringTarget(rows: List<TransactionEntity>): TransactionEntity? = rows
        .sortedWith(compareByDescending<TransactionEntity> { row -> row.occurredAtEpochMs }.thenByDescending { row -> row.id })
        .firstOrNull { row -> TransactionTags.decode(row.tagsJson).size < TransactionTags.MAX_TAGS }
}
