package com.ftracker.mobile.feature.transactions.presentation

import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.TransactionTags

/** A ledger row as the item the edit dialog takes (Home ledger and card detail activity). */
object LedgerItems {
    fun fromEntity(row: TransactionEntity, accounts: List<AccountEntity>): TransactionInboxItem {
        val type: TransactionType? = runCatching { TransactionType.valueOf(row.type) }.getOrNull()
        val channel: TransactionChannel? =
            runCatching { TransactionChannel.valueOf(row.channel) }.getOrNull()
        return TransactionInboxItem(
            alertId = row.sourceAlertId,
            transactionId = row.id,
            sourcePackage = "",
            title = row.merchantName.orEmpty(),
            text = "",
            postedAtEpochMs = row.occurredAtEpochMs,
            sourceBankCode = row.sourceBankCode,
            type = type,
            amountMinor = row.amountMinor,
            currencyCode = row.currencyCode,
            channel = channel,
            instrumentType = row.instrumentType,
            instrumentLastDigits = row.instrumentLastDigits,
            merchantName = row.merchantName,
            reference = row.reference,
            confidence = row.confidence,
            isReviewed = row.isReviewed,
            isPossibleDuplicate = row.possibleDuplicateOfId != null,
            hasParsedTransaction = true,
            categoryId = row.categoryId,
            accountId = row.accountId,
            accountDisplayName = row.accountId?.let { id ->
                accounts.firstOrNull { account -> account.id == id }?.displayName
            },
            transferCounterpartyAccountId = row.transferCounterpartyAccountId,
            isTimeUnknown = row.isTimeUnknown,
            tags = TransactionTags.decode(row.tagsJson),
            note = row.note
        )
    }
}
