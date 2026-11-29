package com.ftracker.mobile.feature.insights.domain

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity

sealed interface SpendScope {
    /** Approved, non-archived, non-deleted accounts plus rows with no account (cash). */
    data object Combined : SpendScope

    data class Account(val accountId: String) : SpendScope

    fun includes(row: TransactionEntity, accounts: List<AccountEntity>): Boolean {
        return when (this) {
            is Account -> row.accountId == accountId
            Combined -> {
                val id: String? = row.accountId
                id == null || accounts.any { a: AccountEntity ->
                    a.id == id && a.isApproved && !a.isArchived && a.deletedAtEpochMs == null
                }
            }
        }
    }
}
