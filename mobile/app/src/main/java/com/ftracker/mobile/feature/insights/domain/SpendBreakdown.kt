package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity

data class SpendBreakdown(
    val grossMinor: Long,
    val refundMinor: Long,
    val cashbackMinor: Long,
    val netMinor: Long,
    val byCategory: Map<String?, Long>,
    val byMerchant: Map<String, Long>,
    val splitPaybackMinor: Long = 0L
) {
    companion object {
        const val UNKNOWN_MERCHANT: String = "unknown"

        fun merchantKey(name: String?): String {
            val key: String = name?.trim()?.lowercase() ?: ""
            return key.ifEmpty { UNKNOWN_MERCHANT }
        }

        /** Rows in [startMs, endMs) that pass scope and [SpendFilter]. Net is floored at 0 like PeriodSpend. */
        fun compute(
            rows: List<TransactionEntity>,
            accounts: List<AccountEntity>,
            scope: SpendScope,
            startMs: Long,
            endMs: Long,
            hideInvestments: Boolean = false
        ): SpendBreakdown {
            var gross: Long = 0L
            var refund: Long = 0L
            var cashback: Long = 0L
            var split: Long = 0L
            val byCategory: MutableMap<String?, Long> = mutableMapOf()
            val byMerchant: MutableMap<String, Long> = mutableMapOf()
            for (row: TransactionEntity in rows) {
                if (row.occurredAtEpochMs < startMs || row.occurredAtEpochMs >= endMs ||
                    !scope.includes(row, accounts)
                ) {
                    continue
                }
                val kind: SpendFilter.Kind = SpendFilter.kindOf(row, hideInvestments)
                if (kind == SpendFilter.Kind.NONE) {
                    continue
                }
                val signed: Long = SpendFilter.contributionMinor(row, hideInvestments)
                when (kind) {
                    SpendFilter.Kind.GROSS -> {
                        gross += row.amountMinor
                        // Refund/cashback/split live in their own fields; never a category cause.
                        byCategory[row.categoryId] = (byCategory[row.categoryId] ?: 0L) + signed
                    }
                    SpendFilter.Kind.REFUND -> refund += row.amountMinor
                    SpendFilter.Kind.CASHBACK -> cashback += row.amountMinor
                    else -> split += row.amountMinor
                }
                val mk: String = merchantKey(row.merchantName)
                byMerchant[mk] = (byMerchant[mk] ?: 0L) + signed
            }
            return SpendBreakdown(
                grossMinor = gross,
                refundMinor = refund,
                cashbackMinor = cashback,
                netMinor = (gross - refund - cashback - split).coerceAtLeast(0L),
                byCategory = byCategory,
                byMerchant = byMerchant,
                splitPaybackMinor = split
            )
        }
    }
}
