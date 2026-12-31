package com.ftracker.mobile.core.network

import com.ftracker.mobile.feature.transactions.data.export.CsvLedgerParseException
import com.ftracker.mobile.feature.transactions.domain.CsvExportOptions
import com.ftracker.mobile.feature.transactions.domain.CsvImportResult
import com.ftracker.mobile.feature.transactions.domain.ExportPrivacy
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.request.receive
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlinx.serialization.Serializable
import java.io.StringReader
import java.io.StringWriter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Serializable
data class SyncCsvImportResponse(
    val insertedTransactions: Int,
    val skippedTransactions: Int,
    val insertedUnmatchedAlerts: Int,
    val skippedUnmatchedAlerts: Int
)

@Serializable
data class SyncSettingsResponse(
    val autoFileFamiliarSpends: Boolean,
    val dueRemindersEnabled: Boolean
)

/** Absent fields are left unchanged. */
@Serializable
data class SyncSettingsBody(
    val autoFileFamiliarSpends: Boolean? = null,
    val dueRemindersEnabled: Boolean? = null
)

internal const val MAX_CSV_IMPORT_BYTES: Int = 10 * 1024 * 1024

/** Registered inside the PIN-guarded `/imports` route. */
internal fun Route.syncLedgerImportRoute(context: SyncContext): Unit {
    post("/ledger") {
        val bytes: ByteArray = call.receiveChannel().readRemaining(MAX_CSV_IMPORT_BYTES + 1L).readByteArray()
        if (bytes.size > MAX_CSV_IMPORT_BYTES) {
            return@post call.respond(HttpStatusCode.PayloadTooLarge, SyncErrorResponse("CSV is too large"))
        }
        val result: CsvImportResult = try {
            context.repository.importLedgerCsv(StringReader(bytes.toString(Charsets.UTF_8)))
        } catch (failure: CsvLedgerParseException) {
            throw failure
        } catch (_: IllegalArgumentException) {
            // Other messages can quote a cell value.
            throw IllegalArgumentException("CSV could not be imported")
        }
        call.respond(
            HttpStatusCode.OK,
            SyncCsvImportResponse(
                result.insertedTransactions,
                result.skippedTransactions,
                result.insertedUnmatchedAlerts,
                result.skippedUnmatchedAlerts
            )
        )
    }
}

internal fun Route.syncDataRoutes(context: SyncContext): Unit {
    route("/exports") {
        install(createSyncPinPlugin(context.pin))
        get("/ledger.csv") {
            val options: CsvExportOptions = CsvExportOptions(
                includeUnmatchedAlerts = call.flag("includeUnmatched"),
                includePending = call.flag("includePending"),
                privacy = call.privacy()
            )
            val writer: StringWriter = StringWriter()
            context.repository.exportLedgerCsv(options, writer)
            call.respondCsv(context, "ftracker-ledger", writer.toString())
        }
        get("/card-statements.csv") {
            val writer: StringWriter = StringWriter()
            context.repository.exportCardStatementsCsv(writer, call.privacy())
            call.respondCsv(context, "ftracker-card-statements", writer.toString())
        }
    }
    val settings: SyncPhoneSettings = context.parity.settings ?: return
    route("/settings") {
        install(createSyncPinPlugin(context.pin))
        get {
            call.respond(HttpStatusCode.OK, settings.toResponse())
        }
        put {
            val body: SyncSettingsBody = call.receive()
            body.autoFileFamiliarSpends?.let { settings.isFamiliarAutoFileEnabled = it }
            body.dueRemindersEnabled?.let { settings.areDueRemindersEnabled = it }
            call.respond(HttpStatusCode.OK, settings.toResponse())
        }
    }
}

private fun SyncPhoneSettings.toResponse(): SyncSettingsResponse =
    SyncSettingsResponse(isFamiliarAutoFileEnabled, areDueRemindersEnabled)

private fun ApplicationCall.flag(name: String): Boolean =
    when (request.queryParameters[name]) {
        null, "false" -> false
        "true" -> true
        else -> throw IllegalArgumentException("$name must be true or false")
    }

private fun ApplicationCall.privacy(): ExportPrivacy =
    when (request.queryParameters["privacy"]) {
        null, "masked" -> ExportPrivacy.MASKED
        "full" -> ExportPrivacy.FULL
        else -> throw IllegalArgumentException("privacy must be masked or full")
    }

private suspend fun ApplicationCall.respondCsv(context: SyncContext, name: String, csv: String): Unit {
    val date: LocalDate = Instant.ofEpochMilli(context.clock.millis()).atZone(ZoneId.of("Asia/Kolkata")).toLocalDate()
    response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"$name-$date.csv\"")
    response.header(HttpHeaders.CacheControl, "no-store")
    respondText(csv, ContentType.Text.CSV)
}
