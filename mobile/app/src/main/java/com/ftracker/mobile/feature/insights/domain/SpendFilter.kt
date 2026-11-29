package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.core.transactions.MoneyInSignals
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionTags

/** The one row filter for spend: PeriodSpend, SpendBreakdown, SpendBridge and rewards estimates all use it. */
object SpendFilter {
    enum class Kind { GROSS, REFUND, CASHBACK, SPLIT_PAYBACK, NONE }

    /** Where a debit goes in the bridge. Precedence: own transfer, then card bill, then investment. */
    enum class DebitBucket { SPEND, OWN_TRANSFER, BILL_PAYMENT, INVESTMENT }

    fun isCountable(row: TransactionEntity): Boolean {
        return row.deletedAtEpochMs == null && row.isReviewed && row.possibleDuplicateOfId == null
    }

    fun debitBucket(tags: List<String>): DebitBucket = when {
        tags.contains(MoneyKindTags.OWN_TRANSFER) -> DebitBucket.OWN_TRANSFER
        MoneyKindTags.isBillPayment(tags) -> DebitBucket.BILL_PAYMENT
        tags.contains(MoneyKindTags.INVESTMENT) -> DebitBucket.INVESTMENT
        else -> DebitBucket.SPEND
    }

    /** [hideInvestments]: investment-tagged debits leave spend. Default keeps them in. */
    fun kindOf(row: TransactionEntity, hideInvestments: Boolean = false): Kind {
        if (!isCountable(row)) {
            return Kind.NONE
        }
        val tags: List<String> = TransactionTags.decode(row.tagsJson)
        return when (row.type) {
            "DEBIT" -> when (debitBucket(tags)) {
                DebitBucket.SPEND -> Kind.GROSS
                DebitBucket.INVESTMENT -> if (hideInvestments) Kind.NONE else Kind.GROSS
                else -> Kind.NONE
            }
            "CREDIT" -> when {
                tags.contains(MoneyInSignals.TAG_REFUND) -> Kind.REFUND
                tags.contains(MoneyInSignals.TAG_CASHBACK) -> Kind.CASHBACK
                tags.contains(MoneyKindTags.SPLIT_PAYBACK) -> Kind.SPLIT_PAYBACK
                else -> Kind.NONE
            }
            else -> Kind.NONE
        }
    }

    /** Signed paise: debit +, refund/cashback/split-payback credit -, everything else 0. */
    fun contributionMinor(row: TransactionEntity, hideInvestments: Boolean = false): Long {
        return when (kindOf(row, hideInvestments)) {
            Kind.GROSS -> row.amountMinor
            Kind.REFUND, Kind.CASHBACK, Kind.SPLIT_PAYBACK -> -row.amountMinor
            Kind.NONE -> 0L
        }
    }
}
