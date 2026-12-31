package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionTags

enum class BridgeLine {
    MONEY_OUT, OWN_TRANSFER, BILL_PAYMENT, INVESTMENT, GROSS, REFUND, CASHBACK, SPLIT_PAYBACK, NET, ONE_OFF, EVERYDAY,
    TRANSFER
}

/**
 * Money out → gross → net → everyday for one scope and period (the whole period, not same-day-to-date).
 * Same rules as [SpendFilter]; web mirror: `spendBridge.ts`. Amounts are positive paise; the UI adds the sign.
 */
data class SpendBridge(
    val moneyOutMinor: Long,
    val ownTransferMinor: Long,
    val billPaymentMinor: Long,
    /** Investment-tagged debits in the period, shown whether or not they are hidden from spend. */
    val investmentMinor: Long,
    val investmentsHidden: Boolean,
    val grossMinor: Long,
    val refundMinor: Long,
    val cashbackMinor: Long,
    val splitPaybackMinor: Long,
    val netMinor: Long,
    val oneOffMinor: Long,
    val everydayMinor: Long,
    /** Money moved between own accounts as TRANSFER rows. Informational only; in no total above. */
    val transferMinor: Long,
    val rows: Map<BridgeLine, List<TransactionEntity>>
) {
    companion object {
        /** An untagged debit is flagged only above this many times the scope's median debit... */
        const val AUTO_ONE_OFF_MULTIPLE: Long = 3L
        /** ...and at least ₹5,000, with at least this many debits of history, so a new user is never flagged. */
        const val AUTO_ONE_OFF_FLOOR_MINOR: Long = 500_000L
        const val AUTO_ONE_OFF_MIN_HISTORY: Int = 5

        /** Median (upper middle for an even count) of the scope's spend debits over all [rows], or null with too little history. */
        fun medianDebitMinor(
            rows: List<TransactionEntity>,
            accounts: List<AccountEntity>,
            scope: SpendScope,
            hideInvestments: Boolean
        ): Long? {
            val amounts: List<Long> = rows
                .filter { row -> scope.includes(row, accounts) && SpendFilter.kindOf(row, hideInvestments) == SpendFilter.Kind.GROSS }
                .map { row -> row.amountMinor }
                .sorted()
            return if (amounts.size < AUTO_ONE_OFF_MIN_HISTORY) null else amounts[amounts.size / 2]
        }

        /**
         * True when the tag says so, or (plain spend with no "not_one_off" correction) the debit is large against
         * [medianMinor]. Investment, own-transfer and bill-payment debits are never auto-flagged.
         */
        fun isOneOff(row: TransactionEntity, medianMinor: Long?): Boolean {
            val tags: List<String> = TransactionTags.decode(row.tagsJson)
            if (tags.contains(MoneyKindTags.ONE_OFF)) {
                return true
            }
            // Only plain spend is auto-flagged: an investment (e.g. a monthly SIP) is not a one-off.
            return SpendFilter.debitBucket(tags) == SpendFilter.DebitBucket.SPEND &&
                !tags.contains(MoneyKindTags.NOT_ONE_OFF) && medianMinor != null &&
                row.amountMinor >= AUTO_ONE_OFF_FLOOR_MINOR && row.amountMinor > AUTO_ONE_OFF_MULTIPLE * medianMinor
        }

        fun compute(
            rows: List<TransactionEntity>,
            accounts: List<AccountEntity>,
            scope: SpendScope,
            startMs: Long,
            endMs: Long,
            hideInvestments: Boolean = false
        ): SpendBridge {
            val median: Long? = medianDebitMinor(rows, accounts, scope, hideInvestments)
            val by: MutableMap<BridgeLine, MutableList<TransactionEntity>> =
                BridgeLine.entries.associateWith { mutableListOf<TransactionEntity>() }.toMutableMap()
            for (row: TransactionEntity in rows) {
                if (row.occurredAtEpochMs < startMs || row.occurredAtEpochMs >= endMs ||
                    !scope.includes(row, accounts) || !SpendFilter.isCountable(row)
                ) {
                    continue
                }
                if (row.type == "TRANSFER") {
                    by.getValue(BridgeLine.TRANSFER).add(row)
                }
                if (row.type == "DEBIT") {
                    by.getValue(BridgeLine.MONEY_OUT).add(row)
                    when (SpendFilter.debitBucket(TransactionTags.decode(row.tagsJson))) {
                        SpendFilter.DebitBucket.OWN_TRANSFER -> by.getValue(BridgeLine.OWN_TRANSFER).add(row)
                        SpendFilter.DebitBucket.BILL_PAYMENT -> by.getValue(BridgeLine.BILL_PAYMENT).add(row)
                        SpendFilter.DebitBucket.INVESTMENT -> by.getValue(BridgeLine.INVESTMENT).add(row)
                        SpendFilter.DebitBucket.SPEND -> Unit
                    }
                }
                when (SpendFilter.kindOf(row, hideInvestments)) {
                    SpendFilter.Kind.GROSS -> {
                        by.getValue(BridgeLine.GROSS).add(row)
                        by.getValue(BridgeLine.NET).add(row)
                        by.getValue(if (isOneOff(row, median)) BridgeLine.ONE_OFF else BridgeLine.EVERYDAY).add(row)
                    }
                    SpendFilter.Kind.REFUND -> addCredit(by, BridgeLine.REFUND, row)
                    SpendFilter.Kind.CASHBACK -> addCredit(by, BridgeLine.CASHBACK, row)
                    SpendFilter.Kind.SPLIT_PAYBACK -> addCredit(by, BridgeLine.SPLIT_PAYBACK, row)
                    SpendFilter.Kind.NONE -> Unit
                }
            }
            fun sum(line: BridgeLine): Long = by.getValue(line).sumOf { row -> row.amountMinor }
            val gross: Long = sum(BridgeLine.GROSS)
            val net: Long = (gross - sum(BridgeLine.REFUND) - sum(BridgeLine.CASHBACK) - sum(BridgeLine.SPLIT_PAYBACK))
                .coerceAtLeast(0L)
            val oneOff: Long = sum(BridgeLine.ONE_OFF)
            return SpendBridge(
                moneyOutMinor = sum(BridgeLine.MONEY_OUT),
                ownTransferMinor = sum(BridgeLine.OWN_TRANSFER),
                billPaymentMinor = sum(BridgeLine.BILL_PAYMENT),
                investmentMinor = sum(BridgeLine.INVESTMENT),
                investmentsHidden = hideInvestments,
                grossMinor = gross,
                refundMinor = sum(BridgeLine.REFUND),
                cashbackMinor = sum(BridgeLine.CASHBACK),
                splitPaybackMinor = sum(BridgeLine.SPLIT_PAYBACK),
                netMinor = net,
                oneOffMinor = oneOff,
                everydayMinor = (net - oneOff).coerceAtLeast(0L),
                transferMinor = sum(BridgeLine.TRANSFER),
                rows = by
            )
        }

        private fun addCredit(
            by: MutableMap<BridgeLine, MutableList<TransactionEntity>>,
            line: BridgeLine,
            row: TransactionEntity
        ): Unit {
            by.getValue(line).add(row)
            by.getValue(BridgeLine.NET).add(row)
        }
    }
}
