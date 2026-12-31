package com.ftracker.mobile.core.transactions

import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionFactEntity

/** One bank alert's side of a possible own-account move. */
data class TransferLeg(
    val transactionId: String,
    val accountId: String,
    val payeeName: String?,
    val occurredAtEpochMs: Long,
    val isTimeUnknown: Boolean
)

object OwnTransferProposal {
    private const val PAIR_WINDOW_MS: Long = 30L * 60L * 1000L
    private const val DAY_MS: Long = 24L * 60L * 60L * 1000L
    private const val IST_OFFSET_MS: Long = 19_800_000L

    /**
     * The only opposite leg naming the same person in another account, close in time. Callers pass legs that
     * already match on amount and direction and sit in own bank accounts.
     */
    fun findPeer(leg: TransferLeg, others: List<TransferLeg>): TransferLeg? {
        val name: String = CounterpartyIdentifiers.normalizeName(leg.payeeName)
        if (name.length < 2) return null
        return others.filter { other ->
            other.accountId != leg.accountId &&
                CounterpartyIdentifiers.normalizeName(other.payeeName) == name &&
                if (leg.isTimeUnknown || other.isTimeUnknown) {
                    istDay(leg.occurredAtEpochMs) == istDay(other.occurredAtEpochMs)
                } else {
                    kotlin.math.abs(leg.occurredAtEpochMs - other.occurredAtEpochMs) <= PAIR_WINDOW_MS
                }
        }.singleOrNull()
    }

    /**
     * What to remember about a debit's payee: its UPI ID, else its name (plus account mask when the alert has
     * one) scoped to the paying account, so a name alone never matches from anywhere else.
     */
    fun payeeKey(facts: TransactionFactEntity?, sourceAccountId: String?): IdentifierKey? {
        if (facts == null) return null
        facts.payeeVpa?.let { vpa -> return IdentifierKey(CounterpartyIdentifiers.VPA, vpa) }
        val name: String = CounterpartyIdentifiers.normalizeName(facts.merchantRaw)
        if (name.length < 2 || sourceAccountId == null) return null
        val mask: String = facts.payeeAccountMask?.filter(Char::isDigit).orEmpty()
        return IdentifierKey(CounterpartyIdentifiers.OWN_PAYEE, "$name|$mask|$sourceAccountId")
    }

    private fun istDay(epochMs: Long): Long = Math.floorDiv(epochMs + IST_OFFSET_MS, DAY_MS)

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
