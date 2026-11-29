package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity

sealed interface SpendScope {
    /**
     * Every account (approved or not, archived or not) plus cash. Same rows as
     * PeriodSpend.forCurrentMonth and web spendContributionMinor; SpendFilter does the excluding.
     */
    data object Combined : SpendScope

    data class Account(val accountId: String) : SpendScope

    fun includes(row: TransactionEntity, accounts: List<AccountEntity>): Boolean {
        return when (this) {
            is Account -> row.accountId == accountId
            Combined -> true
        }
    }
}
