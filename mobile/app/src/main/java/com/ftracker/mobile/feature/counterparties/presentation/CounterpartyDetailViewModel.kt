package com.ftracker.mobile.feature.counterparties.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyCopy
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyIdentifierLabel
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyMonthSummary
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyMonthTotals
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyRepository
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyIdentifierEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.CategoryStore
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate

class CounterpartyDetailViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val app: FtrackerApplication = application as FtrackerApplication
    private val repository: CounterpartyRepository = app.counterpartyRepository
    private val categoryStore: CategoryStore = app.categoryStore
    private var counterpartyId: String = ""
    private val mutableUiState: MutableStateFlow<CounterpartyDetailUiState> =
        MutableStateFlow(CounterpartyDetailUiState(id = counterpartyId))
    val uiState: StateFlow<CounterpartyDetailUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<CounterpartyDetailEffect> = MutableSharedFlow()
    val effects: SharedFlow<CounterpartyDetailEffect> = mutableEffects.asSharedFlow()
    fun load(id: String): Unit {
        counterpartyId = id
        onEvent(CounterpartyDetailEvent.Refresh)
    }
    fun onEvent(event: CounterpartyDetailEvent): Unit {
        when (event) {
            CounterpartyDetailEvent.Refresh -> refresh()
            is CounterpartyDetailEvent.MergeInto -> merge(event.intoId)
            is CounterpartyDetailEvent.UndoMerge -> undoMerge(event)
            is CounterpartyDetailEvent.Split -> split(event)
            is CounterpartyDetailEvent.UndoSplit -> undoSplit(event)
            CounterpartyDetailEvent.Forget -> forget()
            is CounterpartyDetailEvent.UndoForget -> undoForget(event.identifierIds)
        }
    }
    private fun refresh(): Unit {
        viewModelScope.launch {
            val row: CounterpartyEntity? = repository.find(counterpartyId)
            if (row == null) {
                mutableUiState.value = CounterpartyDetailUiState(id = counterpartyId, isMissing = true)
                return@launch
            }
            val identifiers: List<CounterpartyIdentifierEntity> = repository.listIdentifiers(row.id)
            val grouped = CounterpartyCopy.groupedIdentifiers(
                identifiers.map { identifier ->
                    CounterpartyIdentifierLabel(identifier.idType, identifier.normalizedValue)
                }
            )
            val identifierRows: List<CounterpartyIdentifierRow> = grouped.map { group ->
                CounterpartyIdentifierRow(
                    typeLabel = typeLabel(group.idType),
                    value = group.labels.joinToString(" · ")
                )
            }
            val transactions: List<TransactionEntity> = repository.listTransactions(row.id)
            val now: Long = System.currentTimeMillis()
            val totals: CounterpartyMonthTotals = CounterpartyMonthSummary.forCurrentIstMonth(
                transactions, row.id, now
            )
            val count: Int = monthCount(transactions, row.id, now)
            val categoryLabel: String? = row.defaultCategoryId?.let { categoryId ->
                categoryStore.listCategories().firstOrNull { it.id == categoryId }?.label
                    ?: categoryId.replaceFirstChar { ch -> ch.uppercaseChar() }
            }
            mutableUiState.value = CounterpartyDetailUiState(
                id = row.id,
                name = row.displayName,
                kindLabel = kindLabel(row.kind),
                categoryLabel = categoryLabel,
                identifiers = identifierRows,
                identifierIds = identifiers.map { it.id },
                identifierChoices = identifiers.map { identifier ->
                    CounterpartyCopy.identifierLabel(identifier.idType, identifier.normalizedValue)
                },
                monthSummary = getApplication<Application>().getString(
                    R.string.counterparty_month_summary,
                    MoneyFormats.formatAbsolute(totals.debitMinor, "INR"),
                    MoneyFormats.formatAbsolute(totals.creditMinor, "INR"),
                    getApplication<Application>().resources.getQuantityString(
                        R.plurals.counterparty_month_count,
                        count,
                        count
                    )
                ),
                isMissing = false,
                canEdit = row.kind != "OWN_ACCOUNT"
            )
        }
    }
    private fun merge(intoId: String): Unit {
        viewModelScope.launch {
            val undo = repository.merge(counterpartyId, intoId) ?: return@launch
            val intoName: String = repository.find(intoId)?.displayName.orEmpty()
            mutableEffects.emit(
                CounterpartyDetailEffect.OpenSurvivor(
                    intoId,
                    getApplication<Application>().getString(R.string.counterparty_merged, intoName),
                    undo
                )
            )
        }
    }
    private fun undoMerge(event: CounterpartyDetailEvent.UndoMerge): Unit {
        viewModelScope.launch {
            repository.undoMerge(event.undo)
            refresh()
        }
    }
    private fun split(event: CounterpartyDetailEvent.Split): Unit {
        viewModelScope.launch {
            val splitId: String =
                repository.split(counterpartyId, event.identifierIds, event.newName) ?: return@launch
            mutableEffects.emit(
                CounterpartyDetailEffect.ShowUndo(
                    getApplication<Application>().getString(R.string.counterparty_split_done, event.newName),
                    CounterpartyDetailEvent.UndoSplit(
                        com.ftracker.mobile.feature.transactions.data.SplitUndo(
                            counterpartyId,
                            splitId,
                            event.identifierIds
                        )
                    )
                )
            )
            refresh()
        }
    }
    private fun undoSplit(event: CounterpartyDetailEvent.UndoSplit): Unit {
        viewModelScope.launch {
            repository.undoSplit(event.undo)
            refresh()
        }
    }
    private fun forget(): Unit {
        viewModelScope.launch {
            val ids: List<String> = repository.listIdentifiers(counterpartyId).map { it.id }
            if (ids.isEmpty()) {
                return@launch
            }
            for (id: String in ids) {
                repository.forgetIdentifier(id)
            }
            mutableEffects.emit(
                CounterpartyDetailEffect.ShowUndo(
                    getApplication<Application>().getString(R.string.counterparty_forgotten),
                    CounterpartyDetailEvent.UndoForget(ids)
                )
            )
            refresh()
        }
    }
    private fun undoForget(identifierIds: List<String>): Unit {
        viewModelScope.launch {
            for (id: String in identifierIds) {
                repository.restoreIdentifier(id)
            }
            refresh()
        }
    }
    private fun monthCount(transactions: List<TransactionEntity>, id: String, nowEpochMs: Long): Int {
        val nowDate: LocalDate = Instant.ofEpochMilli(nowEpochMs).atZone(SpendPeriod.IST).toLocalDate()
        val startMs: Long = nowDate.withDayOfMonth(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
        val endMs: Long = nowDate.withDayOfMonth(1).plusMonths(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
        return transactions.count { row ->
            row.counterpartyId == id &&
                row.deletedAtEpochMs == null &&
                row.isReviewed &&
                row.possibleDuplicateOfId == null &&
                row.occurredAtEpochMs >= startMs &&
                row.occurredAtEpochMs < endMs
        }
    }
    private fun kindLabel(kind: String): String {
        val appContext: Application = getApplication()
        return when (kind) {
            "PERSON" -> appContext.getString(R.string.counterparty_kind_person)
            "MERCHANT" -> appContext.getString(R.string.counterparty_kind_merchant)
            "ISSUER" -> appContext.getString(R.string.counterparty_kind_issuer)
            "BILLER" -> appContext.getString(R.string.counterparty_kind_biller)
            "WALLET" -> appContext.getString(R.string.counterparty_kind_wallet)
            "OWN_ACCOUNT" -> appContext.getString(R.string.counterparty_kind_own)
            else -> kind
        }
    }
    private fun typeLabel(idType: String): String {
        val appContext: Application = getApplication()
        return when (idType) {
            CounterpartyCopy.VPA -> appContext.getString(R.string.counterparty_id_vpa)
            "PHONE" -> appContext.getString(R.string.counterparty_id_phone)
            CounterpartyCopy.ACCOUNT_MASK_IFSC -> appContext.getString(R.string.counterparty_id_account)
            CounterpartyCopy.NAME_ALIAS -> appContext.getString(R.string.counterparty_id_alias)
            "GATEWAY" -> appContext.getString(R.string.counterparty_id_gateway)
            "MID" -> appContext.getString(R.string.counterparty_id_mid)
            else -> idType
        }
    }
}
