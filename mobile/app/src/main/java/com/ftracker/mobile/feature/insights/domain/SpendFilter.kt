package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.core.transactions.MoneyInSignals
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionTags

/** The one row filter for spend: PeriodSpend, SpendBreakdown and rewards estimates all use it. */
object SpendFilter {
    enum class Kind { GROSS, REFUND, CASHBACK, NONE }

    fun isCountable(row: TransactionEntity): Boolean {
        return row.deletedAtEpochMs == null && row.isReviewed && row.possibleDuplicateOfId == null
    }

    fun kindOf(row: TransactionEntity): Kind {
        if (!isCountable(row)) {
            return Kind.NONE
        }
        val tags: List<String> = TransactionTags.decode(row.tagsJson)
        return when (row.type) {
            "DEBIT" -> if (
                tags.contains(MoneyInSignals.TAG_REPAYMENT) ||
                tags.contains(MoneyInSignals.TAG_BILL_PAYMENT)
            ) {
                Kind.NONE
            } else {
                Kind.GROSS
            }
            "CREDIT" -> when {
                tags.contains(MoneyInSignals.TAG_REFUND) -> Kind.REFUND
                tags.contains(MoneyInSignals.TAG_CASHBACK) -> Kind.CASHBACK
                else -> Kind.NONE
            }
            else -> Kind.NONE
        }
    }

    /** Signed paise: debit +, refund/cashback credit -, everything else 0. */
    fun contributionMinor(row: TransactionEntity): Long {
        return when (kindOf(row)) {
            Kind.GROSS -> row.amountMinor
            Kind.REFUND, Kind.CASHBACK -> -row.amountMinor
            Kind.NONE -> 0L
        }
    }
}
