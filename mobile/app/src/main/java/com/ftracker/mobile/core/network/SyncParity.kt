package com.ftracker.mobile.core.network

import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetStore
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyRepository
import com.ftracker.mobile.feature.pickers.data.UnlinkedVpaPickerRow
import com.ftracker.mobile.feature.rules.domain.MerchantRuleStore
import com.ftracker.mobile.feature.transactions.domain.CategoryStore
import com.ftracker.mobile.feature.transactions.domain.CategoryUsageSource
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import kotlinx.serialization.Serializable
import java.time.Clock

/** Phone settings that make sense to change remotely. */
interface SyncPhoneSettings {
    var isFamiliarAutoFileEnabled: Boolean
    var areDueRemindersEnabled: Boolean
}

/** Phone-side collaborators needed only by the web-parity routes. A null one leaves its routes out. */
class SyncParityDependencies(
    val counterparties: CounterpartyRepository? = null,
    val settings: SyncPhoneSettings? = null,
    val categoryUsage: CategoryUsageSource? = null,
    val unlinkedVpas: suspend () -> List<UnlinkedVpaPickerRow> = { emptyList() }
)

internal class SyncContext(
    val repository: TransactionInboxRepository,
    val accounts: AccountRepository,
    val pin: SyncPin,
    val clock: Clock,
    val budgets: CategoryBudgetStore,
    val rules: MerchantRuleStore,
    val categories: CategoryStore,
    val parity: SyncParityDependencies
)

@Serializable
data class SyncVersionBody(val updatedAtEpochMs: Long)

/** `error` is a stable code the web can branch on, e.g. `credit_limit_required`. */
@Serializable
data class SyncRejectedResponse(
    val error: String,
    val accountId: String? = null,
    val periodEndEpochMs: Long? = null
)

internal suspend fun ApplicationCall.respondRejected(
    error: String,
    accountId: String? = null,
    periodEndEpochMs: Long? = null
): Unit {
    respond(HttpStatusCode.UnprocessableEntity, SyncRejectedResponse(error, accountId, periodEndEpochMs))
}

internal suspend fun ApplicationCall.respondNotFound(): Unit {
    respond(HttpStatusCode.NotFound, SyncErrorResponse(error = "Not found"))
}

/** Query parameter carrying the `updatedAtEpochMs` the client read before changing a row. */
internal const val EXPECTED_VERSION_PARAM: String = "expectedUpdatedAtEpochMs"

/**
 * False after answering 409 because the row is no longer the version the client read. A newer write stamp alone
 * cannot detect that. Clients that send no expected version, and missing rows, pass.
 */
internal suspend fun ApplicationCall.isExpectedVersion(id: String, current: Long?): Boolean {
    val raw: String = request.queryParameters[EXPECTED_VERSION_PARAM] ?: return true
    val expected: Long = requireNotNull(raw.toLongOrNull()) { "$EXPECTED_VERSION_PARAM must be a number" }
    if (current == null || current == expected) {
        return true
    }
    respond(HttpStatusCode.Conflict, SyncConflictResponse(id = id, currentUpdatedAtEpochMs = current))
    return false
}

/**
 * Last-write-wins gate for actions on an existing row: answers 404 (no row) or 409 (not the version the client
 * read, or not strictly newer than [current]) and returns false.
 */
internal suspend fun ApplicationCall.isNewerWrite(
    id: String,
    current: Long?,
    incoming: Long,
    clock: Clock
): Boolean {
    validateIncomingTimestamp(incoming, clock)
    if (current == null) {
        respondNotFound()
        return false
    }
    if (!isExpectedVersion(id, current)) {
        return false
    }
    if (incoming <= current) {
        respond(HttpStatusCode.Conflict, SyncConflictResponse(id = id, currentUpdatedAtEpochMs = current))
        return false
    }
    return true
}

internal fun ApplicationCall.pathUuid(name: String = "id"): String {
    val value: String = parameters[name] ?: throw IllegalArgumentException("Missing $name")
    requireValidUuid(value)
    return value
}
