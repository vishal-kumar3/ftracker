package com.ftracker.mobile.core.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class HealthResponse(
    val status: String
)

@Serializable
data class SyncTransactionResponse(
    val id: String,
    val sourceBankCode: String?,
    val type: String,
    val amountMinor: Long,
    val currencyCode: String,
    val channel: String,
    val instrumentType: String,
    val instrumentLastDigits: String?,
    val merchantName: String?,
    val reference: String?,
    val availableBalanceMinor: Long?,
    val occurredAtEpochMs: Long,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?,
    val categoryId: String?,
    val accountId: String?,
    val transferCounterpartyAccountId: String?,
    val isPossibleDuplicate: Boolean = false,
    val descriptionRaw: String? = null,
    val note: String? = null,
    val tags: List<String> = emptyList(),
    val counterpartyId: String? = null
)

@Serializable
data class SyncAccountResponse(
    val id: String,
    val displayName: String,
    val kind: String,
    val bankCode: String?,
    val lastDigits: String?,
    val currencyCode: String,
    val creditLimitMinor: Long?,
    val rewardBaseBps: Int?,
    val rewardCategoryJson: String?,
    val colorHex: String?,
    val isArchived: Boolean,
    val isApproved: Boolean,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?,
    val statementDay: Int? = null,
    val pointValueMilliRupees: Int? = null,
    val utilizationTargetPercent: Int = 30,
    val isOwnAccount: Boolean = true
)

@Serializable
data class SyncAccountsPageResponse(
    val items: List<SyncAccountResponse>,
    val nextCursor: SyncCursorResponse?
)

@Serializable
data class SyncStatementResponse(
    val id: String,
    val accountId: String,
    val totalDueMinor: Long,
    val minimumDueMinor: Long?,
    val dueDateEpochMs: Long,
    val statementDateEpochMs: Long?,
    val paidMinor: Long,
    val status: String,
    val isOverdue: Boolean = false,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?,
    /** What linked repayments cover. */
    val linkedMinor: Long = 0L,
    val handPayments: List<SyncHandPaymentResponse> = emptyList()
)

@Serializable
data class SyncHandPaymentResponse(
    val id: String,
    val amountMinor: Long,
    val recordedAtEpochMs: Long,
    /** How much of this record a detected repayment already covers. */
    val matchedMinor: Long
)

@Serializable
data class SyncStatementsPageResponse(
    val items: List<SyncStatementResponse>,
    val nextCursor: SyncCursorResponse?
)

@Serializable
data class AccountUpdateRequest(
    val displayName: String,
    val creditLimitMinor: Long?,
    val rewardBaseBps: Int?,
    val rewardCategoryJson: String?,
    val colorHex: String?,
    val isArchived: Boolean,
    val isApproved: Boolean,
    val updatedAtEpochMs: Long,
    /**
     * Read by key presence in SyncApi (absent = unchanged, null = clear, 1–31 = set). Typed loosely so any
     * other value gets the statementDay 400, not a generic decode error.
     */
    val statementDay: JsonElement? = null
)

@Serializable
data class AccountCreateBody(
    val displayName: String,
    val kind: String,
    val bankCode: String,
    val lastDigits: String,
    val currencyCode: String = "INR",
    val creditLimitMinor: Long? = null,
    val rewardBaseBps: Int? = null,
    val rewardCategoryJson: String? = null,
    val colorHex: String? = null,
    val isArchived: Boolean = false,
    val isApproved: Boolean = true,
    val updatedAtEpochMs: Long,
    val statementDay: Int? = null
)

@Serializable
data class SyncRewardEntryResponse(
    val id: String,
    val accountId: String,
    val kind: String,
    val points: Long,
    val occurredAtEpochMs: Long,
    val note: String?,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?
)

@Serializable
data class SyncRewardEntriesResponse(val items: List<SyncRewardEntryResponse>)

@Serializable
data class RewardEntryBody(
    val accountId: String,
    val kind: String,
    val points: Long,
    val occurredAtEpochMs: Long,
    val note: String? = null
)

/** Absent or null clears the value. */
@Serializable
data class PointValueBody(val pointValueMilliRupees: Int? = null)

@Serializable
data class DeleteAccountRequest(
    val updatedAtEpochMs: Long
)

@Serializable
data class StatementPaymentRequest(
    val paidMinor: Long,
    val status: String,
    val updatedAtEpochMs: Long
)

@Serializable
data class SyncTransactionsPageResponse(
    val items: List<SyncTransactionResponse>,
    val nextCursor: SyncCursorResponse?
)

@Serializable
data class SyncCounterpartyIdentifierResponse(
    val id: String,
    val idType: String,
    val normalizedValue: String,
    val source: String,
    val confidence: Double,
    val lastSeenAtEpochMs: Long
)

@Serializable
data class SyncCounterpartyResponse(
    val id: String,
    val kind: String,
    val displayName: String,
    val defaultCategoryId: String?,
    val identifiers: List<SyncCounterpartyIdentifierResponse>,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?
)

@Serializable
data class SyncCounterpartiesPageResponse(
    val items: List<SyncCounterpartyResponse>,
    val nextCursor: SyncCursorResponse?
)

@Serializable
data class SyncCursorResponse(
    val updatedAtEpochMs: Long,
    val id: String
)

@Serializable
data class CategoryUpdateRequest(
    val categoryId: String?,
    val updatedAtEpochMs: Long
)

@Serializable
data class AnnotationsUpdateRequest(
    val note: String? = null,
    val tags: List<String> = emptyList(),
    val updatedAtEpochMs: Long
)

@Serializable
data class DeleteTransactionRequest(
    val updatedAtEpochMs: Long
)

@Serializable
data class CreateTransactionRequest(
    val amountMinor: Long,
    val merchantName: String? = null,
    val type: String,
    val channel: String = "UNKNOWN",
    val instrumentLastDigits: String? = null,
    val accountId: String? = null,
    val categoryId: String? = null,
    val note: String? = null,
    val tags: List<String> = emptyList(),
    val occurredAtEpochMs: Long? = null,
    val transferCounterpartyAccountId: String? = null
)

@Serializable
data class SyncMutationResponse(
    val id: String,
    val updatedAtEpochMs: Long
)

@Serializable
data class SyncConflictResponse(
    val id: String,
    val currentUpdatedAtEpochMs: Long
)

@Serializable
data class SyncErrorResponse(
    val error: String
)

@Serializable
data class StatementImportTxnBody(
    val occurredAtEpochMs: Long,
    val type: String,
    val amountMinor: Long,
    val currencyCode: String = "INR",
    val channel: String,
    val instrumentType: String,
    val instrumentLastDigits: String? = null,
    val merchantName: String? = null,
    val reference: String? = null,
    val availableBalanceMinor: Long? = null,
    val descriptionRaw: String
)

@Serializable
data class StatementImportBody(
    val sourceBankCode: String,
    val accountId: String,
    val statementFromEpochMs: Long? = null,
    val statementToEpochMs: Long? = null,
    val transactions: List<StatementImportTxnBody>,
    /** Card statements only. Absent or null saves no summary (older dashboards). */
    val rewards: StatementRewardsBody? = null
)

/** Each figure null when the statement does not print it. */
@Serializable
data class StatementRewardsBody(
    val cashbackMinor: Long? = null,
    val pointsEarned: Long? = null,
    val pointsLabel: String? = null,
    val interestMinor: Long? = null,
    val feesMinor: Long? = null,
    val gstMinor: Long? = null
)

@Serializable
data class SyncStatementSummaryResponse(
    val id: String,
    val accountId: String,
    val sourceBankCode: String,
    val periodStartEpochMs: Long,
    val periodEndEpochMs: Long,
    val cashbackMinor: Long?,
    val pointsEarned: Long?,
    val pointsLabel: String?,
    val interestMinor: Long?,
    val feesMinor: Long?,
    val gstMinor: Long?,
    val rewardEntryId: String?,
    val updatedAtEpochMs: Long
)

@Serializable
data class SyncStatementSummariesResponse(val items: List<SyncStatementSummaryResponse>)

@Serializable
data class StatementImportMissBody(
    val descriptionRaw: String,
    val amountMinor: Long,
    val type: String,
    val occurredAtEpochMs: Long
)

@Serializable
data class StatementImportResponse(
    val inserted: Int,
    val matched: Int,
    val skippedDuplicate: Int,
    val duplicateIds: List<String>,
    val matchedIds: List<String>,
    val missed: List<StatementImportMissBody>
)

@Serializable
data class SyncCategoryBudgetResponse(
    val categoryId: String,
    val amountMinor: Long,
    val updatedAtEpochMs: Long
)

@Serializable
data class SyncBudgetsResponse(
    val items: List<SyncCategoryBudgetResponse>,
    val monthSpendMinor: Long? = null,
    val remainingMinor: Long? = null
)

@Serializable
data class SyncCategoryBudgetBody(
    val categoryId: String,
    val amountMinor: Long
)

@Serializable
data class SyncBudgetsReplaceBody(
    val budgets: List<SyncCategoryBudgetBody>
)

@Serializable
data class SyncMerchantRuleResponse(
    val id: String,
    val merchantContains: String,
    val categoryId: String,
    val updatedAtEpochMs: Long
)

@Serializable
data class SyncRulesResponse(
    val items: List<SyncMerchantRuleResponse>
)

@Serializable
data class SyncMerchantRuleBody(
    val id: String,
    val merchantContains: String,
    val categoryId: String
)

@Serializable
data class SyncRulesReplaceBody(
    val rules: List<SyncMerchantRuleBody>
)

@Serializable
data class SyncLedgerCategoryResponse(
    val id: String,
    val label: String,
    val position: Int,
    val isBuiltIn: Boolean,
    val updatedAtEpochMs: Long,
    val emoji: String? = null
)

@Serializable
data class SyncCategoriesResponse(
    val items: List<SyncLedgerCategoryResponse>
)

@Serializable
data class SyncLedgerCategoryBody(
    val id: String,
    val label: String,
    val position: Int,
    val isBuiltIn: Boolean,
    /** Absent or null keeps the stored emoji (older clients); "" clears it. */
    val emoji: String? = null
)

@Serializable
data class SyncCategoriesReplaceBody(
    val categories: List<SyncLedgerCategoryBody>
)
