package com.ftracker.mobile.feature.transactions.presentation

import android.content.Context
import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.insights.domain.MoneyKindTags
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.TransactionTags

/** Own-account moves: a TRANSFER row, an own_transfer tag, or a proposed transfer (an unreviewed debit to another own account). */
object OwnTransfers {
    fun isTransfer(
        type: TransactionType?,
        tags: List<String>,
        isReviewed: Boolean,
        counterpartyAccountId: String?
    ): Boolean {
        return type == TransactionType.TRANSFER ||
            MoneyKindTags.OWN_TRANSFER in tags ||
            isProposal(type, isReviewed, counterpartyAccountId)
    }

    fun isProposal(type: TransactionType?, isReviewed: Boolean, counterpartyAccountId: String?): Boolean {
        return !isReviewed && type == TransactionType.DEBIT && counterpartyAccountId != null
    }

    fun isTransfer(item: TransactionInboxItem): Boolean {
        return isTransfer(item.type, item.tags, item.isReviewed, item.transferCounterpartyAccountId)
    }

    fun isProposal(item: TransactionInboxItem): Boolean {
        return isProposal(item.type, item.isReviewed, item.transferCounterpartyAccountId)
    }

    fun isTransfer(row: TransactionEntity): Boolean {
        val type: TransactionType? = runCatching { TransactionType.valueOf(row.type) }.getOrNull()
        return isTransfer(type, TransactionTags.decode(row.tagsJson), row.isReviewed, row.transferCounterpartyAccountId)
    }

    /**
     * The transfer form of an unreviewed row, saved through editAndApprove. Keeps the destination account and
     * drops other money-kind tags. Null when the row has no parsed amount or id.
     */
    fun transferUpdate(item: TransactionInboxItem, categoryId: String?): TransactionCandidateUpdate? {
        val transactionId: String = item.transactionId ?: return null
        if (!item.hasParsedTransaction) {
            return null
        }
        val amountMinor: Long = item.amountMinor ?: return null
        val mapped: TransactionMoneyKind = TransactionMoneyKindMapping.forEdit(
            EditTransactionKind.MOVED_OWN,
            item.tags,
            wasOneOff = false
        )
        return TransactionCandidateUpdate(
            transactionId = transactionId,
            amountMinor = amountMinor,
            merchantName = item.merchantName,
            type = mapped.type,
            channel = item.channel ?: TransactionChannel.UNKNOWN,
            instrumentLastDigits = item.instrumentLastDigits,
            accountId = item.accountId,
            transferCounterpartyAccountId = item.transferCounterpartyAccountId,
            note = item.note,
            tags = mapped.tags,
            categoryId = categoryId
        )
    }

    /** "Salary Account → Savings" when both accounts are known, else "My own transfer". */
    fun title(context: Context, sourceName: String?, targetName: String?): String {
        val source: String? = sourceName?.takeIf { name -> name.isNotBlank() }
        val target: String? = targetName?.takeIf { name -> name.isNotBlank() }
        return if (source != null && target != null) {
            context.getString(R.string.transfer_route, source, target)
        } else {
            context.getString(R.string.transfer_own_title)
        }
    }
}
