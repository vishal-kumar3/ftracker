package com.ftracker.mobile.feature.transactions.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.ApprovalPreview
import com.ftracker.mobile.feature.transactions.domain.CategoryStore
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.DeleteSyncUpdate
import com.ftracker.mobile.feature.transactions.domain.ManualTransactionCreate
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddTransactionUiState(
    val segment: AddTransactionSegment = AddTransactionSegment.SPENT,
    val receivedKind: ReceivedTransactionKind = ReceivedTransactionKind.FRIEND_PAID_BACK,
    val amountMinor: Long = 0L,
    val merchantName: String = "",
    val pickedAccountId: String? = null,
    val isAccountPicked: Boolean = false,
    val pickedTransferToAccountId: String? = null,
    val selectedCategoryId: String? = null,
    val occurredAtEpochMs: Long = System.currentTimeMillis(),
    val channel: TransactionChannel = TransactionChannel.UNKNOWN,
    val note: String = "",
    val tagsText: String = "",
    val accounts: List<AccountEntity> = emptyList(),
    val categories: List<LedgerCategory> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val budgets: List<CategoryBudgetRow> = emptyList(),
    val isSaving: Boolean = false
) {
    /** A move is between the user's own money; paying a card is a bill payment, so cards are left out. */
    val moveAccounts: List<AccountEntity>
        get() = accounts.filter { account -> account.kind != "CREDIT_CARD" }

    /** Null means Cash. Until the user picks, money received goes to the first bank account and a move starts from one. */
    val selectedAccountId: String?
        get() = when {
            segment == AddTransactionSegment.MOVED ->
                pickedAccountId?.takeIf { id -> isAccountPicked && moveAccounts.any { account -> account.id == id } }
                    ?: firstBankId ?: moveAccounts.firstOrNull()?.id
            isAccountPicked -> pickedAccountId
            segment == AddTransactionSegment.RECEIVED -> firstBankId
            else -> null
        }

    /** Where a move goes. Until the user picks, the first account other than the source. */
    val selectedTransferToAccountId: String?
        get() = pickedTransferToAccountId ?: moveAccounts.firstOrNull { account -> account.id != selectedAccountId }?.id

    private val firstBankId: String?
        get() = accounts.firstOrNull { account -> account.kind == "BANK" }?.id
}

sealed interface AddTransactionEvent {
    data class SetSegment(val segment: AddTransactionSegment) : AddTransactionEvent
    data class SetReceivedKind(val kind: ReceivedTransactionKind) : AddTransactionEvent
    data class SetAmount(val amountMinor: Long) : AddTransactionEvent
    data class SetMerchant(val merchantName: String) : AddTransactionEvent
    data class SetAccount(val accountId: String?) : AddTransactionEvent
    data class SetTransferToAccount(val accountId: String) : AddTransactionEvent
    data class SetCategory(val categoryId: String?) : AddTransactionEvent
    data class SetDate(val occurredAtEpochMs: Long) : AddTransactionEvent
    data class SetChannel(val channel: TransactionChannel) : AddTransactionEvent
    data class SetNote(val note: String) : AddTransactionEvent
    data class SetTags(val tagsText: String) : AddTransactionEvent
    data object Save : AddTransactionEvent
}

sealed interface AddTransactionEffect {
    data class Saved(val transactionId: String) : AddTransactionEffect
    data class ValidationError(val messageResId: Int) : AddTransactionEffect
    data object SaveFailed : AddTransactionEffect
}

class AddTransactionViewModel(application: Application) : AndroidViewModel(application) {
    private val app: FtrackerApplication = application as FtrackerApplication
    private val accountRepository: AccountRepository = app.accountRepository
    private val categoryStore: CategoryStore = app.categoryStore
    private val transactionRepository: TransactionInboxRepository = app.transactionInboxRepository
    private val mutableUiState: MutableStateFlow<AddTransactionUiState> =
        MutableStateFlow(AddTransactionUiState())
    private val mutableEffects: MutableSharedFlow<AddTransactionEffect> = MutableSharedFlow()
    val uiState = mutableUiState.asStateFlow()
    val effects = mutableEffects.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                accountRepository.observeAccounts(),
                categoryStore.observeCategories(),
                accountRepository.observeActiveTransactions(),
                app.categoryBudgetStore.observeBudgets()
            ) { accounts, categories, transactions, budgets ->
                AddTransactionData(accounts, categories, transactions, budgets)
            }.collect { data ->
                mutableUiState.update { state ->
                    state.copy(
                        accounts = data.accounts.filter { account ->
                            account.isApproved && !account.isArchived && account.deletedAtEpochMs == null
                        },
                        categories = data.categories,
                        transactions = data.transactions,
                        budgets = data.budgets
                    )
                }
            }
        }
    }

    fun onEvent(event: AddTransactionEvent): Unit {
        when (event) {
            is AddTransactionEvent.SetSegment -> mutableUiState.update { state ->
                state.copy(segment = event.segment)
            }
            is AddTransactionEvent.SetReceivedKind -> mutableUiState.update { state ->
                state.copy(receivedKind = event.kind)
            }
            is AddTransactionEvent.SetAmount -> mutableUiState.update { state ->
                state.copy(amountMinor = event.amountMinor)
            }
            is AddTransactionEvent.SetMerchant -> mutableUiState.update { state ->
                state.copy(merchantName = event.merchantName)
            }
            is AddTransactionEvent.SetAccount -> mutableUiState.update { state ->
                state.copy(pickedAccountId = event.accountId, isAccountPicked = true)
            }
            is AddTransactionEvent.SetTransferToAccount -> mutableUiState.update { state ->
                state.copy(pickedTransferToAccountId = event.accountId)
            }
            is AddTransactionEvent.SetCategory -> mutableUiState.update { state ->
                state.copy(selectedCategoryId = event.categoryId)
            }
            is AddTransactionEvent.SetDate -> mutableUiState.update { state ->
                state.copy(occurredAtEpochMs = event.occurredAtEpochMs)
            }
            is AddTransactionEvent.SetChannel -> mutableUiState.update { state ->
                state.copy(channel = event.channel)
            }
            is AddTransactionEvent.SetNote -> mutableUiState.update { state ->
                state.copy(note = event.note)
            }
            is AddTransactionEvent.SetTags -> mutableUiState.update { state ->
                state.copy(tagsText = event.tagsText)
            }
            AddTransactionEvent.Save -> save()
        }
    }

    fun approvalPreview(state: AddTransactionUiState): ApprovalPreview? {
        if (state.amountMinor <= 0L) {
            return null
        }
        val nowEpochMs: Long = System.currentTimeMillis()
        val kind: TransactionMoneyKind = TransactionMoneyKindMapping.forAdd(state.segment, state.receivedKind)
        val account: AccountEntity? = state.accounts.firstOrNull { row ->
            row.id == state.selectedAccountId
        }
        val categoryId: String? = categoryIdFor(state, kind)
        val candidate: TransactionEntity = TransactionEntity(
            id = PREVIEW_TRANSACTION_ID,
            sourceAlertId = PREVIEW_TRANSACTION_ID,
            sourceBankCode = account?.bankCode,
            type = kind.type.name,
            amountMinor = state.amountMinor,
            currencyCode = "INR",
            channel = state.channel.name,
            instrumentType = account?.kind ?: "UNKNOWN",
            instrumentLastDigits = account?.lastDigits,
            merchantName = state.merchantName.trim().ifBlank { null },
            reference = null,
            availableBalanceMinor = null,
            confidence = 1.0,
            occurredAtEpochMs = state.occurredAtEpochMs,
            createdAtEpochMs = nowEpochMs,
            updatedAtEpochMs = nowEpochMs,
            deletedAtEpochMs = null,
            isReviewed = true,
            possibleDuplicateOfId = null,
            categoryId = categoryId,
            accountId = account?.id,
            transferCounterpartyAccountId = if (state.segment == AddTransactionSegment.MOVED) {
                state.selectedTransferToAccountId
            } else {
                null
            },
            note = state.note.trim().ifBlank { null },
            tagsJson = TransactionTags.encode(kind.tags)
        )
        return ApprovalPreview.calculate(
            transactions = state.transactions,
            candidate = candidate,
            categoryId = categoryId,
            categoryBudgets = state.budgets,
            nowEpochMs = nowEpochMs
        )
    }

    private fun save(): Unit {
        val state: AddTransactionUiState = mutableUiState.value
        if (state.isSaving) {
            return
        }
        if (state.amountMinor <= 0L) {
            viewModelScope.launch { mutableEffects.emit(AddTransactionEffect.ValidationError(R.string.addedit_amount_required)) }
            return
        }
        if (state.segment == AddTransactionSegment.MOVED &&
            !AddEditFormats.isValidTransferPair(state.selectedAccountId, state.selectedTransferToAccountId)
        ) {
            viewModelScope.launch { mutableEffects.emit(AddTransactionEffect.ValidationError(R.string.addedit_transfer_pick_accounts)) }
            return
        }
        if (state.note.length > TransactionTags.MAX_NOTE_LENGTH) {
            viewModelScope.launch { mutableEffects.emit(AddTransactionEffect.ValidationError(R.string.addedit_note_too_long)) }
            return
        }
        val rawTags: List<String> = state.tagsText.split(',').map { tag -> tag.trim() }.filter { tag -> tag.isNotEmpty() }
        val kind: TransactionMoneyKind = TransactionMoneyKindMapping.forAdd(state.segment, state.receivedKind)
        val combinedTags: List<String> = (kind.tags + rawTags)
            .map { tag -> tag.lowercase() }
            .distinct()
        if (combinedTags.size > TransactionTags.MAX_TAGS ||
            rawTags.any { tag -> tag.length > TransactionTags.MAX_TAG_LENGTH }
        ) {
            viewModelScope.launch { mutableEffects.emit(AddTransactionEffect.ValidationError(R.string.addedit_tags_invalid)) }
            return
        }
        val account: AccountEntity? = state.accounts.firstOrNull { row -> row.id == state.selectedAccountId }
        val isMove: Boolean = state.segment == AddTransactionSegment.MOVED
        val tags: List<String> = TransactionTags.normalize(kind.tags + rawTags)
        val create: ManualTransactionCreate = ManualTransactionCreate(
            amountMinor = state.amountMinor,
            merchantName = if (isMove) null else state.merchantName.trim().ifBlank { null },
            type = kind.type,
            channel = state.channel,
            instrumentLastDigits = account?.lastDigits,
            accountId = account?.id,
            transferCounterpartyAccountId = if (isMove) state.selectedTransferToAccountId else null,
            categoryId = categoryIdFor(state, kind),
            note = state.note.trim().ifBlank { null },
            tags = tags,
            occurredAtEpochMs = state.occurredAtEpochMs
        )
        mutableUiState.update { current -> current.copy(isSaving = true) }
        viewModelScope.launch {
            runCatching { transactionRepository.createManual(create) }
                .onSuccess { item ->
                    mutableEffects.emit(AddTransactionEffect.Saved(item.id))
                    mutableUiState.update { current -> current.copy(isSaving = false) }
                }
                .onFailure {
                    mutableUiState.update { current -> current.copy(isSaving = false) }
                    mutableEffects.emit(AddTransactionEffect.SaveFailed)
                }
        }
    }

    private fun categoryIdFor(
        state: AddTransactionUiState,
        kind: TransactionMoneyKind
    ): String? {
        return when {
            state.segment == AddTransactionSegment.SPENT -> state.selectedCategoryId
            kind.type.name == "TRANSFER" -> "transfer"
            kind.type.name == "CREDIT" -> "income"
            else -> null
        }
    }

    private data class AddTransactionData(
        val accounts: List<AccountEntity>,
        val categories: List<LedgerCategory>,
        val transactions: List<TransactionEntity>,
        val budgets: List<CategoryBudgetRow>
    )

    private companion object {
        const val PREVIEW_TRANSACTION_ID: String = "add-preview"
    }
}
