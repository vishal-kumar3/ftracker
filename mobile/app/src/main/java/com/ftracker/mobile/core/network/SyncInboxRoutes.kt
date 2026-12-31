package com.ftracker.mobile.core.network

import com.ftracker.mobile.core.transactions.parseConfidenceBand
import com.ftracker.mobile.feature.accounts.domain.createAccountFromAlert
import com.ftracker.mobile.feature.notifications.domain.InboxVisibleItems
import com.ftracker.mobile.feature.notifications.domain.NameConfirmation
import com.ftracker.mobile.feature.rules.domain.MerchantRuleMatcher
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.ApprovalPreview
import com.ftracker.mobile.feature.transactions.domain.CategoryUsage
import com.ftracker.mobile.feature.transactions.domain.CategoryUsageRanking
import com.ftracker.mobile.feature.transactions.domain.LimitApproval
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.categoryStreak
import com.ftracker.mobile.feature.transactions.domain.saveLimitAndFile
import com.ftracker.mobile.feature.transactions.presentation.OwnTransfers
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable

@Serializable
data class SyncInboxItemResponse(
    val alertId: String,
    val transactionId: String,
    val sourcePackage: String,
    val title: String,
    val text: String,
    val postedAtEpochMs: Long,
    val occurredAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val sourceBankCode: String?,
    val type: String?,
    val amountMinor: Long?,
    val currencyCode: String?,
    val channel: String?,
    val instrumentType: String?,
    val instrumentLastDigits: String?,
    val merchantName: String?,
    val reference: String?,
    val confidence: Double?,
    val confidenceBand: String?,
    val parseReasons: List<String>,
    val needsNameConfirmation: Boolean,
    val isPossibleDuplicate: Boolean,
    val duplicateOfId: String?,
    val duplicateOfMerchant: String?,
    val duplicateOfAmountMinor: Long?,
    val duplicateOfOccurredAtEpochMs: Long?,
    val isDuplicateOfReviewed: Boolean,
    val categoryId: String?,
    val suggestedCategoryId: String?,
    val accountId: String?,
    val accountDisplayName: String?,
    val transferCounterpartyAccountId: String?,
    val isProposedTransfer: Boolean,
    /** An own-account move: approving files it as a transfer, and bulk approve skips it. */
    val isTransfer: Boolean,
    val isTimeUnknown: Boolean,
    val tags: List<String>,
    val note: String?,
    val counterpartyId: String?,
    val payeeVpa: String?,
    val payerVpa: String?,
    val utr: String?,
    val rrn: String?,
    val payeeAccountMask: String?,
    val payerAccountMask: String?,
    val referenceKind: String?,
    /** Set when approving needs this card's limit first. */
    val creditLimitAccountId: String?,
    /** A card alert that names no known account: the phone asks "Which account?". */
    val needsAccountChoice: Boolean
)

@Serializable
data class SyncInboxResponse(
    val items: List<SyncInboxItemResponse>,
    val rankedCategoryIds: List<String>
)

@Serializable
data class SyncApprovalPreviewResponse(
    val month: String,
    val monthSpendAfterMinor: Long,
    val monthSpendDeltaMinor: Long,
    val categorySpentAfterMinor: Long,
    val budgetMinor: Long?,
    val categoryStreak: Int
)

@Serializable
data class SyncInboxApproveBody(
    val categoryId: String? = null,
    val creditLimitMinor: Long? = null,
    val updatedAtEpochMs: Long
)

@Serializable
data class SyncDuplicateResponse(val id: String, val duplicateOfId: String, val updatedAtEpochMs: Long)

@Serializable
data class SyncDuplicateRestoreBody(val duplicateOfId: String, val updatedAtEpochMs: Long)

@Serializable
data class SyncNewAccountBody(val kind: String, val bankCode: String, val lastDigits: String)

@Serializable
data class SyncAssignAccountBody(
    val accountId: String? = null,
    val newAccount: SyncNewAccountBody? = null,
    val rememberAlias: Boolean = false,
    val updatedAtEpochMs: Long
)

@Serializable
data class SyncClearInboxResponse(val cleared: Int)

internal fun Route.syncInboxRoutes(context: SyncContext): Unit {
    route("/inbox") {
        install(createSyncPinPlugin(context.pin))
        get {
            call.respond(HttpStatusCode.OK, context.inboxResponse())
        }
        get("/{id}/preview") {
            val id: String = call.pathUuid()
            val categoryId: String? = call.request.queryParameters["categoryId"]?.trim()?.ifBlank { null }
            val transactions: List<TransactionEntity> = context.accounts.observeActiveTransactions().first()
            val candidate: TransactionEntity = transactions.firstOrNull { row -> row.id == id && !row.isReviewed }
                ?: return@get call.respondNotFound()
            val nowEpochMs: Long = context.clock.millis()
            val preview: ApprovalPreview = ApprovalPreview.calculate(
                transactions, candidate, categoryId, context.budgets.listBudgets(), nowEpochMs
            )
            val merchant: String? = candidate.merchantName?.takeIf { name -> name.isNotBlank() }
            call.respond(
                HttpStatusCode.OK,
                SyncApprovalPreviewResponse(
                    month = preview.month.toString(),
                    monthSpendAfterMinor = preview.monthSpendAfterMinor,
                    monthSpendDeltaMinor = ApprovalPreview.monthSpendDeltaMinor(
                        transactions, candidate, preview, nowEpochMs
                    ),
                    categorySpentAfterMinor = preview.categorySpentAfterMinor,
                    budgetMinor = preview.budgetMinor,
                    categoryStreak = if (merchant == null || categoryId == null) {
                        0
                    } else {
                        categoryStreak(transactions, merchant, categoryId)
                    }
                )
            )
        }
        post("/{id}/approve") {
            val id: String = call.pathUuid()
            val body: SyncInboxApproveBody = call.receive()
            val categoryId: String? = validCategoryId(body.categoryId)
            val row: TransactionEntity = call.writableRow(context, id, body.updatedAtEpochMs, RowState.PENDING)
                ?: return@post
            val item: TransactionInboxItem = context.repository.observeInbox().first()
                .firstOrNull { candidate -> candidate.transactionId == id }
                ?: return@post call.respondRejected("not_in_inbox")
            // The phone files under the suggestion when nothing else is picked, and learns the payee from it.
            val filedAs: String? = categoryId ?: suggestedCategoryId(item, context.rules.listRules())
            // As on the phone, a transfer (proposed ones too) files through the edit path, never as spend.
            val edit: TransactionCandidateUpdate? = if (OwnTransfers.isTransfer(item)) {
                OwnTransfers.transferUpdate(item, filedAs)
                    ?: return@post call.respondRejected("approve_failed")
            } else {
                null
            }
            if (!call.fileWithLimit(context, row, body.creditLimitMinor, filedAs, edit)) {
                return@post
            }
            call.respondRowVersion(context, id)
        }
        post("/{id}/discard") {
            val id: String = call.pathUuid()
            val body: SyncVersionBody = call.receive()
            call.writableRow(context, id, body.updatedAtEpochMs, RowState.PENDING) ?: return@post
            if (!context.repository.reject(id)) {
                return@post call.respondRejected("discard_failed")
            }
            call.respondRowVersion(context, id)
        }
        post("/{id}/restore") {
            val id: String = call.pathUuid()
            val body: SyncVersionBody = call.receive()
            call.writableRow(context, id, body.updatedAtEpochMs, RowState.DELETED) ?: return@post
            if (!context.repository.unreject(id)) {
                return@post call.respondRejected("restore_failed")
            }
            call.respondRowVersion(context, id)
        }
        post("/{id}/unapprove") {
            val id: String = call.pathUuid()
            val body: SyncVersionBody = call.receive()
            call.writableRow(context, id, body.updatedAtEpochMs, RowState.REVIEWED) ?: return@post
            if (!context.repository.unapprove(id)) {
                return@post call.respondRejected("unapprove_failed")
            }
            call.respondRowVersion(context, id)
        }
        post("/{id}/not-duplicate") {
            val id: String = call.pathUuid()
            val body: SyncVersionBody = call.receive()
            call.writableRow(context, id, body.updatedAtEpochMs, RowState.PENDING) ?: return@post
            val twinId: String = context.repository.markNotDuplicate(id)
                ?: return@post call.respondRejected("not_a_duplicate")
            val updatedAt: Long = context.repository.findTransaction(id)?.updatedAtEpochMs ?: body.updatedAtEpochMs
            call.respond(HttpStatusCode.OK, SyncDuplicateResponse(id, twinId, updatedAt))
        }
        post("/{id}/duplicate-restore") {
            val id: String = call.pathUuid()
            val body: SyncDuplicateRestoreBody = call.receive()
            requireValidUuid(body.duplicateOfId)
            call.writableRow(context, id, body.updatedAtEpochMs, RowState.PENDING) ?: return@post
            if (!context.repository.restorePossibleDuplicate(id, body.duplicateOfId)) {
                return@post call.respondRejected("restore_failed")
            }
            call.respondRowVersion(context, id)
        }
        post("/{id}/account") {
            val id: String = call.pathUuid()
            val body: SyncAssignAccountBody = call.receive()
            require((body.accountId == null) != (body.newAccount == null)) {
                "send exactly one of accountId or newAccount"
            }
            body.accountId?.let { accountId -> requireValidUuid(accountId) }
            call.writableRow(context, id, body.updatedAtEpochMs, RowState.PENDING) ?: return@post
            val accountId: String = body.accountId ?: body.newAccount!!.let { account: SyncNewAccountBody ->
                require(account.kind in setOf("BANK", "DEBIT_CARD", "CREDIT_CARD")) {
                    "kind must be CREDIT_CARD, DEBIT_CARD, or BANK"
                }
                context.accounts.createAccountFromAlert(account.kind, account.bankCode, account.lastDigits)
                    ?: return@post call.respondRejected("account_not_created")
            }
            val rememberAlias: Boolean = body.newAccount != null || body.rememberAlias
            if (!context.repository.assignAccount(id, accountId, rememberAlias)) {
                return@post call.respondRejected("assign_failed", accountId = accountId)
            }
            call.respondRowVersion(context, id)
        }
        post("/clear") {
            call.respond(HttpStatusCode.OK, SyncClearInboxResponse(context.repository.clearInbox()))
        }
    }
}

private suspend fun SyncContext.inboxResponse(): SyncInboxResponse {
    val pending: List<TransactionInboxItem> = InboxVisibleItems.from(repository.observeInbox().first())
        .filter { item -> item.hasParsedTransaction && item.transactionId != null }
    val rows: Map<String, TransactionEntity> = accounts.observeActiveTransactions().first()
        .associateBy { row -> row.id }
    val merchantRules: List<MerchantRuleRow> = rules.listRules()
    val items: List<SyncInboxItemResponse> = pending.map { item ->
        val id: String = item.transactionId!!
        val row: TransactionEntity? = rows[id]
        item.toResponse(
            updatedAtEpochMs = row?.updatedAtEpochMs ?: 0L,
            duplicateOfId = row?.possibleDuplicateOfId.takeIf { item.isPossibleDuplicate },
            suggestedCategoryId = suggestedCategoryId(item, merchantRules),
            creditLimitAccountId = repository.creditCardNeedingLimit(id)
        )
    }
    val usage: List<CategoryUsage> = parity.categoryUsage
        ?.usageSince(clock.millis() - CategoryUsageRanking.WINDOW_MS)
        .orEmpty()
    return SyncInboxResponse(
        items = items,
        rankedCategoryIds = CategoryUsageRanking.rank(categories.listCategories(), usage).map { it.id }
    )
}

private fun suggestedCategoryId(item: TransactionInboxItem, rules: List<MerchantRuleRow>): String? =
    item.categoryId ?: MerchantRuleMatcher.matchCategory(item.merchantName, rules)

private fun TransactionInboxItem.toResponse(
    updatedAtEpochMs: Long,
    duplicateOfId: String?,
    suggestedCategoryId: String?,
    creditLimitAccountId: String?
): SyncInboxItemResponse = SyncInboxItemResponse(
    alertId = alertId,
    transactionId = transactionId!!,
    sourcePackage = sourcePackage,
    title = title,
    text = text,
    postedAtEpochMs = postedAtEpochMs,
    occurredAtEpochMs = occurredAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs,
    sourceBankCode = sourceBankCode,
    type = type?.name,
    amountMinor = amountMinor,
    currencyCode = currencyCode,
    channel = channel?.name,
    instrumentType = instrumentType,
    instrumentLastDigits = instrumentLastDigits,
    merchantName = merchantName,
    reference = reference,
    confidence = confidence,
    confidenceBand = confidence?.let { score -> parseConfidenceBand(score).name },
    parseReasons = parseReasons?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
    needsNameConfirmation = NameConfirmation.isNeeded(merchantName, confidence),
    isPossibleDuplicate = isPossibleDuplicate,
    duplicateOfId = duplicateOfId,
    duplicateOfMerchant = duplicateOfMerchant,
    duplicateOfAmountMinor = duplicateOfAmountMinor,
    duplicateOfOccurredAtEpochMs = duplicateOfOccurredAtEpochMs,
    isDuplicateOfReviewed = isDuplicateOfReviewed,
    categoryId = categoryId,
    suggestedCategoryId = suggestedCategoryId,
    accountId = accountId,
    accountDisplayName = accountDisplayName,
    transferCounterpartyAccountId = transferCounterpartyAccountId,
    isProposedTransfer = OwnTransfers.isProposal(this),
    isTransfer = OwnTransfers.isTransfer(this),
    isTimeUnknown = isTimeUnknown,
    tags = tags,
    note = note,
    counterpartyId = counterpartyId,
    payeeVpa = payeeVpa,
    payerVpa = payerVpa,
    utr = utr,
    rrn = rrn,
    payeeAccountMask = payeeAccountMask,
    payerAccountMask = payerAccountMask,
    referenceKind = referenceKind,
    creditLimitAccountId = creditLimitAccountId,
    needsAccountChoice = accountId == null && instrumentType == "CARD" && !instrumentLastDigits.isNullOrBlank()
)

internal enum class RowState { PENDING, REVIEWED, DELETED }

/** The row an action may change, or null after answering 404 / 409 / 422. */
internal suspend fun ApplicationCall.writableRow(
    context: SyncContext,
    id: String,
    updatedAtEpochMs: Long,
    required: RowState
): TransactionEntity? {
    val row: TransactionEntity? = context.repository.findTransaction(id)
    if (!isNewerWrite(id, row?.updatedAtEpochMs, updatedAtEpochMs, context.clock) || row == null) {
        return null
    }
    val state: RowState = when {
        row.deletedAtEpochMs != null -> RowState.DELETED
        row.isReviewed -> RowState.REVIEWED
        else -> RowState.PENDING
    }
    if (state != required) {
        respondRejected("not_${required.name.lowercase()}")
        return null
    }
    return row
}

/** Approve, saving the card limit first when the phone would ask for it. False once an error is sent. */
private suspend fun ApplicationCall.fileWithLimit(
    context: SyncContext,
    row: TransactionEntity,
    creditLimitMinor: Long?,
    categoryId: String?,
    edit: TransactionCandidateUpdate?
): Boolean {
    val accountId: String? = context.repository.creditCardNeedingLimit(row.id)
    if (accountId == null) {
        val filed: Boolean = if (edit != null) {
            context.repository.editAndApprove(edit)
        } else {
            context.repository.approve(row.id, categoryId)
        }
        if (filed) {
            return true
        }
        respondRejected("approve_failed")
        return false
    }
    if (creditLimitMinor == null) {
        respondRejected("credit_limit_required", accountId = accountId)
        return false
    }
    val result: LimitApproval = context.repository.saveLimitAndFile(
        accountId = accountId,
        transactionId = row.id,
        limitMinor = creditLimitMinor,
        categoryId = categoryId,
        edit = edit,
        isPossibleDuplicate = row.possibleDuplicateOfId != null
    )
    return respondLimitFailure(result, accountId)
}

internal suspend fun ApplicationCall.respondLimitFailure(result: LimitApproval, accountId: String): Boolean {
    when (result) {
        LimitApproval.FILED -> return true
        LimitApproval.LIMIT_REJECTED -> respondRejected("credit_limit_rejected", accountId = accountId)
        LimitApproval.NOT_FILED -> respondRejected("limit_saved_not_filed", accountId = accountId)
    }
    return false
}

internal suspend fun ApplicationCall.respondRowVersion(context: SyncContext, id: String): Unit {
    val updatedAt: Long = context.repository.findTransaction(id)?.updatedAtEpochMs ?: context.clock.millis()
    respond(HttpStatusCode.OK, SyncMutationResponse(id = id, updatedAtEpochMs = updatedAt))
}
