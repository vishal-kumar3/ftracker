package com.ftracker.mobile.feature.counterparties.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyMonthSummary
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyRepository
import com.ftracker.mobile.feature.rules.domain.MerchantRuleStore
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyIdentifierEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.CategoryStore
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.pickers.data.UnlinkedVpaPickerRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class CounterpartiesViewModel(application: Application) : AndroidViewModel(application) {
    private val app: FtrackerApplication = application as FtrackerApplication
    private val repository: CounterpartyRepository = app.counterpartyRepository
    private val categoryStore: CategoryStore = app.categoryStore
    private val ruleStore: MerchantRuleStore = app.merchantRuleStore
    private val mutableUiState: MutableStateFlow<CounterpartiesUiState> =
        MutableStateFlow(CounterpartiesUiState())
    val uiState: StateFlow<CounterpartiesUiState> = mutableUiState.asStateFlow()
    private var allItems: List<CounterpartyListItem> = emptyList()
    private var allUnknownItems: List<UnknownCounterpartyItem> = emptyList()
    private var monthLabel: String = ""
    private var refreshJob: Job? = null
    init {
        onEvent(CounterpartiesEvent.Refresh)
    }
    fun onEvent(event: CounterpartiesEvent): Unit {
        when (event) {
            CounterpartiesEvent.Refresh -> refresh()
            is CounterpartiesEvent.SetSearch -> {
                mutableUiState.value = mutableUiState.value.copy(query = event.value)
                publish()
            }
        }
    }
    private fun refresh(): Unit {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val nowEpochMs: Long = System.currentTimeMillis()
            val nowDate: LocalDate = Instant.ofEpochMilli(nowEpochMs).atZone(SpendPeriod.IST).toLocalDate()
            val monthStartEpochMs: Long = nowDate.withDayOfMonth(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
            val monthEndEpochMs: Long = nowDate.withDayOfMonth(1).plusMonths(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
            monthLabel = nowDate.format(DateTimeFormatter.ofPattern("MMMM", Locale.getDefault()))
            val categories: List<LedgerCategory> = categoryStore.listCategories()
            val categoryLabels: Map<String, String> = categories.associate { category -> category.id to category.displayLabel }
            val ruleCategories: Map<String?, String> = ruleStore.listRules().asReversed()
                .associate { rule -> rule.counterpartyId to rule.categoryId }
            val counterparties: List<CounterpartyEntity> = repository.listLive()
            val allIdentifiers: List<CounterpartyIdentifierEntity> = repository.listAllIdentifiers()
            val monthRows: List<TransactionEntity> = repository.listLinkedTransactions(monthStartEpochMs, monthEndEpochMs)
            val rows: List<Pair<CounterpartyListItem, Long>> = withContext(Dispatchers.Default) {
                val identifiersById: Map<String, List<CounterpartyIdentifierEntity>> =
                    allIdentifiers.groupBy { identifier -> identifier.counterpartyId }
                val transactionsById: Map<String?, List<TransactionEntity>> =
                    monthRows.groupBy { transaction -> transaction.counterpartyId }
                counterparties.map { row: CounterpartyEntity ->
                    val identifiers: List<CounterpartyIdentifierEntity> = identifiersById[row.id].orEmpty()
                    val transactions: List<TransactionEntity> = transactionsById[row.id].orEmpty()
                    val totals = CounterpartyMonthSummary.forCurrentIstMonth(transactions, row.id, nowEpochMs)
                    val count: Int = transactions.count { transaction ->
                        transaction.isReviewed &&
                            transaction.possibleDuplicateOfId == null &&
                            transaction.type == "DEBIT"
                    }
                    val refundCount: Int = transactions.count { transaction ->
                        transaction.isReviewed &&
                            transaction.possibleDuplicateOfId == null &&
                            transaction.type == "CREDIT" &&
                            transaction.tagsJson?.contains("\"refund\"") == true
                    }
                    val assignedCategoryId: String? = ruleCategories[row.id] ?: row.defaultCategoryId
                    val categoryLabel: String? = assignedCategoryId?.let { id -> categoryLabels[id] }
                    val meta: String = listOfNotNull(
                        categoryLabel ?: kindLabel(row.kind),
                        getApplication<Application>().resources.getQuantityString(
                            R.plurals.organise_counterparty_spends,
                            count,
                            count
                        ),
                        refundCount.takeIf { it > 0 }?.let {
                            getApplication<Application>().resources.getQuantityString(
                                R.plurals.organise_counterparty_refunds,
                                it,
                                it
                            )
                        }
                    ).joinToString(", ")
                    val searchableText: String = listOf(row.displayName, meta)
                        .plus(identifiers.map { identifier -> identifier.normalizedValue })
                        .joinToString(" ")
                    CounterpartyListItem(
                        id = row.id,
                        name = row.displayName,
                        meta = meta,
                        amount = MoneyFormats.formatAbsolute(totals.debitMinor, "INR"),
                        searchableText = searchableText,
                        hasActivity = count > 0 || refundCount > 0 || totals.debitMinor > 0L
                    ) to totals.debitMinor
                }
            }
            allItems = rows.sortedByDescending { item -> item.second }.map { item -> item.first }
            allUnknownItems = app.pickerOptionsRepository.unlinkedVpas().map { row: UnlinkedVpaPickerRow ->
                UnknownCounterpartyItem(
                    vpa = row.vpa,
                    alertCount = row.alertCount,
                    searchableText = "${row.vpa} ${row.merchantName.orEmpty()}"
                )
            }
            publish(totalNames = rows.size + allUnknownItems.size)
        }
    }
    private fun publish(totalNames: Int = allItems.size + allUnknownItems.size): Unit {
        val query: String = mutableUiState.value.query.trim()
        val filteredItems: List<CounterpartyListItem> = allItems.filter { row ->
            query.isEmpty() || row.searchableText.contains(query, ignoreCase = true)
        }
        val filteredUnknown: List<UnknownCounterpartyItem> = allUnknownItems.filter { row ->
            query.isEmpty() || row.searchableText.contains(query, ignoreCase = true)
        }
        mutableUiState.value = mutableUiState.value.copy(
            items = filteredItems,
            unknownItems = filteredUnknown,
            monthLabel = monthLabel,
            totalNames = totalNames,
            isEmpty = filteredItems.isEmpty() && filteredUnknown.isEmpty()
        )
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
}
