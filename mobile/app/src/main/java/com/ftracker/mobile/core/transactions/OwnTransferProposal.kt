package com.ftracker.mobile.core.transactions

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionFactEntity

object OwnTransferProposal {
    fun propose(
        account: AccountEntity?,
        facts: TransactionFactEntity?,
        counterparty: CounterpartyEntity?,
        accounts: List<AccountEntity>
    ): String? {
        if (account == null || account.deletedAtEpochMs != null || account.isArchived || !account.isOwnAccount) return null
        counterparty?.takeIf { it.kind == "OWN_ACCOUNT" }?.ownAccountId?.let { targetId ->
            return targetId.takeIf { it != account.id }
                ?.takeIf { id -> accounts.any { it.id == id && it.isApproved && !it.isArchived && it.isOwnAccount &&
                    it.deletedAtEpochMs == null && it.kind != "CREDIT_CARD" } }
        }
        val mask: String = facts?.payeeAccountMask?.filter(Char::isDigit).orEmpty()
        if (mask.length !in 3..4) return null
        val matches: List<AccountEntity> = accounts.filter { target ->
            target.id != account.id &&
                target.isApproved &&
                target.isOwnAccount &&
                !target.isArchived &&
                target.deletedAtEpochMs == null &&
                target.kind != "CREDIT_CARD" &&
                suffixMatch(target.lastDigits, mask)
        }
        return matches.map { it.id }.distinct().singleOrNull()
    }

    private fun suffixMatch(stored: String?, mask: String): Boolean {
        val digits: String = stored.orEmpty()
        return digits.isNotEmpty() &&
            ((digits.length == 3 && mask.length == 4 && mask.endsWith(digits)) ||
                (digits.length == 4 && mask.length == 3 && digits.endsWith(mask)) ||
                digits == mask)
    }
}
