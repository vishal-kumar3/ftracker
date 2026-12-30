package com.ftracker.mobile.feature.transactions.domain

import com.ftracker.mobile.core.transactions.CaptureKind
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.feature.accounts.domain.AccountApproval
import com.ftracker.mobile.feature.budgets.domain.BudgetableCategories

/** Deterministic skip-Inbox when a spend matches prior reviewed activity on this device. */
object FamiliarSpendAutoApprove {
    const val MIN_PARSER_CONFIDENCE: Double = 0.70
    const val MIN_PRIOR_APPROVALS: Int = 1
    const val AUTO_FILED_TAG: String = "auto_filed"

    data class Input(
        val autoFileEnabled: Boolean,
        val kind: CaptureKind,
        val transactionType: TransactionType,
        val confidence: Double,
        val duplicateOfId: String?,
        val transferCounterpartyAccountId: String?,
        val counterpartyKind: String?,
        val categoryId: String?,
        val priorByCounterparty: Int,
        val priorByMerchantRule: Int,
        val accountKind: String?,
        val creditLimitMinor: Long?,
        val counterpartyAllowsAutoFile: Boolean = true
    )

    fun categoryToAutoFile(input: Input): String? {
        if (!input.autoFileEnabled || !input.counterpartyAllowsAutoFile) {
            return null
        }
        if (input.kind != CaptureKind.OTHER) {
            return null
        }
        if (input.transactionType != TransactionType.DEBIT) {
            return null
        }
        if (input.duplicateOfId != null) {
            return null
        }
        if (input.transferCounterpartyAccountId != null) {
            return null
        }
        if (input.confidence < MIN_PARSER_CONFIDENCE) {
            return null
        }
        if (input.counterpartyKind == "OWN_ACCOUNT") {
            return null
        }
        val categoryId: String =
            input.categoryId?.takeIf { id: String -> BudgetableCategories.isBudgetable(id) } ?: return null
        if (input.accountKind == "CREDIT_CARD" &&
            !AccountApproval.canApprove(input.accountKind, input.creditLimitMinor)
        ) {
            return null
        }
        val familiar: Boolean =
            input.priorByCounterparty >= MIN_PRIOR_APPROVALS ||
                input.priorByMerchantRule >= MIN_PRIOR_APPROVALS
        return categoryId.takeIf { familiar }
    }
}
