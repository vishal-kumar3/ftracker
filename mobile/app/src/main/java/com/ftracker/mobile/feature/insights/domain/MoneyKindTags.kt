package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.core.transactions.MoneyInSignals

/** Well-known money-kind tags the user can set (also mirrored in web `moneyKinds.ts`). */
object MoneyKindTags {
    const val OWN_TRANSFER: String = "own_transfer"
    const val INVESTMENT: String = "investment"
    const val SPLIT_PAYBACK: String = "split_payback"
    const val ONE_OFF: String = "one_off"

    /** Correction stored on the row: "Not a one-off" overrides the automatic flag. */
    const val NOT_ONE_OFF: String = "not_one_off"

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
     */
    fun apply(tags: List<String>, selected: Set<String>, wasOneOff: Boolean): List<String> {
        val next: MutableList<String> = tags.filter { tag: String -> tag !in USER_KINDS && tag != NOT_ONE_OFF }.toMutableList()
        next.addAll(USER_KINDS.filter { kind: String -> kind in selected })
        if (ONE_OFF !in selected && wasOneOff) {
            next.add(NOT_ONE_OFF)
        }
        return next
    }
}
