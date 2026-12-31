package com.ftracker.mobile.feature.accounts.presentation

import com.ftracker.mobile.core.transactions.MoneyInSignals
import com.ftracker.mobile.feature.insights.domain.SpendFilter
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionTags

data class CardDetailBankSummary(
    val moneyInMinor: Long,
    val movedInMinor: Long,
    val cardBillsPaidMinor: Long,
    val movedOutMinor: Long
)

object CardDetailBankSummaryCalculator {
    fun calculate(
        monthRows: List<TransactionEntity>,
        incomingTransfers: List<TransactionEntity>,
        accountIdsByKind: Map<String, String>
    ): CardDetailBankSummary {
        val countableRows: List<TransactionEntity> = monthRows.filter { row -> SpendFilter.isCountable(row) }
        val moneyInMinor: Long = countableRows.filter { row -> row.type == "CREDIT" }.sumOf { row -> row.amountMinor }
        val movedInMinor: Long = incomingTransfers
            .filter { row -> SpendFilter.isCountable(row) && row.type == "TRANSFER" }
            .sumOf { row -> row.amountMinor }
        val cardBillsPaidMinor: Long = countableRows.filter { row ->
            (row.type == "TRANSFER" && accountIdsByKind[row.transferCounterpartyAccountId] == "CREDIT_CARD") ||
                (row.type == "DEBIT" &&
                    TransactionTags.decode(row.tagsJson).contains(MoneyInSignals.TAG_BILL_PAYMENT))
        }.sumOf { row -> row.amountMinor }
        val movedOutMinor: Long = countableRows.filter { row ->
            // A transfer marked without a destination still left this account.
            row.type == "TRANSFER" && accountIdsByKind[row.transferCounterpartyAccountId] != "CREDIT_CARD"
        }.sumOf { row -> row.amountMinor }
        return CardDetailBankSummary(
            moneyInMinor = moneyInMinor,
            movedInMinor = movedInMinor,
            cardBillsPaidMinor = cardBillsPaidMinor,
            movedOutMinor = movedOutMinor
        )
    }
}
