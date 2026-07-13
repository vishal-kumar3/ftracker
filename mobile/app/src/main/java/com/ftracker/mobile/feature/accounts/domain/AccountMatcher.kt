package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.core.transactions.PaymentInstrumentType
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import java.util.UUID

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
        val bank: String = bankCode ?: "Unknown"
        val digits: String = lastDigits?.let { value -> "••••$value" } ?: kind
        return "$bank $digits"
    }

    fun resolveOrCreate(
        existing: List<AccountEntity>,
        bankCode: String?,
        instrumentType: PaymentInstrumentType,
        lastDigits: String?,
        nowEpochMs: Long
    ): Pair<AccountEntity, Boolean> {
        val kind: String = kindFromInstrument(instrumentType)
        val match: AccountEntity? = existing.firstOrNull { account ->
            account.deletedAtEpochMs == null &&
                account.kind == kind &&
                account.bankCode == bankCode &&
                account.lastDigits == lastDigits &&
                lastDigits != null
        }
        if (match != null) {
            return match to false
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
            createdAtEpochMs = nowEpochMs,
            updatedAtEpochMs = nowEpochMs,
            deletedAtEpochMs = null
        )
        return created to true
    }
}
