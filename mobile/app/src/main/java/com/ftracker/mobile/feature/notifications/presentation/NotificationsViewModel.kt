package com.ftracker.mobile.feature.notifications.presentation

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.notifications.CaptureHeartbeat
import com.ftracker.mobile.core.transactions.TeachSpan
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.feature.transactions.domain.UnmatchedTeachAlert
import kotlinx.coroutines.flow.first
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow
import com.ftracker.mobile.feature.notifications.InboxPreferences
import com.ftracker.mobile.feature.notifications.domain.CategoryLabelMatch
import com.ftracker.mobile.feature.notifications.domain.InboxCreditLimitCopy
import com.ftracker.mobile.feature.notifications.domain.InboxFilteredItems
import com.ftracker.mobile.feature.notifications.domain.InboxListFilter
import com.ftracker.mobile.feature.notifications.domain.InboxVisibleItems
import com.ftracker.mobile.feature.rules.domain.MerchantRuleStore
import com.ftracker.mobile.feature.transactions.domain.CategoryStore
import com.ftracker.mobile.feature.transactions.domain.CategoryUsage
import com.ftracker.mobile.feature.transactions.domain.CategoryUsageRanking
import com.ftracker.mobile.feature.transactions.domain.CategoryUsageSource
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.StatementLineMatcher
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.time.ZoneId

class NotificationsViewModel internal constructor(
    private val repository: TransactionInboxRepository,
    private val accountRepository: AccountRepository,
    private val categoryStore: CategoryStore,
    private val categoryUsageSource: CategoryUsageSource,
    private val merchantRuleStore: MerchantRuleStore,
    initialIsCompactView: Boolean,
    private val persistCompactView: (Boolean) -> Unit,
    private val readString: (Int, List<Any>) -> String,
    private val readListenerStatus: () -> ListenerStatus,
    private val openOutput: (Uri) -> OutputStream?,
    private val openInput: (Uri) -> java.io.InputStream? = { null },
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
    private val observeTransactions: () -> Flow<List<TransactionEntity>> = { flowOf(emptyList()) },
    private val observeCategoryBudgets: () -> Flow<List<CategoryBudgetRow>> = { flowOf(emptyList()) }
) : ViewModel() {
    constructor(application: Application) : this(
        repository = (application as FtrackerApplication).transactionInboxRepository,
        accountRepository = application.accountRepository,
        categoryStore = application.categoryStore,
        categoryUsageSource = application.categoryUsageSource,
        merchantRuleStore = application.merchantRuleStore,
        initialIsCompactView = InboxPreferences(application).isCompactView(),
        persistCompactView = { isCompact: Boolean -> InboxPreferences(application).setCompactView(isCompact) },
        readString = { resId: Int, args: List<Any> -> application.getString(resId, *args.toTypedArray()) },
        readListenerStatus = {
            val isEnabled: Boolean = NotificationManagerCompat
                .getEnabledListenerPackages(application)
                .contains(application.packageName)
            ListenerStatus(
                isEnabled = isEnabled,
                isCaptureLikelyAlive = CaptureHeartbeat.isLikelyAlive(
                    enabledInSettings = isEnabled,
                    connectedAtEpochMs = CaptureHeartbeat.connectedAtEpochMs(application),
                    disconnectedAtEpochMs = CaptureHeartbeat.disconnectedAtEpochMs(application)
                )
            )
        },
        openOutput = { uri: Uri -> application.contentResolver.openOutputStream(uri) },
        openInput = { uri: Uri -> application.contentResolver.openInputStream(uri) },
        observeTransactions = { application.accountRepository.observeActiveTransactions() },
        observeCategoryBudgets = { application.categoryBudgetStore.observeBudgets() }
    )

    data class ListenerStatus(val isEnabled: Boolean, val isCaptureLikelyAlive: Boolean)

    private val mutableUiState: MutableStateFlow<NotificationsUiState> = MutableStateFlow(
        NotificationsUiState(isCompactView = initialIsCompactView)
    )
    val uiState: StateFlow<NotificationsUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<NotificationsEffect> = MutableSharedFlow()
    val effects: SharedFlow<NotificationsEffect> = mutableEffects.asSharedFlow()
    private var fileAfterLimitIds: List<String>? = null
    // True from Save until the limit flow finishes; a rotation then must not drop the deferred bulk ids.
    private var isSavingLimit: Boolean = false

    // ponytail: in-memory only; a killed process starts a new session (Fragment still seeds total from saved state).
    var progress: InboxProgress? = null
    var progressFilter: InboxListFilter? = null

    init {
        refreshListenerStatus()
        viewModelScope.launch {
            repository.observePendingInbox().collect { items ->
                val rules = merchantRuleStore.listRules()
                mutableUiState.update { currentState ->
                    refreshDerived(
                        currentState.copy(
                            items = InboxVisibleItems.from(items),
                            merchantRules = rules
                        )
                    )
                }
            }
        }
        viewModelScope.launch {
            accountRepository.observeAccounts().collect { accounts ->
                mutableUiState.update { currentState ->
                    currentState.copy(accounts = accounts.filter { account -> !account.isArchived })
                }
            }
        }
        viewModelScope.launch {
            categoryStore.observeCategories().collect { categories ->
                mutableUiState.update { currentState ->
                    currentState.copy(categories = categories)
                }
            }
        }
        viewModelScope.launch {
            observeTransactions().collect { transactions ->
                mutableUiState.update { currentState -> currentState.copy(transactions = transactions) }
            }
        }
        viewModelScope.launch {
            observeCategoryBudgets().collect { budgets ->
                mutableUiState.update { currentState -> currentState.copy(categoryBudgets = budgets) }
            }
        }
    }

    fun onEvent(event: NotificationsEvent): Unit {
        when (event) {
            NotificationsEvent.RefreshListenerStatus -> refreshListenerStatus()
            NotificationsEvent.OpenListenerSettings -> viewModelScope.launch {
                mutableEffects.emit(
                    NotificationsEffect.OpenIntent(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                )
            }
            is NotificationsEvent.Approve -> viewModelScope.launch {
                approveOne(event.transactionId, event.categoryId)
            }
            is NotificationsEvent.TeachAndApprove -> viewModelScope.launch {
                teachAndApprove(event.alertId, event.spans)
            }
            is NotificationsEvent.SaveLimitAndApprove -> {
                isSavingLimit = true
                viewModelScope.launch {
                    try {
                        saveLimitAndApprove(event)
                    } finally {
                        isSavingLimit = false
                    }
                }
            }
            NotificationsEvent.CancelCreditLimit -> if (!isSavingLimit) fileAfterLimitIds = null
            is NotificationsEvent.ApproveMany -> viewModelScope.launch {
                val ready: MutableList<String> = mutableListOf()
                val needing: MutableList<String> = mutableListOf()
                for (transactionId: String in event.transactionIds) {
                    if (repository.creditCardNeedingLimit(transactionId) != null) {
                        needing.add(transactionId)
                    } else {
                        ready.add(transactionId)
                    }
                }
                if (needing.isEmpty()) {
                    fileAfterLimitIds = null
                    publishApproved(approveIds(ready))
                    return@launch
                }
                fileAfterLimitIds = ready
                if (!promptForCreditLimit(listOf(needing.first()))) {
                    val deferred: List<String> = fileAfterLimitIds.orEmpty()
                    fileAfterLimitIds = null
                    publishApproved(approveIds(deferred))
                }
            }
            is NotificationsEvent.EditAndApprove -> viewModelScope.launch {
                fileAfterLimitIds = null
                if (promptForCreditLimit(listOf(event.update.transactionId), event.update)) {
                    return@launch
                }
                if (repository.editAndApprove(event.update)) {
                    mutableEffects.emit(
                        NotificationsEffect.OfferUndo(
                            messageResId = R.string.inbox_approved,
                            undo = InboxUndo.Approve(listOf(event.update.transactionId))
                        )
                    )
                    val counterpartyId: String? =
                        repository.counterpartyIdForTransaction(event.update.transactionId)
                    if (counterpartyId != null) {
                        val count: Int = repository.countSimilarToCounterparty(counterpartyId)
                        if (count > 0) {
                            mutableEffects.emit(
                                NotificationsEffect.OfferApplyToSimilar(counterpartyId, count)
                            )
                        }
                    }
                } else {
                    mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            is NotificationsEvent.AssignAccount -> viewModelScope.launch {
                    if (repository.assignAccount(
                            event.transactionId,
                            event.accountId,
                            event.rememberAlias
                        )) {
                        mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.account_assigned))
                    } else {
                        mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.notification_action_failed))
                    }
                }
                is NotificationsEvent.ApplyToSimilar -> viewModelScope.launch {
                    repository.applyCounterpartyToSimilar(event.counterpartyId)
                }
            is NotificationsEvent.Reject -> viewModelScope.launch {
                if (repository.reject(event.transactionId)) {
                    mutableEffects.emit(
                        NotificationsEffect.OfferUndo(
                            messageResId = R.string.inbox_rejected,
                            undo = InboxUndo.Reject(event.transactionId)
                        )
                    )
                } else {
                    mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            is NotificationsEvent.RejectMany -> viewModelScope.launch {
                val rejected: MutableList<String> = mutableListOf()
                for (transactionId: String in event.transactionIds) {
                    if (repository.reject(transactionId)) {
                        rejected.add(transactionId)
                    }
                }
                if (rejected.isNotEmpty()) {
                    mutableEffects.emit(
                        NotificationsEffect.OfferUndo(
                            messageResId = R.string.inbox_s8_discarded_many,
                            undo = InboxUndo.RejectMany(rejected),
                            message = readString(R.string.inbox_s8_discarded_many, listOf(rejected.size))
                        )
                    )
                } else {
                    mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            is NotificationsEvent.NotDuplicate -> viewModelScope.launch {
                val twinId: String? = repository.markNotDuplicate(event.transactionId)
                if (twinId != null) {
                    mutableEffects.emit(
                        NotificationsEffect.OfferUndo(
                            messageResId = R.string.inbox_marked_not_duplicate,
                            undo = InboxUndo.NotDuplicate(event.transactionId, twinId)
                        )
                    )
                } else {
                    mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            is NotificationsEvent.SameAsDuplicate -> viewModelScope.launch {
                if (repository.reject(event.transactionId)) {
                    mutableEffects.emit(
                        NotificationsEffect.OfferUndo(
                            messageResId = R.string.inbox_removed_duplicate,
                            undo = InboxUndo.Reject(event.transactionId)
                        )
                    )
                } else {
                    mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            is NotificationsEvent.Dismiss -> viewModelScope.launch {
                if (repository.dismiss(event.alertId)) {
                    mutableEffects.emit(
                        NotificationsEffect.OfferUndo(
                            messageResId = R.string.inbox_dismissed,
                            undo = InboxUndo.Dismiss(event.alertId)
                        )
                    )
                } else {
                    mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            is NotificationsEvent.Undo -> viewModelScope.launch {
                val wasRestored: Boolean = when (val undo = event.undo) {
                    is InboxUndo.Approve -> {
                        var restoredAny: Boolean = false
                        for (transactionId in undo.transactionIds) {
                            if (repository.unapprove(transactionId)) {
                                restoredAny = true
                            }
                        }
                        restoredAny
                    }
                    is InboxUndo.Reject -> repository.unreject(undo.transactionId)
                    is InboxUndo.RejectMany -> {
                        var restoredAny: Boolean = false
                        for (transactionId in undo.transactionIds) {
                            if (repository.unreject(transactionId)) {
                                restoredAny = true
                            }
                        }
                        restoredAny
                    }
                    is InboxUndo.Dismiss -> repository.undismiss(undo.alertId)
                    is InboxUndo.NotDuplicate -> repository.restorePossibleDuplicate(undo.transactionId, undo.duplicateOfId)
                }
                if (!wasRestored) {
                    mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.notification_action_failed))
                }
            }
            NotificationsEvent.ClearInbox -> viewModelScope.launch {
                repository.clearInbox()
            }
            NotificationsEvent.ReparseUnmatched -> viewModelScope.launch {
                val reparsed: Int = repository.reparseUnmatchedAlerts()
                if (reparsed == 0) {
                    mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.inbox_s8_reparsed_none))
                } else {
                    mutableEffects.emit(
                        NotificationsEffect.ShowQuantityMessage(
                            messageResId = R.plurals.inbox_s8_reparsed,
                            quantity = reparsed
                        )
                    )
                }
            }
            is NotificationsEvent.ExportCsv -> exportCsv(
                uri = event.uri,
                successResId = R.plurals.export_csv_success
            ) { writer -> repository.exportLedgerCsv(options = event.options, writer = writer) }
            is NotificationsEvent.ExportCardStatementsCsv -> exportCsv(
                uri = event.uri,
                successResId = R.plurals.export_statements_csv_success
            ) { writer -> repository.exportCardStatementsCsv(writer, event.privacy) }
            is NotificationsEvent.ImportCsv -> importCsv(event.uri)
            NotificationsEvent.ToggleCompactView -> {
                val isCompact: Boolean = !mutableUiState.value.isCompactView
                persistCompactView(isCompact)
                mutableUiState.update { currentState ->
                    currentState.copy(isCompactView = isCompact, selectedAlertIds = emptySet())
                }
            }
            is NotificationsEvent.SetParseStatus -> updateFilter { filter ->
                filter.copy(parseStatus = event.status)
            }
            is NotificationsEvent.SetAccountFilter -> updateFilter { filter ->
                filter.copy(accountId = event.accountId)
            }
            is NotificationsEvent.SetDateFilter -> updateFilter { filter ->
                filter.copy(date = event.date)
            }
            NotificationsEvent.ClearFilters -> updateFilter { InboxListFilter() }
            is NotificationsEvent.SelectCategory -> mutableUiState.update { currentState ->
                val next: MutableMap<String, String> =
                    currentState.pendingCategoryByTransactionId.toMutableMap()
                if (event.categoryId.isNullOrBlank()) {
                    next.remove(event.transactionId)
                } else {
                    next[event.transactionId] = event.categoryId
                }
                currentState.copy(pendingCategoryByTransactionId = next)
            }
            is NotificationsEvent.ConfirmMerchant -> mutableUiState.update { currentState ->
                currentState.copy(
                    confirmedMerchantTransactionIds =
                        currentState.confirmedMerchantTransactionIds + event.transactionId
                )
            }
            is NotificationsEvent.ToggleSelection -> mutableUiState.update { currentState ->
                val item: TransactionInboxItem? =
                    currentState.visibleItems.firstOrNull { candidate -> candidate.alertId == event.alertId }
                if (item?.hasParsedTransaction != true || item.isPossibleDuplicate) {
                    return@update currentState
                }
                val next: MutableSet<String> = currentState.selectedAlertIds.toMutableSet()
                if (!next.add(event.alertId)) {
                    next.remove(event.alertId)
                }
                currentState.copy(selectedAlertIds = next)
            }
            NotificationsEvent.SelectAllVisible -> mutableUiState.update { currentState ->
                currentState.copy(
                    selectedAlertIds = currentState.visibleItems
                        .filter { item -> item.hasParsedTransaction && !item.isPossibleDuplicate }
                        .map { item -> item.alertId }
                        .toSet()
                )
            }
            NotificationsEvent.ClearSelection -> mutableUiState.update { currentState ->
                currentState.copy(selectedAlertIds = emptySet())
            }
            NotificationsEvent.SnapshotCategoryUsage -> viewModelScope.launch {
                val sinceEpochMs: Long = nowEpochMs() - CategoryUsageRanking.WINDOW_MS
                val usage: List<CategoryUsage> = categoryUsageSource.usageSince(sinceEpochMs)
                mutableUiState.update { currentState -> currentState.copy(categoryUsage = usage) }
            }
            is NotificationsEvent.CreateCategory -> viewModelScope.launch {
                val existing: LedgerCategory? = CategoryLabelMatch.exact(mutableUiState.value.categories, event.label)
                if (existing != null) {
                    // An unpicked emoji is only the dialog's suggestion; it must never overwrite a stored one.
                    val pickedEmoji: String? = event.emoji?.trim()?.takeIf { glyph: String -> event.isEmojiPicked && glyph.isNotEmpty() }
                    if (!existing.isBuiltIn && pickedEmoji != null && pickedEmoji != existing.emoji) {
                        runCatching {
                            categoryStore.update(existing.id, existing.label, pickedEmoji, nowEpochMs())
                        }.onFailure {
                            mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.inbox_category_emoji_invalid))
                        }
                    }
                    val reviewId: String? = mutableUiState.value.currentReviewItem?.transactionId
                    if (reviewId != null) {
                        onEvent(NotificationsEvent.SelectCategory(reviewId, existing.id))
                    }
                } else {
                    runCatching {
                        categoryStore.create(event.label, event.emoji, nowEpochMs())
                    }.onSuccess { created ->
                        val reviewId: String? = mutableUiState.value.currentReviewItem?.transactionId
                        if (reviewId != null) {
                            onEvent(NotificationsEvent.SelectCategory(reviewId, created.id))
                        }
                    }.onFailure {
                        mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.inbox_category_invalid))
                    }
                }
            }
            is NotificationsEvent.UpdateCategory -> viewModelScope.launch {
                runCatching {
                    categoryStore.update(event.id, event.label, event.emoji, nowEpochMs())
                }.onFailure {
                    mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.inbox_category_invalid))
                }
            }
            is NotificationsEvent.DeleteCategory -> viewModelScope.launch {
                categoryStore.delete(event.id)
                mutableUiState.update { currentState ->
                    val next: MutableMap<String, String> =
                        currentState.pendingCategoryByTransactionId.toMutableMap()
                    next.entries.removeAll { entry -> entry.value == event.id }
                    currentState.copy(pendingCategoryByTransactionId = next)
                }
            }
        }
    }

    private suspend fun promptForCreditLimit(
        transactionIds: List<String>,
        edit: TransactionCandidateUpdate? = null
    ): Boolean {
        for (transactionId: String in transactionIds) {
            val accountId: String? = repository.creditCardNeedingLimit(transactionId)
            if (accountId != null) {
                val categoryId: String? = edit?.categoryId
                    ?: mutableUiState.value.pendingCategoryByTransactionId[transactionId]
                    ?: mutableUiState.value.items.firstOrNull { item -> item.transactionId == transactionId }?.categoryId
                mutableEffects.emit(
                    NotificationsEffect.PromptCreditLimit(
                        accountId = accountId,
                        cardLabel = creditLimitCardLabel(accountId),
                        transactionId = transactionId,
                        categoryId = categoryId,
                        edit = edit
                    )
                )
                return true
            }
        }
        return false
    }

    private suspend fun creditLimitCardLabel(accountId: String): String {
        val account: AccountEntity? = accountRepository.listActiveAccounts()
            .firstOrNull { candidate -> candidate.id == accountId }
        val label: String? = InboxCreditLimitCopy.cardLabel(account?.displayName, account?.lastDigits)
        if (label != null) {
            return label
        }
        return readString(R.string.inbox_credit_limit_this_card, emptyList())
    }

    /** Null when the alert was parsed, dismissed or is noise, so there is nothing to teach. */
    suspend fun unreadableAlert(alertId: String): UnmatchedTeachAlert? = repository.unmatchedAlertForTeach(alertId)

    private suspend fun teachAndApprove(alertId: String, spans: List<TeachSpan>): Unit {
        if (!repository.teachUnmatchedAlert(alertId, spans)) {
            mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.inbox_s8_teach_failed))
            return
        }
        val filed: TransactionInboxItem? = repository.observeInbox().first()
            .firstOrNull { item -> item.alertId == alertId && item.transactionId != null }
        val transactionId: String? = filed?.transactionId
        // A possible duplicate stays in the queue so the user decides; an auto-approved row is already filed.
        if (transactionId != null && !filed.isReviewed && !filed.isPossibleDuplicate) {
            approveOne(transactionId, null)
        } else {
            mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.inbox_s8_teach_saved))
        }
    }

    private suspend fun approveOne(transactionId: String, categoryId: String?): Unit {
        fileAfterLimitIds = null
        val resolved: String? = categoryId
            ?: mutableUiState.value.pendingCategoryByTransactionId[transactionId]
        val accountId: String? = repository.creditCardNeedingLimit(transactionId)
        if (accountId != null) {
            mutableEffects.emit(
                NotificationsEffect.PromptCreditLimit(
                    accountId = accountId,
                    cardLabel = creditLimitCardLabel(accountId),
                    transactionId = transactionId,
                    categoryId = resolved
                )
            )
            return
        }

        if (repository.approve(transactionId, resolved)) {
            mutableEffects.emit(
                NotificationsEffect.OfferUndo(
                    messageResId = R.string.inbox_approved,
                    undo = InboxUndo.Approve(listOf(transactionId))
                )
            )
        } else {
            mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.notification_action_failed))
        }
    }

    private suspend fun saveLimitAndApprove(event: NotificationsEvent.SaveLimitAndApprove): Unit {
        val waiting: TransactionInboxItem? = mutableUiState.value.items.firstOrNull { item ->
            item.transactionId == event.transactionId && !item.isReviewed
        }
        val label: String = mutableUiState.value.categories
            .firstOrNull { category -> category.id == event.categoryId }
            ?.label
            ?: readString(R.string.home_kind_spend, emptyList())
        val amountText: String = MoneyFormats.formatAbsolute(
            waiting?.amountMinor ?: 0L,
            waiting?.currencyCode ?: "INR"
        )
        if (!repository.setCreditLimit(event.accountId, event.limitMinor)) {
            mutableEffects.emit(NotificationsEffect.CreditLimitFailed(R.string.inbox_credit_limit_failed))
            return
        }
        val deferred: List<String>? = fileAfterLimitIds
        fileAfterLimitIds = null
        val duplicateOfId: String? = if (event.edit == null && waiting?.isPossibleDuplicate == true) {
            repository.markNotDuplicate(event.transactionId)
        } else {
            null
        }
        val approved: Boolean = if (event.edit != null) {
            repository.editAndApprove(event.edit)
        } else {
            repository.approve(event.transactionId, event.categoryId)
        }
        if (!approved) {
            duplicateOfId?.let { twinId: String -> repository.restorePossibleDuplicate(event.transactionId, twinId) }
            fileAfterLimitIds = deferred
            mutableEffects.emit(
                NotificationsEffect.CreditLimitFailed(R.string.inbox_credit_limit_saved_not_filed)
            )
            return
        }
        val filed: MutableList<String> = mutableListOf(event.transactionId)
        if (event.edit == null && deferred != null) {
            filed.addAll(approveIds(deferred))
            mutableUiState.update { currentState -> currentState.copy(selectedAlertIds = emptySet()) }
        }
        mutableEffects.emit(NotificationsEffect.CreditLimitSaved)
        mutableEffects.emit(
            NotificationsEffect.OfferUndo(
                messageResId = R.string.inbox_limit_saved_approved,
                undo = InboxUndo.Approve(filed),
                message = readString(R.string.inbox_limit_saved_approved, listOf(label, amountText))
            )
        )
    }

    private suspend fun approveIds(transactionIds: List<String>): List<String> {
        val succeeded: MutableList<String> = mutableListOf()
        for (transactionId: String in transactionIds) {
            val categoryId: String? = mutableUiState.value.pendingCategoryByTransactionId[transactionId]
            if (repository.approve(transactionId, categoryId)) {
                succeeded.add(transactionId)
            }
        }
        return succeeded
    }

    private suspend fun publishApproved(succeeded: List<String>): Unit {
        if (succeeded.isEmpty()) {
            mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.notification_action_failed))
            return
        }
        mutableUiState.update { currentState -> currentState.copy(selectedAlertIds = emptySet()) }
        mutableEffects.emit(
            NotificationsEffect.OfferUndo(
                messageResId = R.string.inbox_approved,
                undo = InboxUndo.Approve(succeeded)
            )
        )
    }

    private fun updateFilter(transform: (InboxListFilter) -> InboxListFilter): Unit {
        mutableUiState.update { currentState ->
            refreshDerived(currentState.copy(filter = transform(currentState.filter)))
        }
    }

    private fun refreshDerived(state: NotificationsUiState): NotificationsUiState {
        val nowEpochMs: Long = nowEpochMs()
        // Inbox date windows (Today / 7 days / This month) follow IST, like statement days.
        val zone: ZoneId = StatementLineMatcher.IST
        val visible: List<TransactionInboxItem> =
            InboxFilteredItems.apply(state.items, state.filter, nowEpochMs, zone)
        val queue: List<TransactionInboxItem> =
            InboxFilteredItems.reviewQueue(state.items, state.filter, nowEpochMs, zone)
        val visibleIds: Set<String> = visible.map { item -> item.alertId }.toSet()
        return state.copy(
            visibleItems = visible,
            reviewQueue = queue,
            selectedAlertIds = state.selectedAlertIds.intersect(visibleIds)
        )
    }

    private fun exportCsv(
        uri: Uri,
        successResId: Int,
        write: suspend (java.io.Writer) -> Int
    ): Unit {
        viewModelScope.launch {
            mutableUiState.update { currentState -> currentState.copy(isExporting = true) }
            runCatching {
                withContext(Dispatchers.IO) {
                    val outputStream: OutputStream = openOutput(uri)
                        ?: error("Export destination could not be opened")
                    OutputStreamWriter(outputStream, StandardCharsets.UTF_8).buffered().use { writer ->
                        write(writer)
                    }
                }
            }.onSuccess { rowCount ->
                mutableEffects.emit(
                    NotificationsEffect.ShowQuantityMessage(
                        messageResId = successResId,
                        quantity = rowCount
                    )
                )
            }.onFailure {
                mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.export_csv_failed))
            }
            mutableUiState.update { currentState -> currentState.copy(isExporting = false) }
        }
    }

    private fun importCsv(uri: Uri): Unit {
        viewModelScope.launch {
            mutableUiState.update { currentState -> currentState.copy(isImporting = true) }
            runCatching {
                withContext(Dispatchers.IO) {
                    val inputStream: java.io.InputStream = openInput(uri)
                        ?: error("Import source could not be opened")
                    inputStream.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                        repository.importLedgerCsv(reader)
                    }
                }
            }.onSuccess { result ->
                mutableEffects.emit(
                    NotificationsEffect.ShowImportCsvResult(
                        inserted = result.insertedCount,
                        skipped = result.skippedCount
                    )
                )
            }.onFailure {
                mutableEffects.emit(NotificationsEffect.ShowMessage(R.string.import_csv_failed))
            }
            mutableUiState.update { currentState -> currentState.copy(isImporting = false) }
        }
    }

    private fun refreshListenerStatus(): Unit {
        val status: ListenerStatus = readListenerStatus()
        mutableUiState.update { currentState ->
            currentState.copy(
                isListenerEnabled = status.isEnabled,
                isCaptureLikelyAlive = status.isCaptureLikelyAlive
            )
        }
    }
}
