package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.core.transactions.PaymentInstrumentType
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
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
    fun findSingleCreditCard(existing: List<AccountEntity>, bankCode: String?): AccountEntity? {
        if (bankCode == null) {
            return null
        }
        return existing
            .filter { account ->
                account.deletedAtEpochMs == null &&
                    !account.isArchived &&
                    account.kind == "CREDIT_CARD" &&
                    account.bankCode == bankCode
            }
            .singleOrNull()
    }

    fun resolveOrCreate(
        existing: List<AccountEntity>,
        bankCode: String?,
        instrumentType: PaymentInstrumentType,
        lastDigits: String?,
        nowEpochMs: Long
    ): AccountResolveResult {
        require(!lastDigits.isNullOrBlank()) { "lastDigits required to create an account" }
        val kind: String = kindFromInstrument(instrumentType)
        val match: AccountEntity? = findMatch(
            existing = existing,
            bankCode = bankCode,
            kind = kind,
            instrumentType = instrumentType,
            lastDigits = lastDigits
        )
        if (match != null) {
            if (!isMoreSpecificKind(existingKind = match.kind, incomingKind = kind)) {
                return AccountResolveResult(account = match, isNew = false, shouldPersist = false)
            }
            val autoName: String = defaultDisplayName(match.bankCode, match.kind, match.lastDigits)
            val displayName: String = if (match.displayName == autoName) {
                defaultDisplayName(bankCode, kind, lastDigits)
            } else {
                match.displayName
            }
            val upgraded: AccountEntity = match.copy(
                kind = kind,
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
            colorHex = null,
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
        val active: List<AccountEntity> = existing.filter { account ->
            account.deletedAtEpochMs == null &&
                account.bankCode == bankCode &&
                account.lastDigits == lastDigits
        }
        if (active.isEmpty()) {
            return null
        }
        active.firstOrNull { account -> account.kind == kind }?.let { match -> return match }
        if (bankCode == null) {
            return null
        }
        return when (instrumentType) {
            PaymentInstrumentType.CARD, PaymentInstrumentType.UNKNOWN ->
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
