package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.feature.transactions.domain.CsvExportOptions
import com.ftracker.mobile.feature.transactions.domain.ExportPrivacy
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.ItemTouchHelper
import com.ftracker.mobile.MainActivity
import com.ftracker.mobile.R
import com.ftracker.mobile.core.notifications.CaptureHeartbeat
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.PermissionPrompts
import com.ftracker.mobile.core.ui.components.CategoryKeyModel
import com.ftracker.mobile.core.ui.components.CategoryKeyState
import com.ftracker.mobile.core.ui.components.CategoryVisuals
import com.ftracker.mobile.core.ui.components.EmptyStateKind
import com.ftracker.mobile.core.ui.components.EmptyStateModel
import com.ftracker.mobile.core.ui.components.ToastModel
import com.ftracker.mobile.core.ui.components.ToastType
import com.ftracker.mobile.core.ui.components.TriageCardModel
import com.ftracker.mobile.core.ui.components.TriageCardView
import com.ftracker.mobile.core.ui.toastTypeFor
import com.ftracker.mobile.databinding.DialogCreditLimitBinding
import com.ftracker.mobile.databinding.DialogExportCsvBinding
import com.ftracker.mobile.databinding.DialogInboxFiltersBinding
import com.ftracker.mobile.databinding.FragmentNotificationsBinding
import com.ftracker.mobile.databinding.SheetInboxOptionsBinding
import com.ftracker.mobile.feature.accounts.domain.AccountApproval
import com.ftracker.mobile.feature.notifications.domain.InboxDateFilter
import com.ftracker.mobile.feature.notifications.domain.InboxFilteredItems
import com.ftracker.mobile.feature.notifications.domain.InboxParseStatus
import com.ftracker.mobile.feature.transactions.domain.StatementLineMatcher
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.presentation.EditTransactionDialog
import com.ftracker.mobile.feature.transactions.presentation.EditTransactionKind
import com.ftracker.mobile.feature.transactions.presentation.OwnTransfers
import androidx.constraintlayout.widget.ConstraintLayout
import com.ftracker.mobile.feature.pickers.presentation.CategorySheets
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DateFormat
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.concurrent.TimeUnit
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.feature.accounts.domain.AccountCreateRequest
import com.ftracker.mobile.feature.accounts.domain.CardMergeResult
import com.ftracker.mobile.feature.pickers.presentation.OptionPickerDialog
import com.ftracker.mobile.feature.pickers.domain.PickerOption
import com.ftracker.mobile.feature.transactions.domain.SyncMutationResult
import com.ftracker.mobile.feature.settings.AutoFilePreferences
import android.widget.LinearLayout
import com.ftracker.mobile.feature.home.domain.HomeDigest
import com.ftracker.mobile.feature.home.presentation.HomeMoney
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.insights.domain.SpendScope
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Job

class NotificationsFragment : Fragment() {
    private var binding: FragmentNotificationsBinding? = null
    // Activity-scoped so the Inbox session ("Filed n/total") survives leaving the tab and theme recreation.
    private val viewModel: NotificationsViewModel by activityViewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                return NotificationsViewModel(requireActivity().application) as T
            }
        }
    }
    private var pendingExportOptions: CsvExportOptions = CsvExportOptions()
    private var pendingExportIncludesStatements: Boolean = false
    private var reviewGestures: InboxReviewCardGestures? = null
    private var creditLimitDialog: AlertDialog? = null
    private var creditLimitBinding: DialogCreditLimitBinding? = null
    private var creditLimitCommitted: Boolean = false
    private var autoFilePromptDismissed: Boolean = false
    private var boundReviewTransactionId: String? = null
    private var boundTriageModel: TriageCardModel? = null
    private var unreadableCard: InboxUnreadableCard? = null
    private var unreadableJob: Job? = null
    private var progress: InboxProgress?
        get() = viewModel.progress
        set(value) { viewModel.progress = value }
    private var progressFilter: com.ftracker.mobile.feature.notifications.domain.InboxListFilter?
        get() = viewModel.progressFilter
        set(value) { viewModel.progressFilter = value }
    private var emptyAction: (() -> Unit)? = null
    private val inboxText: InboxText = InboxText { id: Int, args: Array<out Any> -> getString(id, *args) }
    private val selectionBackCallback: OnBackPressedCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed(): Unit {
            viewModel.onEvent(NotificationsEvent.ClearSelection)
        }
    }
    private val createCsvDocument: ActivityResultLauncher<String> = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            viewModel.onEvent(NotificationsEvent.ExportCsv(uri = uri, options = pendingExportOptions))
            if (pendingExportIncludesStatements) {
                launchCsvPicker(createStatementsCsvDocument, createExportFileName(prefix = "ftracker-card-statements"))
            }
        }
    }
    private val createStatementsCsvDocument: ActivityResultLauncher<String> = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            viewModel.onEvent(
                NotificationsEvent.ExportCardStatementsCsv(uri, pendingExportOptions.privacy)
            )
        }
    }
    private val openCsvDocument: ActivityResultLauncher<Array<String>> = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.onEvent(NotificationsEvent.ImportCsv(uri))
        }
    }
    private val adapter: NotificationsAdapter = NotificationsAdapter(
        onApprove = { transactionId ->
            itemFor(transactionId)?.let(::approveItem)
        },
        onEdit = { item -> showEditDialog(item) },
        onReject = { transactionId ->
            viewModel.onEvent(NotificationsEvent.Reject(transactionId))
        },
        onDismiss = { alertId ->
            viewModel.onEvent(NotificationsEvent.Dismiss(alertId))
        },
        onTeach = { alertId -> openTeach(alertId) },
        onShowMessage = { item -> showBankMessage(item) },
        onOwnTransfer = { item -> markOwnTransfer(item) },
        onNotTransfer = { item -> showEditDialog(item, EditTransactionKind.EVERYDAY) },
        onToggleSelection = { alertId ->
            viewModel.onEvent(NotificationsEvent.ToggleSelection(alertId))
        },
        onWhichAccount = { item -> showWhichAccount(item) },
        onPayee = { item -> openPayee(item) },
        onNotDuplicate = { transactionId ->
            viewModel.onEvent(NotificationsEvent.NotDuplicate(transactionId))
        },
        onSameAsDuplicate = { transactionId ->
            viewModel.onEvent(NotificationsEvent.SameAsDuplicate(transactionId))
        },
        onActionHaptic = { view ->
            HapticFeedbacks.performConfirm(view)
        }
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentNotificationsBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentNotificationsBinding = binding!!
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, selectionBackCallback)
        viewBinding.notificationsList.adapter = adapter
        ItemTouchHelper(
            InboxItemTouchCallback(
                isEnabled = {
                    val state = viewModel.uiState.value
                    state.isCompactView && !state.isSelecting
                },
                itemAt = { position -> adapter.currentList.getOrNull(position) },
                onApprove = { item ->
                    approveItem(item)
                },
                onReject = { transactionId ->
                    viewModel.onEvent(NotificationsEvent.Reject(transactionId))
                },
                onDismiss = { alertId ->
                    viewModel.onEvent(NotificationsEvent.Dismiss(alertId))
                }
            )
        ).attachToRecyclerView(viewBinding.notificationsList)
        val savedTotal: Int = savedInstanceState?.getInt(KEY_SESSION_TOTAL, 0) ?: 0
        if (savedTotal > 0 && progress == null) {
            progress = InboxProgress(total = savedTotal, filed = 0)
        }
        val cardBinding = viewBinding.reviewCard
        val triage: TriageCardView = cardBinding.reviewTriageCard
        reviewGestures = InboxReviewCardGestures(
            swipeArea = cardBinding.reviewSwipeArea,
            card = triage,
            currentTarget = { currentSwipeTarget() },
            onCommit = { commit, target ->
                if (commit == com.ftracker.mobile.feature.notifications.domain.InboxSwipeCommit.APPROVE) {
                    // A possible duplicate swiped right is still approved as a new spend.
                    val item: TransactionInboxItem? = itemFor(target.transactionId)
                    if (item != null && needsCategory() && !item.isPossibleDuplicate) {
                        reviewGestures?.snapBack { pickCategory() }
                    } else if (item != null) {
                        approveItem(item)
                    }
                } else {
                    viewModel.onEvent(NotificationsEvent.Reject(target.transactionId))
                }
            }
        )
        reviewGestures?.attach()
        triage.setOnAddMerchantClick {
            viewModel.uiState.value.currentReviewItem?.let { item -> showEditDialog(item) }
        }
        triage.setOnWhichAccountClick {
            viewModel.uiState.value.currentReviewItem?.let { item -> showWhichAccount(item) }
        }
        triage.setOnPayeeClick {
            viewModel.uiState.value.currentReviewItem?.let { item -> openPayee(item) }
        }
        triage.setOnAlertClick {
            viewModel.uiState.value.currentReviewItem?.let(::showBankMessage)
        }
        unreadableCard = InboxUnreadableCard(
            binding = viewBinding.unreadableCard,
            onNotSpend = { alertId -> viewModel.onEvent(NotificationsEvent.Dismiss(alertId)) },
            onApprove = { alertId, spans -> viewModel.onEvent(NotificationsEvent.TeachAndApprove(alertId, spans)) },
            onCopied = { showSnackbar(getString(R.string.inbox_s8_copied)) }
        )
        if (resources.configuration.fontScale >= INBOX_LARGE_FONT_SCALE) {
            applyLargeTextLayout(viewBinding)
        }
        ViewCompat.setScreenReaderFocusable(triage, true)
        ViewCompat.addAccessibilityAction(triage, getString(R.string.action_approve)) { _, _ ->
            approveCurrent()
            true
        }
        ViewCompat.addAccessibilityAction(triage, getString(R.string.inbox_discard)) { _, _ ->
            rejectCurrent()
            true
        }
        cardBinding.approveButton.setOnClickListener { button: View ->
            HapticFeedbacks.performConfirm(button)
            val item = viewModel.uiState.value.currentReviewItem
            if (item?.isPossibleDuplicate == true) {
                resolveDuplicate { transactionId -> NotificationsEvent.SameAsDuplicate(transactionId) }
            } else if (needsCategory()) {
                pickCategory()
            } else {
                approveCurrent()
            }
        }
        cardBinding.ownTransferButton.setOnClickListener { button: View ->
            HapticFeedbacks.performConfirm(button)
            if (reviewGestures?.isLocked() == true) {
                return@setOnClickListener
            }
            viewModel.uiState.value.currentReviewItem?.let { item ->
                if (OwnTransfers.isProposal(item)) showEditDialog(item, EditTransactionKind.EVERYDAY) else markOwnTransfer(item)
            }
        }
        cardBinding.discardButton.setOnClickListener { button: View ->
            HapticFeedbacks.performConfirm(button)
            if (viewModel.uiState.value.currentReviewItem?.isPossibleDuplicate == true) {
                resolveDuplicate { transactionId -> NotificationsEvent.NotDuplicate(transactionId) }
            } else {
                rejectCurrent()
            }
        }
        cardBinding.reviewNameConfirmButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            viewModel.uiState.value.currentReviewItem?.transactionId?.let { transactionId ->
                viewModel.onEvent(NotificationsEvent.ConfirmMerchant(transactionId))
            }
        }
        cardBinding.reviewNameFixButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            viewModel.uiState.value.currentReviewItem?.let(::showEditDialog)
        }
        cardBinding.editButton.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            if (reviewGestures?.isLocked() == true) {
                return@setOnClickListener
            }
            viewModel.uiState.value.currentReviewItem?.let { item -> showEditDialog(item) }
        }
        viewBinding.emptyState.setOnActionClick { emptyAction?.invoke() }
        viewBinding.enableListenerButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            showListenerTrustDialog()
        }
        viewBinding.approveSelectedButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            val state = viewModel.uiState.value
            // Transfers are filed one at a time from their own card or row, so bulk approve skips them.
            val ids: List<String> = state.visibleItems.mapNotNull { item ->
                if (item.alertId in state.selectedAlertIds && !OwnTransfers.isTransfer(item)) item.transactionId else null
            }
            viewModel.onEvent(NotificationsEvent.ApproveMany(ids))
        }
        viewBinding.discardSelectedButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            showDiscardSelectedConfirmation()
        }
        viewBinding.inboxToolbar.setNavigationOnClickListener {
            if (viewModel.uiState.value.isSelecting) {
                viewModel.onEvent(NotificationsEvent.ClearSelection)
            } else {
                showInboxOptions()
            }
        }
        viewBinding.inboxToolbar.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.action_toggle_view -> {
                    viewModel.onEvent(NotificationsEvent.ToggleCompactView)
                    true
                }
                R.id.action_toggle_filters -> {
                    showInboxFilterSheet()
                    true
                }
                R.id.action_select_all -> {
                    viewModel.onEvent(NotificationsEvent.SelectAllVisible)
                    true
                }
                else -> false
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state ->
                        render(state)
                    }
                }
                launch {
                    viewModel.effects.collect { effect ->
                        handleEffect(effect)
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle): Unit {
        super.onSaveInstanceState(outState)
        progress?.let { session: InboxProgress -> outState.putInt(KEY_SESSION_TOTAL, session.total) }
    }

    override fun onResume(): Unit {
        super.onResume()
        viewModel.onEvent(NotificationsEvent.RefreshListenerStatus)
        viewModel.onEvent(NotificationsEvent.SnapshotCategoryUsage)
    }

    override fun onDestroyView(): Unit {
        reviewGestures?.reset()
        reviewGestures = null
        // A recreated view starts unbound, so it rebinds the card.
        boundReviewTransactionId = null
        boundTriageModel = null
        unreadableCard = null
        unreadableJob = null
        if (creditLimitDialog?.isShowing == true && !creditLimitCommitted) {
            viewModel.onEvent(NotificationsEvent.CancelCreditLimit)
        }
        creditLimitDialog?.dismiss()
        creditLimitDialog = null
        creditLimitBinding = null
        binding?.inboxToast?.dismiss()
        binding = null
        super.onDestroyView()
    }

    private fun render(state: NotificationsUiState): Unit {
        val viewBinding: FragmentNotificationsBinding = binding ?: return
        viewBinding.listenerStatusText.setText(
            when {
                !state.isListenerEnabled -> R.string.listener_disabled
                state.isListenerEnabled && !state.isCaptureLikelyAlive ->
                    R.string.home_capture_paused_detail
                else -> R.string.listener_enabled
            }
        )
        val hasInboxItems: Boolean = state.items.isNotEmpty()
        viewBinding.listenerStatusText.isVisible =
            (!state.isListenerEnabled && hasInboxItems) || (state.isListenerEnabled && !state.isCaptureLikelyAlive)
        viewBinding.enableListenerButton.isVisible = !state.isListenerEnabled && hasInboxItems
        selectionBackCallback.isEnabled = state.isSelecting
        val hasVisibleItems: Boolean = state.visibleItems.isNotEmpty()
        val showReview: Boolean = !state.isCompactView && state.currentReviewItem != null
        if (progressFilter != null && state.filter != progressFilter) {
            progress = null
        }
        progressFilter = state.filter
        progress = InboxUiModels.progress(progress, state.remainingCount)
        val unreadable: TransactionInboxItem? = state.items
            .firstOrNull { item -> !item.hasParsedTransaction }
            .takeIf { !state.isCompactView && state.currentReviewItem == null }
        renderUnreadable(state, unreadable)
        renderEmpty(state, hasInboxItems, hasVisibleItems, showReview || unreadable != null)
        val showList: Boolean = state.isCompactView && hasVisibleItems
        viewBinding.reviewContainer.isVisible = showReview
        viewBinding.notificationsList.isVisible = showList
        viewBinding.parserMissHintText.isVisible = state.isCompactView && state.unmatchedCount > 0
        viewBinding.filterScroll.isVisible = (state.isCompactView && hasInboxItems) || state.filter.isActive
        viewBinding.inboxFilterHintText.isVisible = false
        viewBinding.selectionActions.isVisible = state.isSelecting
        viewBinding.selectionNote.isVisible = state.isSelecting
        renderToolbar(state)
        renderFilterChips(state)
        if (showReview) {
            renderReviewCard(state)
        } else if (state.currentReviewItem == null) {
            reviewGestures?.reset()
            boundReviewTransactionId = null
            boundTriageModel = null
        }
        adapter.setSelectionState(state.isSelecting, state.selectedAlertIds)
        adapter.setAccounts(state.accounts.associateBy { account -> account.id })
        if (state.isCompactView) {
            val labels: Map<String, String> = state.categories.associate { category -> category.id to category.label }
            adapter.setCategoryLabels(
                state.visibleItems.mapNotNull { item ->
                    labels[state.categoryIdFor(item)]?.let { label -> item.alertId to label }
                }.toMap()
            )
        }
        adapter.submitList(state.visibleItems)
        val pendingCount: Int = InboxReviewCounts.from(state.items).parsedToCheck
        (activity as? MainActivity)?.updateInboxBadge(pendingCount)
    }

    private fun renderToolbar(state: NotificationsUiState): Unit {
        val viewBinding: FragmentNotificationsBinding = binding ?: return
        val toolbar = viewBinding.inboxToolbar
        val menu = toolbar.menu
        menu.findItem(R.id.action_select_all)?.isVisible = state.isSelecting
        menu.findItem(R.id.action_toggle_view)?.let { item ->
            item.isVisible = !state.isSelecting
            item.setIcon(if (state.isCompactView) R.drawable.ic_inbox_cards else R.drawable.ic_inbox_list)
            item.setTitle(if (state.isCompactView) R.string.inbox_card_view else R.string.inbox_compact_view)
        }
        menu.findItem(R.id.action_toggle_filters)?.isVisible = state.isCompactView && !state.isSelecting
        toolbar.setNavigationIcon(if (state.isSelecting) R.drawable.ic_v3_close else R.drawable.ic_settings)
        toolbar.setNavigationContentDescription(
            if (state.isSelecting) R.string.inbox_s8_close_selection else R.string.inbox_s8_options
        )
        if (state.isSelecting) {
            val selected: List<TransactionInboxItem> =
                state.visibleItems.filter { item -> item.alertId in state.selectedAlertIds }
            toolbar.title = resources.getQuantityString(
                R.plurals.inbox_selected,
                state.selectedAlertIds.size,
                state.selectedAlertIds.size
            )
            showSubtitle(
                getString(
                    R.string.inbox_s8_selected_total,
                    HomeMoney.format(selected.sumOf { item -> item.amountMinor ?: 0L })
                ),
                actionCount = 1
            )
            val count: Int = selected.count { item -> item.transactionId != null }
            viewBinding.discardSelectedButton.text = getString(R.string.inbox_s8_discard_count, count)
            viewBinding.approveSelectedButton.text = getString(R.string.inbox_s8_approve_count, count)
        } else {
            toolbar.setTitle(R.string.notifications_title)
            val counts: InboxReviewCounts = InboxReviewCounts.from(state.items)
            val uncounted: Long = InboxUiModels.uncountedMinor(state.items)
            val countLabel: String = listOfNotNull(
                counts.parsedToCheck.takeIf { count -> count > 0 }
                    ?.let { count -> getString(R.string.inbox_s8_count_check, count) },
                counts.needsTeaching.takeIf { count -> count > 0 }
                    ?.let { count -> getString(R.string.inbox_s8_count_teach, count) }
            ).joinToString(" · ")
            val subtitle: String = when {
                state.items.isEmpty() -> getString(R.string.inbox_s8_subtitle_nothing)
                uncounted > 0L -> getString(R.string.inbox_s8_subtitle, countLabel, HomeMoney.format(uncounted))
                counts.parsedToCheck == 0 -> getString(R.string.inbox_s8_subtitle_unknown_amount, countLabel)
                else -> countLabel
            }
            showSubtitle(subtitle, actionCount = if (state.isCompactView) 2 else 1)
        }
    }

    /** The toolbar ellipsizes a long subtitle and loses the amount, so it moves below and wraps. */
    private fun showSubtitle(subtitle: String, actionCount: Int): Unit {
        val viewBinding: FragmentNotificationsBinding = binding ?: return
        val width: Int = viewBinding.inboxToolbar.width.takeIf { value -> value > 0 }
            ?: (resources.displayMetrics.widthPixels - 2 * resources.getDimensionPixelSize(R.dimen.screen_padding))
        // Centred, so the same space is lost on both sides.
        val reserved: Int = 2 * actionCount * resources.getDimensionPixelSize(R.dimen.min_touch_target)
        val fits: Boolean = viewBinding.inboxSubtitle.paint.measureText(subtitle) <= width - reserved
        viewBinding.inboxToolbar.subtitle = subtitle.takeIf { fits }
        viewBinding.inboxSubtitle.text = subtitle
        viewBinding.inboxSubtitle.isVisible = !fits
    }

    private fun renderReviewCard(state: NotificationsUiState): Unit {
        val viewBinding: FragmentNotificationsBinding = binding ?: return
        val item: TransactionInboxItem = state.currentReviewItem ?: return
        if (boundReviewTransactionId != item.transactionId) {
            reviewGestures?.reset()
            boundTriageModel = null
            boundReviewTransactionId = item.transactionId
            // Next card starts at its hero, not where the previous card was scrolled to.
            viewBinding.reviewCard.reviewCardScroll.scrollTo(0, 0)
            viewBinding.reviewCard.categoryChipScroll.scrollTo(0, 0)
        }
        bindReviewContent(item, state)
    }

    private fun renderUnreadable(state: NotificationsUiState, item: TransactionInboxItem?): Unit {
        val viewBinding: FragmentNotificationsBinding = binding ?: return
        viewBinding.unreadableCard.root.isVisible = item != null
        unreadableJob?.cancel()
        if (item == null) {
            return
        }
        val account = state.accounts.firstOrNull { row -> row.id == item.accountId }
        val date: String = Instant.ofEpochMilli(item.occurredAtEpochMs)
            .atZone(StatementLineMatcher.IST)
            .format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
        val count: Int = InboxReviewCounts.from(state.items).needsTeaching
        unreadableJob = viewLifecycleOwner.lifecycleScope.launch {
            unreadableCard?.bind(
                item = item,
                alert = viewModel.unreadableAlert(item.alertId),
                account = account,
                dateLabel = date,
                positionLabel = getString(R.string.inbox_s8_cards_left, count)
            )
        }
    }

    private fun showBankMessage(item: TransactionInboxItem): Unit {
        InboxBankMessageSheet.show(requireContext(), item, formatTime(item)) {
            if (item.hasParsedTransaction) {
                showEditDialog(item)
            } else {
                openTeach(item.alertId)
            }
        }
    }

    private fun openTeach(alertId: String): Unit {
        findNavController().navigate(
            R.id.teachParserFragment,
            android.os.Bundle().apply { putString(TeachParserFragment.ARG_ALERT_ID, alertId) }
        )
    }

    /** At large text the whole card scrolls, chips wrap and the actions stack with Approve first. */
    private fun applyLargeTextLayout(viewBinding: FragmentNotificationsBinding): Unit {
        val card = viewBinding.reviewCard
        val content: ViewGroup = card.reviewCardScroll.getChildAt(0) as ViewGroup
        (card.reviewSwipeHint.parent as ViewGroup).removeView(card.reviewSwipeHint)
        (card.reviewTray.parent as ViewGroup).removeView(card.reviewTray)
        content.addView(card.reviewTray)
        card.categoryChipScroll.removeView(card.categoryChips)
        card.reviewTray.addView(
            card.categoryChips,
            card.reviewTray.indexOfChild(card.categoryChipScroll),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        card.categoryChips.isSingleLine = false
        card.actionRow.orientation = LinearLayout.VERTICAL
        card.actionRow.removeAllViews()
        listOf(card.approveButton, card.editButton, card.discardButton).forEachIndexed { index, button: View ->
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.topMargin = if (index == 0) 0 else resources.getDimensionPixelSize(R.dimen.space_8)
            card.actionRow.addView(button, params)
        }
        unreadableCard?.stackActions()
    }

    private fun currentSwipeTarget(): InboxSwipeTarget? {
        val state: NotificationsUiState = viewModel.uiState.value
        val item: TransactionInboxItem = state.currentReviewItem ?: return null
        val transactionId: String = item.transactionId ?: return null
        return InboxSwipeTarget(transactionId, state.categoryIdFor(item))
    }

    private fun needsCategory(): Boolean {
        val state: NotificationsUiState = viewModel.uiState.value
        val item: TransactionInboxItem = state.currentReviewItem ?: return false
        return item.type == TransactionType.DEBIT && !OwnTransfers.isTransfer(item) && state.categoryIdFor(item) == null
    }

    private fun itemFor(transactionId: String): TransactionInboxItem? =
        viewModel.uiState.value.items.firstOrNull { item -> item.transactionId == transactionId }

    /** Transfers (including proposed ones) file as TRANSFER through the edit path, so they never count as spend. */
    private fun approveItem(item: TransactionInboxItem): Unit {
        val transactionId: String = item.transactionId ?: return
        val categoryId: String? = viewModel.uiState.value.categoryIdFor(item)
        if (OwnTransfers.isTransfer(item)) {
            OwnTransfers.transferUpdate(item, categoryId)?.let { update ->
                viewModel.onEvent(NotificationsEvent.EditAndApprove(update))
            }
        } else {
            viewModel.onEvent(NotificationsEvent.Approve(transactionId, categoryId))
        }
    }

    private fun markOwnTransfer(item: TransactionInboxItem): Unit {
        if (reviewGestures?.isLocked() == true) {
            return
        }
        val update = OwnTransfers.transferUpdate(item, viewModel.uiState.value.categoryIdFor(item)) ?: return
        viewModel.onEvent(NotificationsEvent.EditAndApprove(update))
    }

    private fun pickCategory(): Unit {
        CategorySheets.showCategoryCreateDialog(this, viewModel.uiState.value, viewModel::onEvent)
    }

    private fun approveCurrent(): Unit {
        if (reviewGestures?.isLocked() == true) {
            return
        }
        val item: TransactionInboxItem = viewModel.uiState.value.currentReviewItem ?: return
        if (needsCategory() && !item.isPossibleDuplicate) {
            pickCategory()
            return
        }
        approveItem(item)
    }

    private fun resolveDuplicate(event: (String) -> NotificationsEvent): Unit {
        if (reviewGestures?.isLocked() == true) {
            return
        }
        currentSwipeTarget()?.let { target -> viewModel.onEvent(event(target.transactionId)) }
    }

    private fun rejectCurrent(): Unit {
        if (reviewGestures?.isLocked() == true) {
            return
        }
        val target: InboxSwipeTarget = currentSwipeTarget() ?: return
        viewModel.onEvent(NotificationsEvent.Reject(target.transactionId))
    }

    private fun bindReviewContent(item: TransactionInboxItem, state: NotificationsUiState): Unit {
        val card = binding?.reviewCard ?: return
        val isTransfer: Boolean = OwnTransfers.isTransfer(item)
        val transferTitle: String? = if (isTransfer) {
            OwnTransfers.title(
                requireContext(),
                item.accountDisplayName,
                state.accounts.firstOrNull { account -> account.id == item.transferCounterpartyAccountId }?.displayName
            )
        } else {
            null
        }
        val model: TriageCardModel = InboxUiModels.triage(item, formatTime(item), inboxText, transferTitle)
        val triage: TriageCardView = card.reviewTriageCard
        triage.setAccountPromptVisible(
            item.accountId == null &&
                item.instrumentType == "CARD" &&
                !item.instrumentLastDigits.isNullOrBlank()
        )
        if (model != boundTriageModel) {
            triage.bind(model)
            boundTriageModel = model
        }
        triage.setCardArt(
            state.accounts.firstOrNull { account -> account.id == item.accountId }
                ?.let { account -> inboxCardArt(account, account.id) }
        )
        val merchant: String = if (model.isMerchantUnknown) {
            getString(R.string.component_unknown_merchant)
        } else {
            model.merchant
        }
        triage.contentDescription = listOfNotNull(
            triage.findViewById<View>(R.id.triageAmount)?.contentDescription?.toString(),
            merchant,
            model.accountLabel,
            model.timeLabel,
            model.meta,
            model.confidenceChip,
            model.identifier,
            model.whyLine,
            if (item.isPossibleDuplicate) getString(R.string.inbox_s8_you_may_have) else null,
            model.creditPillText,
            getString(R.string.inbox_swipe_directions)
        ).joinToString(", ")
        val position: String = getString(R.string.inbox_s8_cards_left, state.remainingCount)
        triage.setPosition(position)
        triage.contentDescription = "${triage.contentDescription}, $position"
        card.reviewStack1.isVisible = state.remainingCount >= 2
        card.reviewStack2.isVisible = state.remainingCount >= 3
        val categoryId: String? = state.categoryIdFor(item)
        val categoryLabel: String? = state.categories.firstOrNull { category -> category.id == categoryId }?.label
        val isDuplicate: Boolean = item.isPossibleDuplicate
        card.discardButton.setText(if (isDuplicate) R.string.inbox_s8_two_spends else R.string.inbox_discard)
        card.approveButton.text = if (isDuplicate) {
            getString(R.string.inbox_s8_same_spend)
        } else {
            InboxUiModels.approveButtonText(
                categoryLabel = categoryLabel,
                needsCategory = needsCategory() && categoryLabel == null,
                text = inboxText
            )
        }
        val isProposal: Boolean = OwnTransfers.isProposal(item)
        card.categoryChipScroll.isVisible = !isDuplicate && !isTransfer
        card.categoryChips.isVisible = !isDuplicate && !isTransfer
        if (!isDuplicate && !isTransfer) {
            bindCategoryChips(item, state)
        }
        card.ownTransferButton.isVisible = !isDuplicate && item.hasParsedTransaction &&
            (isProposal || (item.type == TransactionType.DEBIT && !isTransfer))
        card.ownTransferButton.setText(if (isProposal) R.string.transfer_not_a_transfer else R.string.transfer_own_title)
        bindDuplicate(item, state)
        val isCompactReview: Boolean = resources.getBoolean(R.bool.inbox_review_compact)
        card.reviewSwipeHint.isVisible = !isCompactReview
        card.trayTitle.isVisible = !isDuplicate && !isCompactReview && !isTransfer
        card.reviewTriageCard.isCompact = isCompactReview || model.confidenceChip != null
        card.reviewTriageCard.setRevealCategory(categoryLabel)
        val streak = InboxUiModels.categoryStreak(item, categoryId, state)
        card.reviewCategoryStreak.isVisible =
            !isCompactReview && !item.isPossibleDuplicate && !isTransfer && streak > 1 && categoryLabel != null
        if (card.reviewCategoryStreak.isVisible) {
            card.reviewCategoryStreak.text = resources.getQuantityString(
                R.plurals.inbox_s8_category_streak,
                streak,
                categoryLabel,
                merchant,
                streak
            )
        }
        val needsNameConfirmation = InboxUiModels.needsNameConfirmation(item, state)
        card.reviewNotSure.isVisible = !isCompactReview && !item.isPossibleDuplicate && needsNameConfirmation
        triage.setNameUnsure(needsNameConfirmation && !model.isMerchantUnknown && !item.isPossibleDuplicate)
        val merchantGuess = item.merchantName?.takeIf(String::isNotBlank)
        if (merchantGuess != null) {
            card.reviewNameGuess.text = getString(
                R.string.inbox_s8_name_guess,
                merchantGuess,
                NumberFormat.getPercentInstance().format(item.confidence ?: 0.0)
            )
            card.reviewNameConfirmButton.isVisible = true
            card.reviewNameConfirmButton.text = getString(R.string.inbox_s8_name_yes, merchantGuess)
        } else {
            card.reviewNameGuess.setText(R.string.inbox_s8_name_unknown)
            card.reviewNameConfirmButton.isVisible = false
        }
        val nowEpochMs: Long = System.currentTimeMillis()
        val preview = if (item.isPossibleDuplicate || isTransfer) null else InboxUiModels.approvalPreview(
            item = item,
            categoryId = categoryId,
            state = state,
            nowEpochMs = nowEpochMs
        )
        card.approvalPreviewCard.isVisible = !isCompactReview && preview != null
        card.approvalCompactText.isVisible = isCompactReview && preview != null
        if (preview != null) {
            val month = preview.month.format(
                java.time.format.DateTimeFormatter.ofPattern("MMMM", java.util.Locale.getDefault())
            )
            val after: String = HomeMoney.format(preview.monthSpendAfterMinor)
            card.approvalCompactText.text = getString(R.string.inbox_s8_month_compact, month, after)
            card.approvalMonthLabel.text = getString(R.string.inbox_s8_month_will_be, month)
            card.approvalMonthAmount.text = after
            val delta: Long? = InboxUiModels.monthSpendDeltaMinor(item, preview, state, nowEpochMs)
            card.approvalMonthDelta.isVisible = delta != null
            val refundsMinor: Long = InboxUiModels.refundsInMonthMinor(preview.month, state)
            card.approvalRefundNote.isVisible = refundsMinor > 0L
            if (refundsMinor > 0L) {
                card.approvalRefundNote.text = getString(R.string.inbox_s8_month_refunds_note, HomeMoney.format(refundsMinor))
            }
            if (delta != null) {
                card.approvalMonthDelta.text = when {
                    delta > 0L -> getString(
                        R.string.inbox_s8_month_more,
                        HomeMoney.format(delta)
                    )
                    delta < 0L -> getString(
                        R.string.inbox_s8_month_less,
                        HomeMoney.format(-delta)
                    )
                    else -> getString(R.string.inbox_s8_month_same)
                }
            }
            val budget = preview.budgetMinor
            card.approvalBudgetGroup.isVisible = budget != null && categoryLabel != null
            if (budget != null && categoryLabel != null) {
                card.approvalBudgetLabel.text = getString(R.string.inbox_s8_preview_budget_label, categoryLabel)
                card.approvalBudgetAmount.text = getString(
                    R.string.inbox_s8_preview_budget_amount,
                    HomeMoney.format(preview.categorySpentAfterMinor),
                    HomeMoney.format(budget)
                )
                val spentBefore: Long = (preview.categorySpentAfterMinor - (delta ?: 0L)).coerceAtLeast(0L)
                card.approvalBudgetProgress.progress = budgetShare(spentBefore, budget)
                card.approvalBudgetProgress.secondaryProgress = budgetShare(preview.categorySpentAfterMinor, budget)
            }
        }
    }

    private fun budgetShare(spentMinor: Long, budgetMinor: Long): Int {
        if (budgetMinor <= 0L) {
            return 0
        }
        return spentMinor.toBigDecimal()
            .multiply(BigDecimal("1000"))
            .divide(budgetMinor.toBigDecimal(), 0, RoundingMode.DOWN)
            .toInt()
            .coerceIn(0, 1000)
    }

    private fun bindDuplicate(item: TransactionInboxItem, state: NotificationsUiState): Unit {
        val card = binding?.reviewCard ?: return
        card.reviewDuplicate.isVisible = item.isPossibleDuplicate
        if (!item.isPossibleDuplicate) {
            return
        }
        card.reviewDuplicateTitle.setText(
            if (item.isDuplicateOfReviewed) R.string.inbox_s8_dup_in_spends else R.string.inbox_s8_dup_in_inbox
        )
        card.reviewDuplicateMerchant.text = item.duplicateOfMerchant?.takeIf(String::isNotBlank)
            ?: getString(R.string.inbox_s8_dup_unknown)
        val twinAmount: Long? = item.duplicateOfAmountMinor
        card.reviewDuplicateAmount.isVisible = twinAmount != null
        if (twinAmount != null) {
            card.reviewDuplicateAmount.text = HomeMoney.format(twinAmount, item.currencyCode ?: "INR")
        }
        val twinTime: Long? = item.duplicateOfOccurredAtEpochMs
        card.reviewDuplicateTime.isVisible = twinTime != null
        if (twinTime != null) {
            card.reviewDuplicateTime.text = InboxUiModels.timeLabel(twinTime, System.currentTimeMillis(), inboxText)
        }
        val twinId: String? = state.transactions.firstOrNull { row -> row.id == item.transactionId }
            ?.possibleDuplicateOfId
        val twinAccountId: String? = state.transactions.firstOrNull { row -> row.id == twinId }?.accountId
        val facts: List<String> = listOfNotNull(
            getString(R.string.inbox_s8_dup_same_amount).takeIf { twinAmount == item.amountMinor },
            getString(R.string.inbox_s8_dup_same_account).takeIf {
                item.accountId != null && item.accountId == twinAccountId
            },
            InboxUiModels.minutesFromTwin(item)?.let { minutes ->
                getString(R.string.inbox_s8_dup_minutes_apart, minutes)
            }
        )
        card.reviewDuplicateFacts.isVisible = facts.isNotEmpty()
        card.reviewDuplicateFacts.text = facts.joinToString(" · ")
    }

    private fun formatTime(item: TransactionInboxItem): String {
        return if (item.isTimeUnknown) {
            getString(
                R.string.inbox_time_unknown,
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.occurredAtEpochMs))
            )
        } else {
            InboxUiModels.timeLabel(item.occurredAtEpochMs, System.currentTimeMillis(), inboxText)
        }
    }

    /** Chips for the top ranked categories plus More. Updated in place so TalkBack focus survives a tap. */
    private fun bindCategoryChips(item: TransactionInboxItem, state: NotificationsUiState): Unit {
        val group = binding?.reviewCard?.categoryChips ?: return
        val keys: List<CategoryKeyModel> = InboxUiModels.categoryKeys(
            item,
            state,
            slots = resources.getInteger(R.integer.inbox_category_chips)
        )
        val ids: List<String?> = keys.map { key -> key.categoryId } + listOf(null)
        if ((0 until group.childCount).map { index -> group.getChildAt(index).tag as String? } != ids) {
            group.removeAllViews()
            for (id in ids) {
                val chip: Chip = layoutInflater.inflate(R.layout.view_inbox_category_chip, group, false) as Chip
                chip.tag = id
                group.addView(chip)
            }
        }
        keys.forEachIndexed { index, key -> bindCategoryChip(group.getChildAt(index) as Chip, key) }
        val more: Chip = group.getChildAt(keys.size) as Chip
        more.id = R.id.inbox_add_category_chip
        more.setText(R.string.inbox_s8_more)
        more.contentDescription = getString(R.string.inbox_s8_more_a11y)
        styleCategoryChip(more, isFilled = false)
        more.setOnClickListener {
            HapticFeedbacks.performClick(more)
            CategorySheets.showCategoryCreateDialog(this, viewModel.uiState.value, viewModel::onEvent)
        }
    }

    private fun bindCategoryChip(chip: Chip, key: CategoryKeyModel): Unit {
        chip.text = key.emoji?.let { emoji -> "$emoji ${key.label}" } ?: key.label
        if (key.emoji == null) {
            chip.setChipIconResource(CategoryVisuals.forId(key.categoryId).iconRes)
        } else {
            chip.chipIcon = null
        }
        chip.isChipIconVisible = key.emoji == null
        chip.contentDescription = when (key.state) {
            CategoryKeyState.SELECTED -> getString(R.string.inbox_s8_category_selected, key.label)
            CategoryKeyState.SUGGESTED -> getString(R.string.inbox_s8_category_likely, key.label)
            else -> key.label
        }
        styleCategoryChip(chip, isFilled = key.state != CategoryKeyState.DEFAULT)
        chip.setOnClickListener {
            HapticFeedbacks.performClick(chip)
            val transactionId: String? = viewModel.uiState.value.currentReviewItem?.transactionId
            if (transactionId != null) {
                val next: String? = if (key.state == CategoryKeyState.SELECTED) null else key.categoryId
                viewModel.onEvent(NotificationsEvent.SelectCategory(transactionId, next))
            }
        }
        chip.setOnLongClickListener {
            viewModel.uiState.value.categories.firstOrNull { category -> category.id == key.categoryId }
                ?.let { category ->
                    CategorySheets.showCategoryDialog(
                        fragment = this,
                        category = category,
                        prefill = category.label,
                        onEvent = viewModel::onEvent
                    )
                }
            true
        }
    }

    private fun styleCategoryChip(chip: Chip, isFilled: Boolean): Unit {
        val background: Int = requireContext().getColor(
            if (isFilled) R.color.c_accent_default else R.color.c_accent_subtle
        )
        val content: Int = requireContext().getColor(
            if (isFilled) R.color.c_text_on_accent else R.color.c_text_primary
        )
        chip.chipBackgroundColor = ColorStateList.valueOf(background)
        chip.setTextColor(content)
        chip.chipIconTint = ColorStateList.valueOf(content)
    }

    /** This month's running total on paper, with the same numbers in words for TalkBack. */
    private fun bindEmptyMonth(state: NotificationsUiState, month: String): Long {
        val card = binding?.emptyMonthCard ?: return 0L
        val today: LocalDate = LocalDate.now(StatementLineMatcher.IST)
        val period = SpendPeriod.CalendarMonth(today.year, today.monthValue)
        val totals: List<Long> = HomeDigest.runningSpend(
            state.transactions,
            state.accounts,
            SpendScope.Combined,
            period,
            today
        )
        val spentMinor: Long = totals.lastOrNull() ?: 0L
        val days: Int = period.dayCount
        val budgetMinor: Long? = state.categoryBudgets.sumOf { row -> row.amountMinor }.takeIf { value -> value > 0L }
        card.root.isVisible = true
        card.emptyMonthName.text = month
        card.emptyMonthDays.text = getString(R.string.home_deck_day_count, totals.size, days)
        card.emptyMonthChart.submit(
            runningTotals = totals,
            periodDays = days,
            capMinor = budgetMinor,
            capLabel = budgetMinor?.let { amount ->
                getString(R.string.home_deck_budget, HomeMoney.format(amount))
            }.orEmpty()
        )
        val takeaway: String = getString(
            R.string.home_chart_summary,
            month,
            HomeMoney.format(spentMinor),
            totals.size,
            days
        )
        val budgetTakeaway: String? = budgetMinor?.let { amount ->
            getString(
                if (spentMinor > amount) R.string.home_chart_over_budget else R.string.home_chart_under_budget,
                HomeMoney.format(kotlin.math.abs(spentMinor - amount)),
                HomeMoney.format(amount)
            )
        }
        card.root.contentDescription = listOfNotNull(takeaway, budgetTakeaway).joinToString(" ")
        return spentMinor
    }

    private fun renderEmpty(
        state: NotificationsUiState,
        hasInboxItems: Boolean,
        hasVisibleItems: Boolean,
        showReview: Boolean
    ): Unit {
        val viewBinding: FragmentNotificationsBinding = binding ?: return
        val showFilterEmpty: Boolean = hasInboxItems && !hasVisibleItems && state.isCompactView
        val showCardEmpty: Boolean = !state.isCompactView && hasInboxItems && !showReview
        val showGlobalEmpty: Boolean = !hasInboxItems
        viewBinding.emptyState.isVisible = showGlobalEmpty || showFilterEmpty || showCardEmpty
        viewBinding.inboxEmptyScroll.isVisible = viewBinding.emptyState.isVisible
        viewBinding.emptyAutoFilePrompt.isVisible = false
        viewBinding.emptyMonthCard.root.isVisible = false
        emptyAction = null
        if (!viewBinding.emptyState.isVisible) {
            return
        }
        val month: String = java.time.format.DateTimeFormatter.ofPattern("MMMM", java.util.Locale.getDefault())
            .format(LocalDate.now(StatementLineMatcher.IST))
        val model: EmptyStateModel = when {
            showGlobalEmpty && !state.isListenerEnabled -> {
                emptyAction = { showListenerTrustDialog() }
                EmptyStateModel(
                    kind = EmptyStateKind.CAPTURE_OFF,
                    title = getString(R.string.notifications_empty_capture_off_title),
                    body = getString(R.string.notifications_empty_capture_off_body),
                    actionLabel = getString(R.string.home_enable_capture)
                )
            }
            showFilterEmpty -> {
                emptyAction = { viewModel.onEvent(NotificationsEvent.ClearFilters) }
                EmptyStateModel(
                    kind = EmptyStateKind.NO_RESULTS,
                    title = getString(
                        if (state.filter.parseStatus == InboxParseStatus.UNREAD) {
                            R.string.inbox_s8_empty_unread_title
                        } else {
                            R.string.inbox_s8_empty_filter_title
                        }
                    ),
                    body = getString(
                        if (state.filter.parseStatus == InboxParseStatus.UNREAD) {
                            R.string.inbox_s8_empty_unread_body
                        } else {
                            R.string.inbox_s8_empty_filter_body
                        }
                    ),
                    actionLabel = getString(R.string.inbox_filter_clear)
                )
            }
            showCardEmpty -> {
                emptyAction = { viewModel.onEvent(NotificationsEvent.ToggleCompactView) }
                EmptyStateModel(
                    kind = EmptyStateKind.INBOX_ZERO,
                    title = getString(R.string.inbox_review_empty_title),
                    body = getString(R.string.inbox_review_empty_body),
                    actionLabel = getString(R.string.inbox_open_compact)
                )
            }
            else -> {
                val total: Int = progress?.total ?: 0
                emptyAction = {
                    (activity as? MainActivity)?.bottomNavigation?.selectedItemId = R.id.homeFragment
                }
                val body: String = if (total > 0) {
                    resources.getQuantityString(R.plurals.inbox_zero_sorted, total, total)
                } else {
                    getString(R.string.inbox_s8_empty_body)
                }
                val monthTotal: Long = bindEmptyMonth(state, month)
                EmptyStateModel(
                    kind = EmptyStateKind.INBOX_ZERO,
                    title = getString(R.string.inbox_s8_all_caught_up),
                    body = "$body " + getString(
                        R.string.inbox_s8_empty_month_total,
                        month,
                        HomeMoney.format(monthTotal)
                    ),
                    actionLabel = getString(R.string.inbox_zero_see_month, month),
                    showIcon = false
                )
            }
        }
        viewBinding.emptyState.bind(model)
        if (showGlobalEmpty && !autoFilePromptDismissed) {
            val isAutoFileEnabled = AutoFilePreferences(requireContext()).isFamiliarAutoFileEnabled()
            val familiar = state.transactions
                .asSequence()
                .filter { row ->
                    row.isReviewed &&
                        row.deletedAtEpochMs == null &&
                        row.type == TransactionType.DEBIT.name &&
                        row.categoryId != null
                }
                .mapNotNull { row ->
                    row.merchantName?.takeIf(String::isNotBlank)?.let { merchant -> merchant to row.categoryId }
                }
                .groupBy { (merchant, categoryId) -> "${merchant.trim().lowercase()}:$categoryId" }
                .values
                .maxByOrNull { rows -> rows.size }
                ?.takeIf { rows -> rows.size >= 2 }
            if (!isAutoFileEnabled && familiar != null) {
                val merchant = familiar.first().first
                val category = state.categories.firstOrNull { row -> row.id == familiar.first().second }?.label
                    ?: getString(R.string.home_kind_spend)
                viewBinding.emptyAutoFileBody.text = getString(
                    R.string.inbox_s8_auto_file_prompt_body,
                    merchant,
                    category,
                    familiar.size
                )
                viewBinding.emptyAutoFilePrompt.isVisible = true
                viewBinding.emptyAutoFileNotNow.setOnClickListener {
                    autoFilePromptDismissed = true
                    renderEmpty(state, hasInboxItems, hasVisibleItems, showReview)
                }
                viewBinding.emptyAutoFileEnable.setOnClickListener {
                    AutoFilePreferences(requireContext()).setFamiliarAutoFileEnabled(true)
                    autoFilePromptDismissed = true
                    viewBinding.emptyAutoFilePrompt.isVisible = false
                }
            }
        }
    }

    private fun renderFilterChips(state: NotificationsUiState): Unit {
        val group = binding?.inboxFilterChipGroup ?: return
        group.removeAllViews()
        for (status in QUICK_FILTERS) {
            val labelRes = when (status) {
                InboxParseStatus.ALL -> R.string.inbox_s8_filter_all
                InboxParseStatus.READY -> R.string.inbox_s8_filter_ready
                InboxParseStatus.NOT_SURE -> R.string.inbox_s8_filter_not_sure
                InboxParseStatus.UNREAD -> R.string.inbox_s8_filter_unread
                else -> continue
            }
            addFilterChip(
                group,
                getString(labelRes, countForQuickFilter(state.items, status)),
                state.filter.parseStatus == status
            ) {
                viewModel.onEvent(NotificationsEvent.SetParseStatus(status))
            }
        }
    }

    private fun countForQuickFilter(items: List<TransactionInboxItem>, status: InboxParseStatus): Int =
        InboxFilteredItems.apply(
            items = items,
            filter = viewModel.uiState.value.filter.copy(parseStatus = status),
            nowEpochMs = System.currentTimeMillis(),
            zone = StatementLineMatcher.IST
        ).size

    private fun showInboxFilterSheet(): Unit {
        val sheet: BottomSheetDialog = BottomSheetDialog(
            requireContext(),
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        val sheetBinding: DialogInboxFiltersBinding = DialogInboxFiltersBinding.inflate(layoutInflater)
        sheet.setContentView(sheetBinding.root)
        fun refreshSheet(): Unit {
            bindFilterSheet(
                sheetBinding = sheetBinding,
                state = viewModel.uiState.value,
                onCustomDate = { showDateRangePicker { refreshSheet() } },
                onChanged = { refreshSheet() }
            )
        }
        refreshSheet()
        sheetBinding.filterCloseButton.setOnClickListener { sheet.dismiss() }
        sheet.show()
    }

    private fun bindFilterSheet(
        sheetBinding: DialogInboxFiltersBinding,
        state: NotificationsUiState,
        onCustomDate: () -> Unit,
        onChanged: () -> Unit
    ): Unit {
        val parseGroup = sheetBinding.filterParseChipGroup
        parseGroup.removeAllViews()
        addFilterChip(parseGroup, getString(R.string.inbox_s8_filter_parse_all), state.filter.parseStatus == InboxParseStatus.ALL) {
            viewModel.onEvent(NotificationsEvent.SetParseStatus(InboxParseStatus.ALL))
            onChanged()
        }
        addFilterChip(parseGroup, getString(R.string.inbox_s8_filter_parse_ready), state.filter.parseStatus == InboxParseStatus.READY) {
            viewModel.onEvent(NotificationsEvent.SetParseStatus(InboxParseStatus.READY))
            onChanged()
        }
        addFilterChip(parseGroup, getString(R.string.inbox_s8_filter_parse_not_sure), state.filter.parseStatus == InboxParseStatus.NOT_SURE) {
            viewModel.onEvent(NotificationsEvent.SetParseStatus(InboxParseStatus.NOT_SURE))
            onChanged()
        }
        addFilterChip(parseGroup, getString(R.string.inbox_s8_filter_parse_unread), state.filter.parseStatus == InboxParseStatus.UNREAD) {
            viewModel.onEvent(NotificationsEvent.SetParseStatus(InboxParseStatus.UNREAD))
            onChanged()
        }
        addFilterChip(parseGroup, getString(R.string.inbox_filter_supported), state.filter.parseStatus == InboxParseStatus.SUPPORTED) {
            viewModel.onEvent(NotificationsEvent.SetParseStatus(InboxParseStatus.SUPPORTED))
            onChanged()
        }
        addFilterChip(parseGroup, getString(R.string.inbox_filter_unsupported), state.filter.parseStatus == InboxParseStatus.UNSUPPORTED) {
            viewModel.onEvent(NotificationsEvent.SetParseStatus(InboxParseStatus.UNSUPPORTED))
            onChanged()
        }
        val dateGroup = sheetBinding.filterDateChipGroup
        dateGroup.removeAllViews()
        addFilterChip(dateGroup, getString(R.string.inbox_filter_any_time), state.filter.date == InboxDateFilter.AnyTime) {
            viewModel.onEvent(NotificationsEvent.SetDateFilter(InboxDateFilter.AnyTime))
            onChanged()
        }
        addFilterChip(dateGroup, getString(R.string.inbox_filter_today), state.filter.date == InboxDateFilter.Today) {
            viewModel.onEvent(NotificationsEvent.SetDateFilter(InboxDateFilter.Today))
            onChanged()
        }
        addFilterChip(dateGroup, getString(R.string.inbox_filter_7d), state.filter.date == InboxDateFilter.Last7Days) {
            viewModel.onEvent(NotificationsEvent.SetDateFilter(InboxDateFilter.Last7Days))
            onChanged()
        }
        addFilterChip(dateGroup, getString(R.string.inbox_filter_month), state.filter.date == InboxDateFilter.ThisMonth) {
            viewModel.onEvent(NotificationsEvent.SetDateFilter(InboxDateFilter.ThisMonth))
            onChanged()
        }
        val isCustom: Boolean = state.filter.date is InboxDateFilter.Custom
        addFilterChip(dateGroup, getString(R.string.inbox_s8_filter_pick_dates), isCustom) {
            onCustomDate()
        }
        val accountGroup = sheetBinding.filterAccountChipGroup
        accountGroup.removeAllViews()
        addFilterChip(accountGroup, getString(R.string.inbox_s8_filter_any_account), state.filter.accountId == null) {
            viewModel.onEvent(NotificationsEvent.SetAccountFilter(null))
            onChanged()
        }
        val unknownSelected: Boolean = state.filter.accountId == ""
        addFilterChip(accountGroup, getString(R.string.inbox_filter_unknown_account), unknownSelected) {
            val next: String? = if (unknownSelected) null else ""
            viewModel.onEvent(NotificationsEvent.SetAccountFilter(next))
            onChanged()
        }
        val seenAccounts: MutableSet<String> = mutableSetOf()
        for (item in state.items) {
            val accountId: String = item.accountId ?: continue
            if (!seenAccounts.add(accountId)) {
                continue
            }
            val label: String = item.accountDisplayName
                ?: item.instrumentLastDigits?.let { digits -> getString(R.string.accounts_digits_masked, digits) }
                ?: accountId
            val selected: Boolean = state.filter.accountId == accountId
            addFilterChip(accountGroup, label, selected) {
                val next: String? = if (selected) null else accountId
                viewModel.onEvent(NotificationsEvent.SetAccountFilter(next))
                onChanged()
            }
        }
        sheetBinding.filterClearButton.isVisible = state.filter.isActive
        sheetBinding.filterClearButton.setOnClickListener {
            viewModel.onEvent(NotificationsEvent.ClearFilters)
            onChanged()
        }
        sheetBinding.filterCloseButton.text = getString(
            R.string.inbox_s8_filter_apply,
            InboxFilteredItems.apply(
                items = state.items,
                filter = state.filter,
                nowEpochMs = System.currentTimeMillis(),
                zone = StatementLineMatcher.IST
            ).size
        )
    }

    private fun addFilterChip(
        group: com.google.android.material.chip.ChipGroup,
        label: String,
        checked: Boolean,
        onClick: () -> Unit
    ): Unit {
        val chip: Chip = inflateFilterChip(group)
        chip.text = label
        chip.isCheckable = true
        chip.isChecked = checked
        chip.setOnClickListener { onClick() }
        group.addView(chip)
    }

    private fun inflateFilterChip(group: com.google.android.material.chip.ChipGroup): Chip {
        return layoutInflater.inflate(R.layout.view_filter_chip, group, false) as Chip
    }

    private fun showDateRangePicker(onPicked: (() -> Unit)? = null): Unit {
        val picker: MaterialDatePicker<androidx.core.util.Pair<Long, Long>> =
            MaterialDatePicker.Builder.dateRangePicker()
                .setTitleText(R.string.inbox_filter_custom)
                .build()
        picker.addOnPositiveButtonClickListener { selection ->
            val start: Long = selection.first ?: return@addOnPositiveButtonClickListener
            val endInclusive: Long = selection.second ?: start
            viewModel.onEvent(
                NotificationsEvent.SetDateFilter(
                    InboxDateFilter.Custom(
                        startInclusiveEpochMs = start,
                        endExclusiveEpochMs = endInclusive + TimeUnit.DAYS.toMillis(1)
                    )
                )
            )
            onPicked?.invoke()
        }
        picker.show(parentFragmentManager, "inbox_dates")
    }

    private fun handleEffect(effect: NotificationsEffect): Unit {
        when (effect) {
            is NotificationsEffect.OpenIntent -> startActivity(effect.intent)
            is NotificationsEffect.PromptCreditLimit -> showCreditLimitDialog(effect)
            is NotificationsEffect.CreditLimitSaved -> {
                creditLimitCommitted = true
                creditLimitDialog?.dismiss()
                creditLimitDialog = null
                creditLimitBinding = null
            }
            is NotificationsEffect.CreditLimitFailed -> showCreditLimitFailure(effect.messageResId)
            is NotificationsEffect.ShowMessage -> {
                unreadableCard?.refresh()
                showSnackbar(getString(effect.messageResId))
            }
            is NotificationsEffect.ShowQuantityMessage -> showSnackbar(
                resources.getQuantityString(effect.messageResId, effect.quantity, effect.quantity)
            )
            is NotificationsEffect.ShowImportCsvResult -> showSnackbar(
                getString(R.string.import_csv_success, effect.inserted, effect.skipped)
            )
            is NotificationsEffect.OfferUndo -> showUndoToast(effect)
            is NotificationsEffect.OfferApplyToSimilar -> showInboxToast(
                ToastModel(
                    ToastType.SUCCESS,
                    getString(R.string.counterparty_apply_similar, effect.count),
                    getString(R.string.action_apply)
                )
            ) {
                viewModel.onEvent(
                    NotificationsEvent.ApplyToSimilar(effect.counterpartyId)
                )
            }
        }
    }

    private fun showCreditLimitDialog(effect: NotificationsEffect.PromptCreditLimit): Unit {
        val gestures: InboxReviewCardGestures? = reviewGestures
        if (gestures == null) {
            presentCreditLimitDialog(effect)
            return
        }
        gestures.snapBack { presentCreditLimitDialog(effect) }
    }

    private fun presentCreditLimitDialog(effect: NotificationsEffect.PromptCreditLimit): Unit {
        if (creditLimitDialog?.isShowing == true) {
            return
        }
        creditLimitCommitted = false
        val dialogBinding: DialogCreditLimitBinding = DialogCreditLimitBinding.inflate(layoutInflater)
        creditLimitBinding = dialogBinding
        dialogBinding.creditLimitBody.text = getString(R.string.inbox_credit_limit_body, effect.cardLabel)
        val dialog: AlertDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.inbox_credit_limit_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.edit_save, null)
            .create()
        dialog.setOnDismissListener {
            if (creditLimitDialog === dialog) {
                creditLimitDialog = null
                creditLimitBinding = null
                if (!creditLimitCommitted) {
                    viewModel.onEvent(NotificationsEvent.CancelCreditLimit)
                }
                creditLimitCommitted = false
            }
        }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val creditLimitMinor: Long? = parseCreditLimitMinor(
                    dialogBinding.creditLimitInput.text?.toString().orEmpty()
                )
                if (creditLimitMinor == null || !AccountApproval.canApprove("CREDIT_CARD", creditLimitMinor)) {
                    dialogBinding.creditLimitInput.error = getString(R.string.inbox_credit_limit_invalid)
                    return@setOnClickListener
                }
                dialogBinding.creditLimitInput.error = null
                dialogBinding.creditLimitInput.isEnabled = false
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = false
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).text = getString(R.string.inbox_credit_limit_saving)
                dialog.setCancelable(false)
                viewModel.onEvent(
                    NotificationsEvent.SaveLimitAndApprove(
                        accountId = effect.accountId,
                        limitMinor = creditLimitMinor,
                        transactionId = effect.transactionId,
                        categoryId = effect.categoryId,
                        edit = effect.edit
                    )
                )
            }
        }
        creditLimitDialog = dialog
        dialog.show()
    }

    private fun showCreditLimitFailure(messageResId: Int): Unit {
        val dialog: AlertDialog = creditLimitDialog ?: return
        val dialogBinding: DialogCreditLimitBinding = creditLimitBinding ?: return
        dialog.setCancelable(true)
        dialogBinding.creditLimitInput.isEnabled = true
        dialogBinding.creditLimitInput.error = getString(messageResId)
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = true
        val retry: android.widget.Button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        retry.isEnabled = true
        retry.text = getString(R.string.inbox_credit_limit_try_again)
    }

    private fun parseCreditLimitMinor(value: String): Long? {
        val trimmed: String = value.trim()
        if (trimmed.isBlank()) {
            return null
        }
        val parsed: BigDecimal = trimmed.toBigDecimalOrNull() ?: return null
        if (parsed < BigDecimal.ZERO || parsed.scale() > 2) {
            return null
        }
        return try {
            parsed.multiply(BigDecimal("100"))
                .setScale(0, RoundingMode.UNNECESSARY)
                .longValueExact()
        } catch (_: ArithmeticException) {
            null
        }
    }

    private fun showListenerTrustDialog(): Unit {
        PermissionPrompts.showRationale(
            fragment = this,
            titleResId = R.string.listener_trust_title,
            bodyResId = R.string.listener_trust_body,
            continueResId = R.string.listener_trust_continue,
            cancelResId = R.string.listener_trust_cancel,
            onContinue = {
                CaptureHeartbeat.markListenerTrustSeen(requireContext())
                viewModel.onEvent(NotificationsEvent.OpenListenerSettings)
            }
        )
    }

    private fun showClearInboxConfirmation(): Unit {
        val items: List<TransactionInboxItem> = viewModel.uiState.value.items
        val count: Int = items.size
        val uncounted: Long = InboxUiModels.uncountedMinor(items)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.inbox_s8_clear_title, count))
            .setMessage(
                if (uncounted > 0L) {
                    getString(
                        R.string.inbox_s8_clear_message_amount,
                        HomeMoney.format(uncounted)
                    )
                } else {
                    getString(R.string.inbox_s8_clear_message, count)
                }
            )
            .setNegativeButton(R.string.inbox_s8_keep_them, null)
            .setPositiveButton(getString(R.string.inbox_s8_discard_all, count)) { dialogInterface, _ ->
                HapticFeedbacks.performConfirm(
                    (dialogInterface as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE)
                )
                viewModel.onEvent(NotificationsEvent.ClearInbox)
            }
            .show()
    }

    private fun showDiscardSelectedConfirmation(): Unit {
        val state = viewModel.uiState.value
        val selected = state.visibleItems.filter { item -> item.alertId in state.selectedAlertIds }
        val transactionIds = selected.mapNotNull(TransactionInboxItem::transactionId)
        if (transactionIds.isEmpty()) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.inbox_s8_discard_selected_title, transactionIds.size))
            .setMessage(R.string.inbox_s8_discard_selected_body)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.inbox_s8_discard_selected_action) { dialog, _ ->
                HapticFeedbacks.performConfirm((dialog as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE))
                viewModel.onEvent(NotificationsEvent.RejectMany(transactionIds))
            }
            .show()
    }

    private fun showInboxOptions(): Unit {
        val sheet = BottomSheetDialog(requireContext(), R.style.ThemeOverlay_Ftracker_BottomSheetDialog)
        val sheetBinding = SheetInboxOptionsBinding.inflate(layoutInflater)
        sheet.setContentView(sheetBinding.root)
        sheetBinding.optionsAutoFileSwitch.isChecked =
            AutoFilePreferences(requireContext()).isFamiliarAutoFileEnabled()
        sheetBinding.optionsAutoFileSwitch.setOnCheckedChangeListener { _, isChecked ->
            AutoFilePreferences(requireContext()).setFamiliarAutoFileEnabled(isChecked)
        }
        sheetBinding.optionsClearDetail.text = getString(
            R.string.inbox_s8_clear_detail,
            viewModel.uiState.value.items.size
        )
        val busy = viewModel.uiState.value.let { it.isExporting || it.isImporting }
        sheetBinding.optionsExportButton.isEnabled = !busy
        sheetBinding.optionsImportButton.isEnabled = !busy
        sheetBinding.optionsClearButton.isEnabled = !busy && viewModel.uiState.value.items.isNotEmpty()
        sheetBinding.optionsClose.setOnClickListener { sheet.dismiss() }
        sheetBinding.optionsViewButton.setText(
            if (viewModel.uiState.value.isCompactView) R.string.inbox_s8_card_view
            else R.string.inbox_s8_list_view
        )
        sheetBinding.optionsViewButton.setOnClickListener {
            sheet.dismiss()
            viewModel.onEvent(NotificationsEvent.ToggleCompactView)
        }
        sheetBinding.optionsListenerButton.setOnClickListener {
            sheet.dismiss()
            showListenerTrustDialog()
        }
        sheetBinding.optionsReparseButton.setOnClickListener {
            sheet.dismiss()
            viewModel.onEvent(NotificationsEvent.ReparseUnmatched)
        }
        sheetBinding.optionsExportButton.setOnClickListener {
            sheet.dismiss()
            showExportConfirmation()
        }
        sheetBinding.optionsImportButton.setOnClickListener {
            sheet.dismiss()
            showImportConfirmation()
        }
        sheetBinding.optionsClearButton.setOnClickListener {
            sheet.dismiss()
            showClearInboxConfirmation()
        }
        sheet.show()
    }

    private fun showExportConfirmation(): Unit {
        val dialogBinding: DialogExportCsvBinding = DialogExportCsvBinding.inflate(layoutInflater)
        val updateMessage: () -> Unit = {
            dialogBinding.exportMessage.setText(
                when {
                    dialogBinding.exportFullRadio.isChecked -> R.string.export_csv_confirm_full_text
                    dialogBinding.includeUnmatchedCheck.isChecked -> R.string.export_csv_confirm_with_unmatched
                    else -> R.string.export_csv_confirm_reviewed_only
                }
            )
        }
        dialogBinding.includeUnmatchedCheck.setOnCheckedChangeListener { _, _ -> updateMessage() }
        dialogBinding.exportMaskedRadio.setOnCheckedChangeListener { _, _ -> updateMessage() }
        dialogBinding.exportFullRadio.setOnCheckedChangeListener { _, _ -> updateMessage() }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.export_csv_confirm_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.export_csv_cancel, null)
            .setPositiveButton(R.string.export_csv_action) { _, _ ->
                pendingExportOptions = CsvExportOptions(
                    includeUnmatchedAlerts = dialogBinding.includeUnmatchedCheck.isChecked,
                    includePending = dialogBinding.includePendingCheck.isChecked,
                    privacy = if (dialogBinding.exportFullRadio.isChecked) {
                        ExportPrivacy.FULL
                    } else {
                        ExportPrivacy.MASKED
                    }
                )
                pendingExportIncludesStatements = dialogBinding.includeStatementsCheck.isChecked
                launchCsvPicker(createCsvDocument, createExportFileName())
            }
            .show()
    }

    private fun showImportConfirmation(): Unit {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.import_csv_confirm_title)
            .setMessage(R.string.import_csv_confirm_body)
            .setNegativeButton(R.string.export_csv_cancel, null)
            .setPositiveButton(R.string.import_csv_action) { _, _ ->
                launchCsvOpenPicker()
            }
            .show()
    }

    private fun showSnackbar(message: String): Unit {
        showInboxToast(ToastModel(toastTypeFor(message, null), message, null), null)
    }

    private fun showUndoToast(effect: NotificationsEffect.OfferUndo): Unit {
        val message: String = effect.message ?: getString(effect.messageResId)
        showInboxToast(
            ToastModel(ToastType.UNDO, message, getString(R.string.action_undo))
        ) { viewModel.onEvent(NotificationsEvent.Undo(effect.undo)) }
    }

    private fun showInboxToast(model: ToastModel, onAction: (() -> Unit)?): Unit {
        val viewBinding: FragmentNotificationsBinding = binding ?: return
        (activity as? MainActivity)?.dismissFeedbackToast()
        val params: ConstraintLayout.LayoutParams = viewBinding.inboxToast.layoutParams as ConstraintLayout.LayoutParams
        val gap: Int = resources.getDimensionPixelSize(R.dimen.space_8)
        val fallback: Int = resources.getDimensionPixelSize(R.dimen.space_16)
        if (viewBinding.reviewContainer.isVisible) {
            // The card's preview and action row sit at the bottom; the toast takes the header instead.
            params.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
            params.bottomMargin = 0
            params.topToBottom = R.id.inboxToolbar
            params.topMargin = gap
        } else {
            params.topToBottom = ConstraintLayout.LayoutParams.UNSET
            params.topMargin = 0
            params.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
            params.bottomMargin = fallback
        }
        viewBinding.inboxToast.layoutParams = params
        viewBinding.inboxToast.show(model, onAction)
    }

    /** Devices without a system file picker (some test images, locked-down builds) must not crash. */
    private fun launchCsvPicker(launcher: ActivityResultLauncher<String>, fileName: String): Unit {
        try {
            launcher.launch(fileName)
        } catch (error: android.content.ActivityNotFoundException) {
            showSnackbar(getString(R.string.export_csv_no_picker))
        }
    }

    private fun launchCsvOpenPicker(): Unit {
        try {
            openCsvDocument.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain"))
        } catch (error: android.content.ActivityNotFoundException) {
            showSnackbar(getString(R.string.import_csv_no_picker))
        }
    }

    private fun createExportFileName(prefix: String = "ftracker-ledger"): String {
        val today: LocalDate = LocalDate.now(ZoneId.of("Asia/Kolkata"))
        return "$prefix-$today.csv"
    }

    private fun openPayee(item: TransactionInboxItem): Unit {
        val linkedId: String? = item.counterpartyId
        if (!linkedId.isNullOrBlank()) {
            findNavController().navigate(
                R.id.action_global_counterpartyDetail,
                androidx.core.os.bundleOf("counterpartyId" to linkedId)
            )
            return
        }
        val vpa: String? = item.payeeVpa?.takeIf { value -> value.isNotBlank() }
            ?: item.payerVpa?.takeIf { value -> value.isNotBlank() }
        if (!vpa.isNullOrBlank()) {
            com.ftracker.mobile.feature.counterparties.presentation.LinkVpaSheet.show(this, vpa)
        }
    }

    private fun showWhichAccount(item: TransactionInboxItem): Unit {
        val transactionId: String = item.transactionId ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val app: FtrackerApplication = requireActivity().application as FtrackerApplication
            val options: List<PickerOption> = app.pickerOptionsRepository.accounts()
            val newAccount: PickerOption = PickerOption(
                id = "__new_account__", label = getString(R.string.picker_new_account),
                subtitle = null, usageCount = 0, lastUsedAt = null
            )
            OptionPickerDialog.show(
                fragment = this@NotificationsFragment,
                title = getString(R.string.picker_which_account),
                options = options + newAccount,
                allowCustom = false,
                initialQuery = item.instrumentLastDigits.orEmpty()
            ) { option, _ ->
                if (option?.id == "__new_account__") {
                    showCreateAccountAndAssign(transactionId, item.instrumentLastDigits)
                } else if (option?.id != null) {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.picker_remember_alias)
                        .setNegativeButton(R.string.edit_cancel, null)
                        .setNeutralButton(R.string.picker_which_account) { _, _ ->
                            viewModel.onEvent(
                                NotificationsEvent.AssignAccount(transactionId, option.id, false)
                            )
                        }
                        .setPositiveButton(R.string.picker_remember_alias) { _, _ ->
                            viewModel.onEvent(
                                NotificationsEvent.AssignAccount(transactionId, option.id, true)
                            )
                        }
                        .show()
                }
            }
        }
    }

    private fun showCreateAccountAndAssign(transactionId: String, digits: String?): Unit {
        val types: List<PickerOption> = listOf(
            PickerOption("BANK", "Bank account", null, 0, null),
            PickerOption("DEBIT_CARD", "Debit card", null, 0, null),
            PickerOption("CREDIT_CARD", "Credit card", null, 0, null)
        )
        OptionPickerDialog.show(
            fragment = this,
            title = "Account type",
            options = types,
            allowCustom = false
        ) { typeOption, _ ->
            val kind: String = typeOption?.id ?: return@show
            val bankInput = com.google.android.material.textfield.TextInputEditText(requireContext())
            bankInput.hint = getString(R.string.picker_bank_hint)
            bankInput.setText(itemSourceBankOrEmpty(transactionId))
            val digitsInput = com.google.android.material.textfield.TextInputEditText(requireContext())
            digitsInput.hint = getString(R.string.picker_digits_hint)
            digitsInput.setText(digits.orEmpty())
            val layout = android.widget.LinearLayout(requireContext()).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding(
                    resources.getDimensionPixelSize(R.dimen.screen_padding),
                    resources.getDimensionPixelSize(R.dimen.content_spacing),
                    resources.getDimensionPixelSize(R.dimen.screen_padding),
                    0
                )
                addView(bankInput)
                addView(digitsInput)
            }
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.picker_new_account)
                .setView(layout)
                .setNegativeButton(R.string.edit_cancel, null)
                .setPositiveButton(R.string.edit_save) { _, _ ->
                    val bankCode: String = bankInput.text?.toString().orEmpty().trim().uppercase()
                    val lastDigits: String = digitsInput.text?.toString().orEmpty().trim()
                    if (bankCode.length < 2 || !lastDigits.matches(Regex("""\d{3,4}"""))) {
                        showSnackbar(getString(R.string.notification_action_failed))
                        return@setPositiveButton
                    }
                    viewLifecycleOwner.lifecycleScope.launch {
                        val app: FtrackerApplication =
                            requireActivity().application as FtrackerApplication
                        val accountId: String = java.util.UUID.randomUUID().toString()
                        val displayName: String =
                            "$bankCode ••$lastDigits"
                        val result: SyncMutationResult = app.accountRepository.createAccount(
                            AccountCreateRequest(
                                id = accountId,
                                displayName = displayName,
                                kind = kind,
                                bankCode = bankCode,
                                lastDigits = lastDigits,
                                isApproved = false
                            )
                        )
                        if (result is SyncMutationResult.Applied) {
                            viewModel.onEvent(
                                NotificationsEvent.AssignAccount(transactionId, accountId, true)
                            )
                        }
                    }
                }
                .show()
        }
    }

    private fun itemSourceBankOrEmpty(transactionId: String): String =
        viewModel.uiState.value.items.firstOrNull { it.transactionId == transactionId }
            ?.sourceBankCode.orEmpty()

    private fun showEditDialog(item: TransactionInboxItem, startKind: EditTransactionKind? = null): Unit {
        EditTransactionDialog.show(
            fragment = this,
            item = item.copy(
                categoryId = viewModel.uiState.value.pendingCategoryByTransactionId[item.transactionId]
                    ?: item.categoryId
            ),
            accounts = viewModel.uiState.value.accounts,
            categories = viewModel.uiState.value.categories,
            startKind = startKind,
            onSave = { update ->
                viewModel.onEvent(NotificationsEvent.EditAndApprove(update))
            }
        )
    }

    private companion object {
        private const val KEY_SESSION_TOTAL: String = "inbox_session_total"
        private val QUICK_FILTERS: List<InboxParseStatus> = listOf(
            InboxParseStatus.ALL,
            InboxParseStatus.READY,
            InboxParseStatus.NOT_SURE,
            InboxParseStatus.UNREAD
        )
    }
}
