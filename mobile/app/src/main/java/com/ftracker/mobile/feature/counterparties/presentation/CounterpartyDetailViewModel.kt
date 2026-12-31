package com.ftracker.mobile.feature.counterparties.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.CounterpartyIdentifiers
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyCopy
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyIdentifierLabel
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyMonthSummary
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyMonthTotals
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyRepository
import com.ftracker.mobile.feature.rules.domain.MerchantRuleRow
import com.ftracker.mobile.feature.rules.domain.MerchantRuleStore
import com.ftracker.mobile.feature.settings.AutoFilePreferences
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyIdentifierEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.CategoryStore
import com.ftracker.mobile.feature.pickers.domain.PickerOption
import com.ftracker.mobile.core.transactions.TransactionType
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class CounterpartyDetailViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val app: FtrackerApplication = application as FtrackerApplication
    private val repository: CounterpartyRepository = app.counterpartyRepository
    private val categoryStore: CategoryStore = app.categoryStore
    private val ruleStore: MerchantRuleStore = app.merchantRuleStore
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
            is CounterpartyDetailEvent.SetDefaultCategory -> setDefaultCategory(event.categoryId)
            is CounterpartyDetailEvent.SetAutoApprove -> setAutoApprove(event.isEnabled)
            is CounterpartyDetailEvent.LinkVpa -> linkVpa(event.value, event.applyToPast)
            is CounterpartyDetailEvent.ForgetIdentifier -> forgetIdentifier(event.identifierId)
            is CounterpartyDetailEvent.Rename -> rename(event.name)
            is CounterpartyDetailEvent.UndoRename -> undoRename(event.oldName)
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
                .filter { identifier -> identifier.idType != CounterpartyIdentifiers.OWN_PAYEE }
            val grouped = CounterpartyCopy.groupedIdentifiers(
                identifiers.map { identifier ->
                    CounterpartyIdentifierLabel(identifier.idType, identifier.normalizedValue)
                }
            )
            val identifierRows: List<CounterpartyIdentifierRow> = grouped.map { group ->
                val ids: List<String> = identifiers.filter { identifier ->
                    if (group.idType == CounterpartyCopy.NAME_ALIAS) {
                        identifier.idType == CounterpartyCopy.NAME_ALIAS &&
                            identifier.normalizedValue in group.labels
                    } else {
                        identifier.idType == group.idType &&
                            CounterpartyCopy.identifierLabel(identifier.idType, identifier.normalizedValue) in group.labels
                    }
                }.map { identifier -> identifier.id }
                CounterpartyIdentifierRow(
                    typeLabel = typeLabel(group.idType),
                    value = group.labels.joinToString(" · "),
                    identifierIds = ids
                )
            }
            val transactions: List<TransactionEntity> = repository.listTransactions(row.id)
            val now: Long = System.currentTimeMillis()
            val totals: CounterpartyMonthTotals = CounterpartyMonthSummary.forCurrentIstMonth(
                transactions, row.id, now
            )
            val count: Int = monthCount(transactions, row.id, now)
            val categories: List<LedgerCategory> = categoryStore.listCategories()
            val counterpartyRule: MerchantRuleRow? = ruleStore.listRules()
                .firstOrNull { rule -> rule.counterpartyId == row.id }
            val categoryId: String? = counterpartyRule?.categoryId ?: row.defaultCategoryId
            val categoryLabel: String? = categoryId?.let { id ->
                categories.firstOrNull { it.id == id }?.displayLabel
                    ?: id.replaceFirstChar { ch -> ch.uppercaseChar() }
            }
            val monthDate: LocalDate = Instant.ofEpochMilli(now).atZone(SpendPeriod.IST).toLocalDate()
            val monthLabel: String = monthDate.format(DateTimeFormatter.ofPattern("MMMM", Locale.getDefault()))
            val accountNames: Map<String, String> = app.pickerOptionsRepository.accounts()
                .mapNotNull { option -> option.id?.let { id -> id to option.label } }
                .toMap()
            val spendRows: List<CounterpartySpendRow> = monthTransactions(transactions, row.id, now).map { transaction ->
                val amountType: TransactionType? = when (transaction.type) {
                    "DEBIT" -> TransactionType.DEBIT
                    "CREDIT" -> TransactionType.CREDIT
                    "TRANSFER" -> TransactionType.TRANSFER
                    else -> null
                }
                val accountLabel: String = transaction.accountId?.let { id -> accountNames[id] }
                    ?: getApplication<Application>().getString(R.string.organise_spend_without_account)
                CounterpartySpendRow(
                    dateLabel = Instant.ofEpochMilli(transaction.occurredAtEpochMs)
                        .atZone(SpendPeriod.IST)
                        .format(DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault())),
                    accountLabel = accountLabel,
                    amountLabel = MoneyFormats.formatSignedAmount(transaction.amountMinor, "INR", amountType)
                )
            }
            val debitCountLabel: String = getApplication<Application>().resources.getQuantityString(
                R.plurals.organise_counterparty_spends,
                count,
                count
            )
            val averageMinor: Long = if (count == 0) 0L else totals.debitMinor / count
            val averageLabel: String = MoneyFormats.formatAbsolute(averageMinor, "INR")
            val receivedLabel: String = if (totals.creditMinor == 0L) {
                getApplication<Application>().getString(R.string.organise_counterparty_received_none)
            } else {
                getApplication<Application>().getString(
                    R.string.organise_counterparty_received,
                    MoneyFormats.formatAbsolute(totals.creditMinor, "INR")
                )
            }
            mutableUiState.value = CounterpartyDetailUiState(
                id = row.id,
                name = row.displayName,
                kindLabel = kindLabel(row.kind),
                categoryLabel = categoryLabel,
                categoryId = categoryId,
                categories = categories,
                identifiers = identifierRows,
                identifierIds = identifiers.map { it.id },
                identifierChoices = identifiers.map { identifier ->
                    CounterpartyCopy.identifierLabel(identifier.idType, identifier.normalizedValue)
                },
                monthSummary = getApplication<Application>().getString(
                    R.string.organise_counterparty_average,
                    averageLabel
                ) + " $receivedLabel",
                monthTotal = MoneyFormats.formatAbsolute(totals.debitMinor, "INR"),
                monthMeta = getApplication<Application>().getString(
                    R.string.organise_counterparty_month_count,
                    debitCountLabel,
                    monthLabel
                ),
                spendRows = spendRows,
                isAutoFileOn = AutoFilePreferences(getApplication()).isFamiliarAutoFileEnabled(),
                isAutoApproveAllowed = row.isAutoApproveAllowed,
                isMissing = false,
                canEdit = row.kind != "OWN_ACCOUNT"
            )
        }
    }
    private fun monthTransactions(
        transactions: List<TransactionEntity>,
        id: String,
        nowEpochMs: Long
    ): List<TransactionEntity> {
        val nowDate: LocalDate = Instant.ofEpochMilli(nowEpochMs).atZone(SpendPeriod.IST).toLocalDate()
        val startMs: Long = nowDate.withDayOfMonth(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
        val endMs: Long = nowDate.withDayOfMonth(1).plusMonths(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
        return transactions.filter { row ->
            row.counterpartyId == id &&
                row.deletedAtEpochMs == null &&
                row.isReviewed &&
                row.possibleDuplicateOfId == null &&
                row.occurredAtEpochMs >= startMs &&
                row.occurredAtEpochMs < endMs
        }.sortedByDescending { row -> row.occurredAtEpochMs }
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
    private fun setDefaultCategory(categoryId: String): Unit {
        viewModelScope.launch {
            val row: CounterpartyEntity = repository.find(counterpartyId) ?: return@launch
            ruleStore.addForCounterparty(counterpartyId, row.displayName, categoryId)
            refresh()
        }
    }

    private fun setAutoApprove(isEnabled: Boolean): Unit {
        viewModelScope.launch {
            repository.setAutoApproveAllowed(counterpartyId, isEnabled)
            refresh()
        }
    }

    private fun linkVpa(vpa: String, applyToPast: Boolean): Unit {
        viewModelScope.launch {
            app.transactionInboxRepository.linkVpa(counterpartyId, vpa, applyToPast)
            refresh()
        }
    }

    private fun forgetIdentifier(identifierId: String): Unit {
        viewModelScope.launch {
            repository.forgetIdentifier(identifierId)
            refresh()
        }
    }

    private fun rename(name: String): Unit {
        viewModelScope.launch {
            val oldName: String = repository.find(counterpartyId)?.displayName ?: return@launch
            if (!repository.rename(counterpartyId, name)) {
                return@launch
            }
            mutableEffects.emit(
                CounterpartyDetailEffect.ShowUndo(
                    getApplication<Application>().getString(R.string.organise_counterparty_renamed, name),
                    CounterpartyDetailEvent.UndoRename(oldName)
                )
            )
            refresh()
        }
    }

    private fun undoRename(oldName: String): Unit {
        viewModelScope.launch {
            repository.undoRename(counterpartyId, oldName)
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
