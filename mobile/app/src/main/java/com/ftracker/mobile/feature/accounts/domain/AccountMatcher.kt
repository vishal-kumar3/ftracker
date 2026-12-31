package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.core.transactions.PaymentInstrumentType
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.AccountIdentifierEntity
import java.util.UUID

data class AccountResolveResult(
    val account: AccountEntity,
    val isNew: Boolean,
    val shouldPersist: Boolean
)

object AccountMatcher {

    fun kindFromInstrument(type: PaymentInstrumentType): String {
        return when (type) {
            PaymentInstrumentType.CREDIT_CARD -> "CREDIT_CARD"
            PaymentInstrumentType.DEBIT_CARD -> "DEBIT_CARD"
            PaymentInstrumentType.ACCOUNT -> "BANK"
            PaymentInstrumentType.WALLET -> "WALLET"
            PaymentInstrumentType.CARD, PaymentInstrumentType.UNKNOWN -> "BANK"
        }
    }

    fun kindFromInstrumentName(instrumentType: String): String {
        return kindFromInstrument(
            runCatching { PaymentInstrumentType.valueOf(instrumentType) }
                .getOrDefault(PaymentInstrumentType.UNKNOWN)
        )
    }

    fun defaultDisplayName(bankCode: String?, kind: String, lastDigits: String?): String {
        val bank: String = bankCode ?: "Account"
        return lastDigits?.let { digits -> "$bank ••••$digits" } ?: bank
    }

    /** An alert that names the issuer but no card digits: the issuer's only active credit card, else null. */
    fun findSingleCreditCard(existing: List<AccountEntity>, bankCode: String?): AccountEntity? =
        findSingleAccount(existing, bankCode, PaymentInstrumentType.CREDIT_CARD)

    fun findSingleAccount(existing: List<AccountEntity>, bankCode: String?, type: PaymentInstrumentType): AccountEntity? {
        if (bankCode == null || type in setOf(PaymentInstrumentType.UNKNOWN, PaymentInstrumentType.CARD)) {
            return null
        }
        return existing
            .filter { it.bankCode == bankCode && it.kind == kindFromInstrument(type) }
            .mapNotNull { canonical(existing, it) }.filterNot { it.isArchived }.distinctBy { it.id }
            .singleOrNull()
    }

    fun canMergeCard(source: AccountEntity, target: AccountEntity): Boolean =
        source.kind == "CREDIT_CARD" && target.kind == source.kind && !source.isApproved && target.isApproved &&
            !source.isArchived && !target.isArchived && source.deletedAtEpochMs == null && target.deletedAtEpochMs == null &&
            source.bankCode != null && target.bankCode != null && source.bankCode != target.bankCode &&
            !source.lastDigits.isNullOrBlank() && source.lastDigits == target.lastDigits

    private fun canonical(existing: List<AccountEntity>, row: AccountEntity): AccountEntity? =
        if (row.mergedIntoAccountId == null) row.takeIf { it.deletedAtEpochMs == null }
        else existing.find { it.id == row.mergedIntoAccountId && it.deletedAtEpochMs == null && !it.isArchived }

    private fun digitsMatch(stored: String, digits: String): Boolean =
        stored == digits ||
            (stored.length == 3 && digits.length == 4 && digits.endsWith(stored)) ||
            (stored.length == 4 && digits.length == 3 && stored.endsWith(digits))

    private fun aliasAccounts(existing: List<AccountEntity>, identifiers: List<AccountIdentifierEntity>, matches: (String) -> Boolean): List<AccountEntity> =
        identifiers.filter { it.deletedAtEpochMs == null && it.idType == AccountIdentifierEntity.ISSUER_ALIAS && matches(it.value) }
            .mapNotNull { identifier -> existing.find { it.id == identifier.accountId } }

    /** Vague "card" alert: the one saved account (any bank or kind) whose digits or alias match; 0 or 2+ gives null and nothing is created. */
    fun findVagueCard(existing: List<AccountEntity>, identifiers: List<AccountIdentifierEntity>, digits: String): AccountEntity? =
        (existing.filter { row -> row.lastDigits?.let { digitsMatch(it, digits) } == true } +
            aliasAccounts(existing, identifiers) { value -> digitsMatch(value.substringAfter(':'), digits) })
            .mapNotNull { canonical(existing, it) }.filterNot { it.isArchived }.distinctBy { it.id }.singleOrNull()

    /** An exact issuer alias ("SLICE:1357") routes to its account before bank/kind matching. */
    fun findByAlias(existing: List<AccountEntity>, identifiers: List<AccountIdentifierEntity>, bankCode: String?, digits: String): AccountEntity? =
        if (bankCode == null) null
        else aliasAccounts(existing, identifiers) { value -> value == "$bankCode:$digits" }
            .mapNotNull { canonical(existing, it) }.filterNot { it.isArchived }.distinctBy { it.id }.singleOrNull()

    private fun suffixMatches(existing: List<AccountEntity>, bank: String?, kind: String, digits: String): List<AccountEntity> =
        existing.filter { row ->
            val stored: String = row.lastDigits.orEmpty()
            bank != null && row.bankCode == bank && row.kind == kind && !row.isArchived &&
                ((stored.length == 3 && digits.length == 4 && digits.endsWith(stored)) ||
                    (stored.length == 4 && digits.length == 3 && stored.endsWith(digits)))
        }.mapNotNull { canonical(existing, it) }.distinctBy { it.id }

    fun ambiguousSuffix(existing: List<AccountEntity>, bank: String?, type: PaymentInstrumentType, digits: String): Boolean {
        val kind: String = kindFromInstrument(type)
        return digits.length == 3 && existing.none {
            it.bankCode == bank && it.kind == kind && it.lastDigits == digits && canonical(existing, it) != null
        } && suffixMatches(existing, bank, kind, digits).size > 1
    }

    fun resolveOrCreate(
        existing: List<AccountEntity>,
        bankCode: String?,
        instrumentType: PaymentInstrumentType,
        lastDigits: String?,
        nowEpochMs: Long
    ): AccountResolveResult {
        require(!lastDigits.isNullOrBlank()) { "lastDigits required to create an account" }
        require(instrumentType != PaymentInstrumentType.CARD) { "vague card alerts never create accounts; use findVagueCard" }
        val kind: String = kindFromInstrument(instrumentType)
        val match: AccountEntity? = findMatch(
            existing = existing,
            bankCode = bankCode,
            kind = kind,
            instrumentType = instrumentType,
            lastDigits = lastDigits
        )
        if (match != null) {
            val upgradeKind: Boolean = isMoreSpecificKind(existingKind = match.kind, incomingKind = kind)
            val upgradeDigits: Boolean = match.lastDigits?.length == 3 && lastDigits.length == 4
            if (!upgradeKind && !upgradeDigits) {
                return AccountResolveResult(account = match, isNew = false, shouldPersist = false)
            }
            val autoName: String = defaultDisplayName(match.bankCode, match.kind, match.lastDigits)
            val displayName: String = if (match.displayName == autoName) {
                defaultDisplayName(match.bankCode, if (upgradeKind) kind else match.kind, if (upgradeDigits) lastDigits else match.lastDigits)
            } else {
                match.displayName
            }
            val upgraded: AccountEntity = match.copy(
                kind = if (upgradeKind) kind else match.kind,
                lastDigits = if (upgradeDigits) lastDigits else match.lastDigits,
                displayName = displayName,
                updatedAtEpochMs = nowEpochMs
            )
            return AccountResolveResult(account = upgraded, isNew = false, shouldPersist = true)
        }
        val created: AccountEntity = AccountEntity(
            id = UUID.randomUUID().toString(),
            displayName = defaultDisplayName(bankCode, kind, lastDigits),
            kind = kind,
            bankCode = bankCode,
            lastDigits = lastDigits,
            currencyCode = "INR",
            creditLimitMinor = null,
            rewardBaseBps = null,
            rewardCategoryJson = null,
            colorHex = CardLook.leastUsed(existing.map { row -> CardLook.of(row.colorHex, row.id) }).hex,
            isArchived = false,
            isApproved = false,
            createdAtEpochMs = nowEpochMs,
            updatedAtEpochMs = nowEpochMs,
            deletedAtEpochMs = null
        )
        return AccountResolveResult(account = created, isNew = true, shouldPersist = true)
    }

    private fun findMatch(
        existing: List<AccountEntity>,
        bankCode: String?,
        kind: String,
        instrumentType: PaymentInstrumentType,
        lastDigits: String?
    ): AccountEntity? {
        if (lastDigits == null) {
            return null
        }
        val candidates: List<AccountEntity> = existing.filter { account ->
            account.bankCode == bankCode && canonical(existing, account) != null
        }
        val active: List<AccountEntity> = candidates.filter { it.lastDigits == lastDigits }.mapNotNull { canonical(existing, it) }
        active.firstOrNull { account -> account.kind == kind }?.let { match -> return match }
        suffixMatches(existing, bankCode, kind, lastDigits).singleOrNull()?.let { return it }
        if (bankCode == null) {
            return null
        }
        return when (instrumentType) {
            PaymentInstrumentType.UNKNOWN ->
                active.firstOrNull { account -> account.kind == "CREDIT_CARD" }
                    ?: active.firstOrNull { account -> account.kind == "DEBIT_CARD" }
            PaymentInstrumentType.DEBIT_CARD -> active.firstOrNull { account -> account.kind == "BANK" }
            else -> null
        }
    }

    private fun isMoreSpecificKind(existingKind: String, incomingKind: String): Boolean {
        return existingKind == "BANK" && incomingKind == "DEBIT_CARD"
    }
}
