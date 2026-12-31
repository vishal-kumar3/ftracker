package com.ftracker.mobile.feature.accounts.domain

import com.ftracker.mobile.feature.transactions.domain.SyncMutationResult
import java.util.UUID

/** Account actions shared by the phone screens and Sync Mode. */

/** The full account edit. False when the bank/digits/kind identity belongs to another account. */
suspend fun AccountRepository.saveAccount(
    accountId: String,
    displayName: String,
    kind: String,
    bankCode: String,
    lastDigits: String,
    creditLimitMinor: Long?,
    rewardBaseBps: Int?,
    isArchived: Boolean,
    isApproved: Boolean,
    statementDay: Int?,
    colorHex: String?,
    utilizationTargetPercent: Int?
): Boolean {
    val applied: Boolean = updateAccount(
        accountId = accountId,
        displayName = displayName,
        kind = kind,
        bankCode = bankCode,
        lastDigits = lastDigits,
        creditLimitMinor = creditLimitMinor,
        rewardBaseBps = rewardBaseBps,
        isArchived = isArchived,
        isApproved = isApproved,
        statementDay = statementDay,
        colorHex = colorHex
    )
    if (applied && utilizationTargetPercent != null && kind == "CREDIT_CARD") {
        setUtilizationTarget(accountId, utilizationTargetPercent)
    }
    return applied
}

/** "Which account?" → "New account". Returns the new id, or null when invalid or already known. */
suspend fun AccountRepository.createAccountFromAlert(kind: String, bankCode: String, lastDigits: String): String? {
    val bank: String = bankCode.trim().uppercase()
    val digits: String = lastDigits.trim()
    if (bank.length < 2 || !digits.matches(Regex("""\d{3,4}"""))) {
        return null
    }
    val accountId: String = UUID.randomUUID().toString()
    val result: SyncMutationResult = createAccount(
        AccountCreateRequest(
            id = accountId,
            displayName = "$bank ••$digits",
            kind = kind,
            bankCode = bank,
            lastDigits = digits,
            isApproved = false
        )
    )
    return accountId.takeIf { result is SyncMutationResult.Applied }
}
