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

    /** Two or more live approved accounts. Cash and rows outside the set are excluded. */
    data class Selected(val accountIds: List<String>) : SpendScope

    fun includes(row: TransactionEntity, accounts: List<AccountEntity>): Boolean {
        return when (this) {
            is Account -> row.accountId == accountId
            is Selected -> row.accountId != null && row.accountId in accountIds
            Combined -> true
        }
    }

    companion object {
        /** 0 ids → Combined, 1 → Account, 2+ → Selected with sorted unique ids. */
        fun ofIds(ids: List<String>): SpendScope {
            val unique: List<String> = ids.filter { id: String -> id.isNotBlank() }.distinct().sorted()
            return when (unique.size) {
                0 -> Combined
                1 -> Account(unique[0])
                else -> Selected(unique)
            }
        }

        /** Toggle [accountId]. The last remaining account stays selected so one-account scope holds. */
        fun nextIdsAfterToggle(selectedIds: List<String>, accountId: String): List<String> {
            if (accountId in selectedIds) {
                return if (selectedIds.size <= 1) selectedIds else selectedIds.filter { id: String -> id != accountId }
            }
            return selectedIds + accountId
        }
    }
}
