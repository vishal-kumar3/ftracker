package com.ftracker.mobile.feature.notifications.presentation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ItemTouchHelper
import com.ftracker.mobile.MainActivity
import com.ftracker.mobile.R
import com.ftracker.mobile.core.notifications.CaptureHeartbeat
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.core.ui.PermissionPrompts
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.DialogCategoryLabelBinding
import com.ftracker.mobile.databinding.DialogCategoryPickBinding
import com.ftracker.mobile.databinding.DialogCreditLimitBinding
import com.ftracker.mobile.databinding.DialogExportCsvBinding
import com.ftracker.mobile.databinding.DialogInboxFiltersBinding
import com.ftracker.mobile.databinding.FragmentNotificationsBinding
import com.ftracker.mobile.feature.budgets.domain.BudgetableCategories
import com.ftracker.mobile.feature.accounts.domain.AccountApproval
import com.ftracker.mobile.feature.notifications.domain.CategoryLabelMatch
import com.ftracker.mobile.feature.notifications.domain.InboxDateFilter
import com.ftracker.mobile.feature.notifications.domain.InboxParseStatus
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.presentation.EditTransactionDialog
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

class NotificationsFragment : Fragment() {
    private var binding: FragmentNotificationsBinding? = null
    private val viewModel: NotificationsViewModel by viewModels()
    private var pendingExportIncludesUnmatchedAlerts: Boolean = false
    private var reviewGestures: InboxReviewCardGestures? = null
    private var boundReviewTransactionId: String? = null
    private var isReviewRawExpanded: Boolean = false
    private val selectionBackCallback: OnBackPressedCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed(): Unit {
            viewModel.onEvent(NotificationsEvent.ClearSelection)
        }
    }
    private val createCsvDocument: ActivityResultLauncher<String> = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            viewModel.onEvent(
                NotificationsEvent.ExportCsv(
                    uri = uri,
                    includeUnmatchedAlerts = pendingExportIncludesUnmatchedAlerts
                )
            )
        }
    }
    private val adapter: NotificationsAdapter = NotificationsAdapter(
        onApprove = { transactionId ->
            viewModel.onEvent(NotificationsEvent.Approve(transactionId))
        },
        onEdit = { item -> showEditDialog(item) },
        onReject = { transactionId ->
            viewModel.onEvent(NotificationsEvent.Reject(transactionId))
        },
        onDismiss = { alertId ->
            viewModel.onEvent(NotificationsEvent.Dismiss(alertId))
        },
        onToggleSelection = { alertId ->
            viewModel.onEvent(NotificationsEvent.ToggleSelection(alertId))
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
                    val transactionId: String = item.transactionId ?: return@InboxItemTouchCallback
                    viewModel.onEvent(
                        NotificationsEvent.Approve(transactionId, viewModel.uiState.value.categoryIdFor(item))
                    )
                },
                onReject = { transactionId ->
                    viewModel.onEvent(NotificationsEvent.Reject(transactionId))
                },
                onDismiss = { alertId ->
                    viewModel.onEvent(NotificationsEvent.Dismiss(alertId))
                }
            )
        ).attachToRecyclerView(viewBinding.notificationsList)
        val cardBinding = viewBinding.reviewCard
        reviewGestures = InboxReviewCardGestures(
            swipeArea = cardBinding.reviewSwipeArea,
            card = cardBinding.root,
            hint = cardBinding.reviewSwipeHint,
            onApprove = {
                val item: TransactionInboxItem = viewModel.uiState.value.currentReviewItem ?: return@InboxReviewCardGestures
                val transactionId: String = item.transactionId ?: return@InboxReviewCardGestures
                viewModel.onEvent(
                    NotificationsEvent.Approve(transactionId, viewModel.uiState.value.categoryIdFor(item))
                )
            },
            onDiscard = {
                val item: TransactionInboxItem = viewModel.uiState.value.currentReviewItem ?: return@InboxReviewCardGestures
                val transactionId: String = item.transactionId ?: return@InboxReviewCardGestures
                viewModel.onEvent(NotificationsEvent.Reject(transactionId))
            }
        )
        reviewGestures?.attach()
        viewBinding.emptyState.emptyStateTitle.setText(R.string.notifications_empty_title)
        viewBinding.emptyState.emptyStateBody.setText(R.string.notifications_empty_body)
        viewBinding.emptyState.emptyStateAction.isVisible = false
        viewBinding.enableListenerButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            showListenerTrustDialog()
        }
        viewBinding.openCompactButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            viewModel.onEvent(NotificationsEvent.ToggleCompactView)
        }
        viewBinding.approveSelectedButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            val state = viewModel.uiState.value
            val ids: List<String> = state.visibleItems.mapNotNull { item ->
                if (item.alertId in state.selectedAlertIds) item.transactionId else null
            }
            viewModel.onEvent(NotificationsEvent.ApproveMany(ids))
        }
        viewBinding.inboxToolbar.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.action_compact_view -> {
                    viewModel.onEvent(NotificationsEvent.ToggleCompactView)
                    true
                }
                R.id.action_toggle_filters -> {
                    viewModel.onEvent(NotificationsEvent.ToggleFilterRow)
                    true
                }
                R.id.action_select_all -> {
                    viewModel.onEvent(NotificationsEvent.SelectAllVisible)
                    true
                }
                R.id.action_clear_inbox -> {
                    showClearInboxConfirmation()
                    true
                }
                R.id.action_export_csv -> {
                    showExportConfirmation()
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

    override fun onResume(): Unit {
        super.onResume()
        viewModel.onEvent(NotificationsEvent.RefreshListenerStatus)
    }

    override fun onDestroyView(): Unit {
        reviewGestures = null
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
        viewBinding.enableListenerButton.isVisible = !state.isListenerEnabled
        selectionBackCallback.isEnabled = state.isSelecting
        val hasInboxItems: Boolean = state.items.isNotEmpty()
        val hasVisibleItems: Boolean = state.visibleItems.isNotEmpty()
        val showGlobalEmpty: Boolean = !hasInboxItems
        val showFilterEmpty: Boolean = hasInboxItems && !hasVisibleItems && state.isCompactView
        viewBinding.emptyState.root.isVisible = showGlobalEmpty || showFilterEmpty
        if (showGlobalEmpty && !state.isListenerEnabled) {
            viewBinding.emptyState.emptyStateTitle.setText(R.string.notifications_empty_capture_off_title)
            viewBinding.emptyState.emptyStateBody.setText(R.string.notifications_empty_capture_off_body)
            viewBinding.emptyState.emptyStateAction.isVisible = false
        } else if (showFilterEmpty) {
            viewBinding.emptyState.emptyStateTitle.setText(R.string.inbox_filter_empty_title)
            viewBinding.emptyState.emptyStateBody.setText(R.string.inbox_filter_empty_body)
            viewBinding.emptyState.emptyStateAction.isVisible = false
        } else if (showGlobalEmpty) {
            viewBinding.emptyState.emptyStateTitle.setText(R.string.notifications_empty_title)
            viewBinding.emptyState.emptyStateBody.setText(R.string.notifications_empty_body)
            viewBinding.emptyState.emptyStateAction.isVisible = false
        }
        val showCard: Boolean = !state.isCompactView && hasInboxItems
        val showList: Boolean = state.isCompactView && hasVisibleItems
        viewBinding.reviewContainer.isVisible = showCard
        viewBinding.notificationsList.isVisible = showList
        viewBinding.parserMissHintText.isVisible = state.isCompactView && state.unmatchedCount > 0
        viewBinding.filterScroll.isVisible = state.isFilterRowVisible || state.filter.isActive
        viewBinding.approveSelectedButton.isVisible = state.isSelecting
        renderToolbar(state)
        renderFilterChips(state)
        if (showCard) {
            renderReviewCard(state)
        }
        viewBinding.inboxToolbar.menu.findItem(R.id.action_export_csv)?.isEnabled = !state.isExporting
        viewBinding.inboxToolbar.menu.findItem(R.id.action_clear_inbox)?.isEnabled =
            !state.isExporting && state.items.isNotEmpty()
        adapter.setSelectionState(state.isSelecting, state.selectedAlertIds)
        adapter.submitList(state.visibleItems)
        val pendingCount: Int = state.items.count { item ->
            item.hasParsedTransaction && !item.isReviewed
        }
        (activity as? MainActivity)?.updateInboxBadge(pendingCount)
    }

    private fun renderToolbar(state: NotificationsUiState): Unit {
        val viewBinding: FragmentNotificationsBinding = binding ?: return
        val menu = viewBinding.inboxToolbar.menu
        menu.findItem(R.id.action_select_all)?.isVisible = state.isSelecting
        menu.findItem(R.id.action_compact_view)?.isVisible = !state.isSelecting
        menu.findItem(R.id.action_toggle_filters)?.isVisible = !state.isSelecting
        val compactItem = menu.findItem(R.id.action_compact_view)
        compactItem?.isChecked = state.isCompactView
        compactItem?.setIcon(
            if (state.isCompactView) R.drawable.ic_inbox_cards else R.drawable.ic_inbox_compact
        )
        compactItem?.setTitle(
            if (state.isCompactView) R.string.inbox_card_view else R.string.inbox_compact_view
        )
        if (state.isSelecting) {
            viewBinding.inboxToolbar.title = resources.getQuantityString(
                R.plurals.inbox_selected,
                state.selectedAlertIds.size,
                state.selectedAlertIds.size
            )
            viewBinding.inboxToolbar.subtitle = null
        } else {
            viewBinding.inboxToolbar.setTitle(R.string.notifications_title)
            viewBinding.inboxToolbar.subtitle = null
        }
    }

    private fun renderReviewCard(state: NotificationsUiState): Unit {
        val viewBinding: FragmentNotificationsBinding = binding ?: return
        val item: TransactionInboxItem? = state.currentReviewItem
        val hasReview: Boolean = item != null
        viewBinding.reviewCard.root.isVisible = hasReview
        viewBinding.reviewEmptyGroup.isVisible = !hasReview
        val unmatched: Int = state.unmatchedCount
        viewBinding.unsupportedHintText.isVisible = hasReview && unmatched > 0
        if (unmatched > 0) {
            viewBinding.unsupportedHintText.text = getString(R.string.inbox_unsupported_in_compact, unmatched)
        }
        if (item == null) {
            boundReviewTransactionId = null
            isReviewRawExpanded = false
            reviewGestures?.reset()
            return
        }
        if (boundReviewTransactionId != item.transactionId) {
            reviewGestures?.reset()
            isReviewRawExpanded = false
            boundReviewTransactionId = item.transactionId
        }
        bindReviewContent(item, state)
    }

    private fun bindReviewContent(item: TransactionInboxItem, state: NotificationsUiState): Unit {
        val card = binding?.reviewCard ?: return
        val merchant: String = item.merchantName?.takeIf { value -> value.isNotBlank() }
            ?: item.title.ifBlank { getString(R.string.accounts_digits_unknown) }
        card.merchantText.text = merchant
        val amountMinor: Long? = item.amountMinor
        if (amountMinor == null) {
            card.amountText.text = getString(R.string.notification_unparsed_amount)
            card.amountText.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.brand_on_surface)
            )
        } else {
            card.amountText.text = MoneyFormats.formatSignedAmount(
                amountMinor = amountMinor,
                currencyCode = item.currencyCode ?: "INR",
                type = item.type
            )
            card.amountText.setTextColor(
                ContextCompat.getColor(requireContext(), MoneyFormats.amountColorRes(item.type))
            )
        }
        val accountLabel: String = item.accountDisplayName
            ?: getString(R.string.accounts_digits_unknown)
        card.accountText.text = getString(R.string.inbox_account_label, accountLabel)
        val cardNumber: String = item.instrumentLastDigits?.let { digits ->
            getString(R.string.accounts_digits_masked, digits)
        } ?: getString(R.string.accounts_digits_unknown)
        val isCardInstrument: Boolean = item.instrumentType in CARD_INSTRUMENT_TYPES
        card.cardNumberText.text = if (isCardInstrument) {
            getString(R.string.inbox_card_number_label, cardNumber)
        } else {
            getString(R.string.inbox_account_digits_label, cardNumber)
        }
        val dateFormat: DateFormat = if (item.isTimeUnknown) {
            DateFormat.getDateInstance(DateFormat.SHORT)
        } else {
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        }
        card.dateTimeText.text = dateFormat.format(Date(item.occurredAtEpochMs))
        val isLowConfidence: Boolean = (item.confidence ?: 1.0) < LOW_CONFIDENCE_THRESHOLD
        card.confidenceText.isVisible = isLowConfidence
        if (isLowConfidence) {
            card.confidenceText.text = formatConfidence(item)
        }
        card.statusChip.isVisible = item.isPossibleDuplicate
        card.duplicateHintText.isVisible = item.isPossibleDuplicate
        if (item.isPossibleDuplicate) {
            val duplicateHintResId: Int = if (item.isDuplicateOfReviewed) {
                R.string.notification_possible_duplicate_hint
            } else {
                R.string.notification_possible_duplicate_pending_hint
            }
            card.statusChip.setText(R.string.notification_possible_duplicate)
            card.statusChip.contentDescription = getString(duplicateHintResId)
            card.duplicateHintText.setText(duplicateHintResId)
        }
        card.remainingCountText.text = resources.getQuantityString(
            R.plurals.inbox_remaining,
            state.remainingCount,
            state.remainingCount
        )
        card.rawBodyText.text = InboxRawAlert.format(
            item = item,
            unknownFallback = getString(R.string.accounts_digits_unknown),
            unparsedDetail = getString(R.string.notification_unparsed_detail)
        )
        card.rawBodyText.isVisible = isReviewRawExpanded
        card.rawToggle.setText(
            if (isReviewRawExpanded) R.string.hide_alert_details else R.string.show_alert_details
        )
        card.rawToggle.setOnClickListener {
            isReviewRawExpanded = !isReviewRawExpanded
            card.rawBodyText.isVisible = isReviewRawExpanded
            card.rawToggle.setText(
                if (isReviewRawExpanded) R.string.hide_alert_details else R.string.show_alert_details
            )
        }
        bindCategoryChips(item, state.categories, state.categoryIdFor(item))
        val transactionId: String? = item.transactionId
        card.approveButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            if (transactionId != null) {
                viewModel.onEvent(NotificationsEvent.Approve(transactionId, state.categoryIdFor(item)))
            }
        }
        card.discardButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            if (transactionId != null) {
                viewModel.onEvent(NotificationsEvent.Reject(transactionId))
            }
        }
        card.editButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            showEditDialog(item)
        }
    }

    private fun formatConfidence(item: TransactionInboxItem): String {
        val confidence: Double = item.confidence ?: return getString(R.string.inbox_confidence_unknown)
        val percent: String = NumberFormat.getPercentInstance().format(confidence)
        return getString(R.string.inbox_confidence_format, percent)
    }

    private fun bindCategoryChips(
        item: TransactionInboxItem,
        categories: List<LedgerCategory>,
        selectedId: String?
    ): Unit {
        val group = binding?.reviewCard?.categoryChipGroup ?: return
        val transactionId: String = item.transactionId ?: return
        group.removeAllViews()
        for (category in categories) {
            if (!BudgetableCategories.isBudgetable(category.id) && category.id != selectedId) {
                continue
            }
            val chip: Chip = Chip(requireContext())
            chip.text = category.label
            chip.isCheckable = true
            chip.isChecked = category.id == selectedId
            chip.setOnClickListener {
                val nextId: String? = if (chip.isChecked) category.id else null
                viewModel.onEvent(NotificationsEvent.SelectCategory(transactionId, nextId))
            }
            chip.setOnLongClickListener {
                showCategoryEditDialog(category)
                true
            }
            group.addView(chip)
        }
        val addChip: Chip = Chip(requireContext())
        addChip.id = R.id.inbox_add_category_chip
        addChip.text = getString(R.string.inbox_add_category)
        addChip.isCheckable = false
        addChip.setOnClickListener { showCategoryCreateDialog() }
        group.addView(addChip)
    }

    private fun renderFilterChips(state: NotificationsUiState): Unit {
        val group = binding?.inboxFilterChipGroup ?: return
        group.removeAllViews()
        val isSupported: Boolean = state.filter.parseStatus == InboxParseStatus.SUPPORTED
        addFilterChip(group, getString(R.string.inbox_filter_supported), isSupported) {
            val next: InboxParseStatus = if (isSupported) InboxParseStatus.ALL else InboxParseStatus.SUPPORTED
            viewModel.onEvent(NotificationsEvent.SetParseStatus(next))
        }
        val isToday: Boolean = state.filter.date == InboxDateFilter.Today
        addFilterChip(group, getString(R.string.inbox_filter_today), isToday) {
            val next: InboxDateFilter = if (isToday) InboxDateFilter.AnyTime else InboxDateFilter.Today
            viewModel.onEvent(NotificationsEvent.SetDateFilter(next))
        }
        val isMonth: Boolean = state.filter.date == InboxDateFilter.ThisMonth
        addFilterChip(group, getString(R.string.inbox_filter_month), isMonth) {
            val next: InboxDateFilter = if (isMonth) InboxDateFilter.AnyTime else InboxDateFilter.ThisMonth
            viewModel.onEvent(NotificationsEvent.SetDateFilter(next))
        }
        val more: Chip = Chip(requireContext())
        more.id = R.id.inbox_filter_more_chip
        more.text = getString(R.string.inbox_filter_more)
        more.isCheckable = false
        more.setOnClickListener { showInboxFilterSheet() }
        group.addView(more)
        if (state.filter.isActive) {
            val clear: Chip = Chip(requireContext())
            clear.text = getString(R.string.inbox_filter_clear)
            clear.isCheckable = false
            clear.setOnClickListener { viewModel.onEvent(NotificationsEvent.ClearFilters) }
            group.addView(clear)
        }
    }

    private fun showInboxFilterSheet(): Unit {
        val sheet: BottomSheetDialog = BottomSheetDialog(requireContext())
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
        addFilterChip(parseGroup, getString(R.string.inbox_filter_all), state.filter.parseStatus == InboxParseStatus.ALL) {
            viewModel.onEvent(NotificationsEvent.SetParseStatus(InboxParseStatus.ALL))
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
        addFilterChip(dateGroup, getString(R.string.inbox_filter_custom), isCustom) {
            onCustomDate()
        }
        val accountGroup = sheetBinding.filterAccountChipGroup
        accountGroup.removeAllViews()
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
    }

    private fun addFilterChip(
        group: com.google.android.material.chip.ChipGroup,
        label: String,
        checked: Boolean,
        onClick: () -> Unit
    ): Unit {
        val chip: Chip = Chip(requireContext())
        chip.text = label
        chip.isCheckable = true
        chip.isChecked = checked
        chip.setOnClickListener { onClick() }
        group.addView(chip)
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

    private fun showCategoryCreateDialog(): Unit {
        val dialogBinding: DialogCategoryPickBinding = DialogCategoryPickBinding.inflate(layoutInflater)
        val categories: List<LedgerCategory> = viewModel.uiState.value.categories
        val transactionId: String? = viewModel.uiState.value.currentReviewItem?.transactionId
        val visibleMatches: MutableList<LedgerCategory> = categories.toMutableList()
        fun refreshMatches(): Unit {
            val query: String = dialogBinding.categoryNameInput.text?.toString().orEmpty()
            val matches: List<LedgerCategory> = CategoryLabelMatch.containing(categories, query)
            visibleMatches.clear()
            visibleMatches.addAll(matches)
            dialogBinding.categoryMatchList.adapter = ArrayAdapter(
                requireContext(),
                android.R.layout.simple_list_item_1,
                matches.map { category -> category.label }
            )
            val trimmed: String = query.trim()
            val showCreate: Boolean = trimmed.isNotEmpty() && matches.isEmpty()
            dialogBinding.categoryCreateHint.isVisible = showCreate
            if (showCreate) {
                dialogBinding.categoryCreateHint.text = getString(R.string.inbox_category_create_hint, trimmed)
            }
        }
        refreshMatches()
        dialogBinding.categoryNameInput.doAfterTextChanged { refreshMatches() }
        val dialog: AlertDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.inbox_category_pick_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.inbox_category_create) { _, _ ->
                val label: String = dialogBinding.categoryNameInput.text?.toString().orEmpty()
                viewModel.onEvent(NotificationsEvent.CreateCategory(label))
            }
            .create()
        dialogBinding.categoryMatchList.setOnItemClickListener { _, _, position, _ ->
            val category: LedgerCategory = visibleMatches.getOrNull(position) ?: return@setOnItemClickListener
            if (transactionId != null) {
                viewModel.onEvent(NotificationsEvent.SelectCategory(transactionId, category.id))
            }
            dialog.dismiss()
        }
        dialog.show()
    }

    private fun showCategoryEditDialog(category: LedgerCategory): Unit {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(category.label)
            .setItems(
                arrayOf(getString(R.string.inbox_category_rename), getString(R.string.inbox_category_delete))
            ) { _, which ->
                if (which == 0) {
                    showCategoryRenameDialog(category)
                } else {
                    showCategoryDeleteConfirm(category)
                }
            }
            .setNegativeButton(R.string.edit_cancel, null)
            .show()
    }

    private fun showCategoryRenameDialog(category: LedgerCategory): Unit {
        val dialogBinding: DialogCategoryLabelBinding = DialogCategoryLabelBinding.inflate(layoutInflater)
        dialogBinding.categoryNameInput.setText(category.label)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.inbox_category_rename_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.inbox_category_rename) { _, _ ->
                val label: String = dialogBinding.categoryNameInput.text?.toString().orEmpty()
                viewModel.onEvent(NotificationsEvent.RenameCategory(category.id, label))
            }
            .show()
    }

    private fun showCategoryDeleteConfirm(category: LedgerCategory): Unit {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.inbox_category_delete_title)
            .setMessage(R.string.inbox_category_delete_message)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.inbox_category_delete) { _, _ ->
                viewModel.onEvent(NotificationsEvent.DeleteCategory(category.id))
            }
            .show()
    }

    private fun handleEffect(effect: NotificationsEffect): Unit {
        when (effect) {
            is NotificationsEffect.OpenIntent -> startActivity(effect.intent)
            is NotificationsEffect.PromptCreditLimit -> showCreditLimitDialog(effect.accountId)
            is NotificationsEffect.ShowMessage -> showSnackbar(getString(effect.messageResId))
            is NotificationsEffect.ShowQuantityMessage -> showSnackbar(
                resources.getQuantityString(effect.messageResId, effect.quantity, effect.quantity)
            )
            is NotificationsEffect.OfferUndo -> showUndoSnackbar(effect)
        }
    }

    private fun showCreditLimitDialog(accountId: String): Unit {
        val dialogBinding: DialogCreditLimitBinding = DialogCreditLimitBinding.inflate(layoutInflater)
        val cardItem: TransactionInboxItem? = viewModel.uiState.value.items.firstOrNull { item -> item.accountId == accountId }
        val cardLabel: String = cardItem?.accountDisplayName
            ?: cardItem?.instrumentLastDigits?.let { digits -> getString(R.string.accounts_digits_masked, digits) }
            ?: getString(R.string.inbox_credit_limit_this_card)
        dialogBinding.root.hint = getString(R.string.inbox_credit_limit_for_card, cardLabel)
        val dialog: AlertDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.inbox_credit_limit_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.edit_save, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val creditLimitMinor: Long? = parseCreditLimitMinor(
                    dialogBinding.creditLimitInput.text?.toString().orEmpty()
                )
                if (creditLimitMinor == null || !AccountApproval.canApprove("CREDIT_CARD", creditLimitMinor)) {
                    dialogBinding.creditLimitInput.error = getString(R.string.edit_credit_limit_required)
                    return@setOnClickListener
                }
                viewModel.onEvent(NotificationsEvent.SetCreditLimit(accountId, creditLimitMinor))
                dialog.dismiss()
            }
        }
        dialog.show()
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
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.clear_inbox_title)
            .setMessage(R.string.clear_inbox_message)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.clear_inbox_confirm) { dialogInterface, _ ->
                HapticFeedbacks.performConfirm(
                    (dialogInterface as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE)
                )
                viewModel.onEvent(NotificationsEvent.ClearInbox)
            }
            .show()
    }

    private fun showExportConfirmation(): Unit {
        val dialogBinding: DialogExportCsvBinding = DialogExportCsvBinding.inflate(layoutInflater)
        dialogBinding.includeUnmatchedCheck.setOnCheckedChangeListener { _, isChecked ->
            dialogBinding.exportMessage.setText(
                if (isChecked) {
                    R.string.export_csv_confirm_with_unmatched
                } else {
                    R.string.export_csv_confirm_reviewed_only
                }
            )
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.export_csv_confirm_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.export_csv_cancel, null)
            .setPositiveButton(R.string.export_csv_action) { _, _ ->
                pendingExportIncludesUnmatchedAlerts = dialogBinding.includeUnmatchedCheck.isChecked
                createCsvDocument.launch(createExportFileName())
            }
            .show()
    }

    private fun showSnackbar(message: String): Unit {
        showAnchoredSnackbar(message)
    }

    private fun showUndoSnackbar(effect: NotificationsEffect.OfferUndo): Unit {
        showAnchoredSnackbar(
            messageResId = effect.messageResId,
            actionLabelRes = R.string.action_undo,
            onAction = { viewModel.onEvent(NotificationsEvent.Undo(effect.undo)) }
        )
    }

    private fun createExportFileName(): String {
        val today: LocalDate = LocalDate.now(ZoneId.of("Asia/Kolkata"))
        return "ftracker-ledger-$today.csv"
    }

    private fun showEditDialog(item: TransactionInboxItem): Unit {
        EditTransactionDialog.show(
            fragment = this,
            item = item,
            accounts = viewModel.uiState.value.accounts,
            categories = viewModel.uiState.value.categories,
            onSave = { update ->
                viewModel.onEvent(NotificationsEvent.EditAndApprove(update))
            }
        )
    }

    private companion object {
        private val CARD_INSTRUMENT_TYPES: Set<String> = setOf("CREDIT_CARD", "DEBIT_CARD", "CARD")
        private const val LOW_CONFIDENCE_THRESHOLD: Double = 0.70
    }
}
