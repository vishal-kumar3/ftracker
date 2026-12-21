package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.feature.transactions.domain.CsvExportOptions
import com.ftracker.mobile.feature.transactions.domain.ExportPrivacy
import android.content.res.ColorStateList
import android.graphics.Rect
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.withStyledAttributes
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
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.MainActivity
import com.ftracker.mobile.R
import com.ftracker.mobile.core.notifications.CaptureHeartbeat
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.core.ui.PermissionPrompts
import com.ftracker.mobile.core.ui.components.CategoryKeyModel
import com.ftracker.mobile.core.ui.components.CategoryKeyState
import com.ftracker.mobile.core.ui.components.CategoryVisuals
import com.ftracker.mobile.core.ui.components.EmptyStateKind
import com.ftracker.mobile.core.ui.components.EmptyStateModel
import com.ftracker.mobile.core.ui.components.StatusTone
import com.ftracker.mobile.core.ui.components.ToastModel
import com.ftracker.mobile.core.ui.components.ToastType
import com.ftracker.mobile.core.ui.components.TriageCardModel
import com.ftracker.mobile.core.ui.components.TriageCardView
import com.ftracker.mobile.core.ui.components.bindStatus
import com.ftracker.mobile.core.ui.toastTypeFor
import com.ftracker.mobile.databinding.DialogCategoryLabelBinding
import com.ftracker.mobile.databinding.DialogCategoryPickBinding
import com.ftracker.mobile.databinding.ItemCategoryPickRowBinding
import com.ftracker.mobile.databinding.DialogCreditLimitBinding
import com.ftracker.mobile.databinding.DialogExportCsvBinding
import com.ftracker.mobile.databinding.DialogInboxFiltersBinding
import com.ftracker.mobile.databinding.FragmentNotificationsBinding
import com.ftracker.mobile.feature.accounts.domain.AccountApproval
import com.ftracker.mobile.feature.notifications.domain.CategoryLabelMatch
import com.ftracker.mobile.feature.notifications.domain.EmojiSuggester
import com.ftracker.mobile.feature.notifications.domain.InboxDateFilter
import com.ftracker.mobile.feature.transactions.domain.CategoryEmoji
import com.ftracker.mobile.feature.notifications.domain.InboxParseStatus
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.StatementLineMatcher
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
    private var categoryPagerAdapter: CategoryKeyPagerAdapter? = null
    private var categoryPageSnap: PagerSnapHelper? = null
    private var categoryPage: Int = 0
    private var categoryPageCount: Int = 0
    private var creditLimitDialog: AlertDialog? = null
    private var creditLimitBinding: DialogCreditLimitBinding? = null
    private var creditLimitCommitted: Boolean = false
    private var boundReviewTransactionId: String? = null
    private var boundTriageModel: TriageCardModel? = null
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
            viewModel.onEvent(NotificationsEvent.Approve(transactionId))
        },
        onEdit = { item -> showEditDialog(item) },
        onReject = { transactionId ->
            viewModel.onEvent(NotificationsEvent.Reject(transactionId))
        },
        onDismiss = { alertId ->
            viewModel.onEvent(NotificationsEvent.Dismiss(alertId))
        },
        onTeach = { alertId ->
            findNavController().navigate(
                R.id.teachParserFragment,
                android.os.Bundle().apply { putString(TeachParserFragment.ARG_ALERT_ID, alertId) }
            )
        },
        onToggleSelection = { alertId ->
            viewModel.onEvent(NotificationsEvent.ToggleSelection(alertId))
        },
        onWhichAccount = { item -> showWhichAccount(item) },
        onPayee = { item -> openPayee(item) },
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
                    viewModel.onEvent(NotificationsEvent.Approve(target.transactionId, target.categoryId))
                } else {
                    viewModel.onEvent(NotificationsEvent.Reject(target.transactionId))
                }
            }
        )
        reviewGestures?.attach()
        setUpCategoryPager(cardBinding.categoryKeyPager)
        triage.setOnKeepBothClick { approveCurrent() }
        triage.setOnDiscardDuplicateClick { rejectCurrent() }
        triage.setOnAddMerchantClick {
            viewModel.uiState.value.currentReviewItem?.let { item -> showEditDialog(item) }
        }
        triage.setOnWhichAccountClick {
            viewModel.uiState.value.currentReviewItem?.let { item -> showWhichAccount(item) }
        }
        triage.setOnPayeeClick {
            viewModel.uiState.value.currentReviewItem?.let { item -> openPayee(item) }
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
            approveCurrent()
        }
        cardBinding.discardButton.setOnClickListener { button: View ->
            HapticFeedbacks.performConfirm(button)
            rejectCurrent()
        }
        // Possible-duplicate box: these buttons existed but were never wired (U5).
        cardBinding.reviewTriageCard.setOnKeepBothClick {
            if (reviewGestures?.isLocked() != true) {
                currentSwipeTarget()?.let { target -> viewModel.onEvent(NotificationsEvent.NotDuplicate(target.transactionId)) }
            }
        }
        cardBinding.reviewTriageCard.setOnDiscardDuplicateClick {
            if (reviewGestures?.isLocked() != true) {
                currentSwipeTarget()?.let { target -> viewModel.onEvent(NotificationsEvent.SameAsDuplicate(target.transactionId)) }
            }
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
                R.id.action_import_csv -> {
                    showImportConfirmation()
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
        binding?.reviewCard?.categoryKeyPager?.let { pager: RecyclerView ->
            pager.clearOnScrollListeners()
            pager.adapter = null
        }
        categoryPageSnap?.attachToRecyclerView(null)
        categoryPageSnap = null
        categoryPagerAdapter = null
        categoryPage = 0
        categoryPageCount = 0
        // A recreated view starts unbound: rebind the card and start the tray on page 1.
        boundReviewTransactionId = null
        boundTriageModel = null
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
        renderEmpty(state, hasInboxItems, hasVisibleItems, showReview)
        val showList: Boolean = state.isCompactView && hasVisibleItems
        viewBinding.reviewContainer.isVisible = showReview
        viewBinding.notificationsList.isVisible = showList
        viewBinding.parserMissHintText.isVisible = state.isCompactView && state.unmatchedCount > 0
        viewBinding.filterScroll.isVisible = state.isFilterRowVisible || state.filter.isActive
        viewBinding.inboxFilterHintText.isVisible = viewBinding.filterScroll.isVisible
        viewBinding.approveSelectedButton.isVisible = state.isSelecting
        renderToolbar(state)
        renderFilterChips(state)
        if (showReview) {
            renderReviewCard(state)
        } else if (state.currentReviewItem == null) {
            reviewGestures?.reset()
            boundReviewTransactionId = null
            boundTriageModel = null
        }
        viewBinding.inboxToolbar.menu.findItem(R.id.action_export_csv)?.isEnabled =
            !state.isExporting && !state.isImporting
        viewBinding.inboxToolbar.menu.findItem(R.id.action_import_csv)?.isEnabled =
            !state.isExporting && !state.isImporting
        viewBinding.inboxToolbar.menu.findItem(R.id.action_clear_inbox)?.isEnabled =
            !state.isExporting && !state.isImporting && state.items.isNotEmpty()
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
        val item: TransactionInboxItem = state.currentReviewItem ?: return
        val unmatched: Int = state.unmatchedCount
        viewBinding.unsupportedHintText.isVisible = unmatched > 0
        if (unmatched > 0) {
            viewBinding.unsupportedHintText.text = getString(R.string.inbox_unsupported_in_compact, unmatched)
        }
        if (boundReviewTransactionId != item.transactionId) {
            reviewGestures?.reset()
            boundTriageModel = null
            boundReviewTransactionId = item.transactionId
            // Next card starts at its hero, not where the previous card was scrolled to.
            viewBinding.reviewCard.reviewCardScroll.scrollTo(0, 0)
            categoryPage = 0
            viewBinding.reviewCard.categoryKeyPager.scrollToPosition(0)
        }
        bindReviewContent(item, state)
    }

    private fun currentSwipeTarget(): InboxSwipeTarget? {
        val state: NotificationsUiState = viewModel.uiState.value
        val item: TransactionInboxItem = state.currentReviewItem ?: return null
        val transactionId: String = item.transactionId ?: return null
        return InboxSwipeTarget(transactionId, state.categoryIdFor(item))
    }

    private fun approveCurrent(): Unit {
        if (reviewGestures?.isLocked() == true) {
            return
        }
        val target: InboxSwipeTarget = currentSwipeTarget() ?: return
        viewModel.onEvent(NotificationsEvent.Approve(target.transactionId, target.categoryId))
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
        val session: InboxProgress = progress ?: InboxProgress(total = state.remainingCount, filed = 0)
        val model: TriageCardModel = InboxUiModels.triage(item, formatTime(item), inboxText)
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
            model.duplicateBody,
            model.creditPillText,
            getString(R.string.inbox_swipe_directions)
        ).joinToString(", ")
        card.reviewFiledText.text = getString(R.string.inbox_filed_progress, session.filed, session.total)
        card.remainingCountText.text = resources.getQuantityString(
            R.plurals.inbox_remaining,
            state.cardsAfterCurrentCount,
            state.cardsAfterCurrentCount
        )
        renderSegments(card.reviewProgressSegments, session)
        card.reviewStack1.isVisible = state.remainingCount >= 2
        card.reviewStack2.isVisible = state.remainingCount >= 3
        card.statusChip.isVisible = item.isPossibleDuplicate
        if (item.isPossibleDuplicate) {
            card.statusChip.bindStatus(StatusTone.DUPLICATE, getString(R.string.notification_possible_duplicate))
        }
        card.trayTitle.setText(if (item.isPossibleDuplicate) R.string.inbox_file_anyway else R.string.inbox_file_as)
        card.trayHint.setText(if (item.isPossibleDuplicate) R.string.inbox_file_anyway_hint else R.string.inbox_file_hint)
        val categoryId: String? = state.categoryIdFor(item)
        val categoryLabel: String? = state.categories.firstOrNull { category -> category.id == categoryId }?.label
        card.approveButton.text = if (categoryLabel != null) {
            getString(R.string.inbox_approve_as, categoryLabel)
        } else {
            getString(R.string.action_approve)
        }
        bindCategoryKeys(item, state)
        val isCompactReview: Boolean = resources.getBoolean(R.bool.inbox_review_compact)
        card.reviewCountRow.isVisible = !isCompactReview
        card.categoryRenameHint.isVisible = !isCompactReview
        card.reviewTriageCard.isCompact = isCompactReview
        card.reviewTriageCard.setRevealCategory(categoryLabel)
    }

    private fun formatTime(item: TransactionInboxItem): String {
        val whenMs: Long = item.occurredAtEpochMs
        return if (item.isTimeUnknown) {
            getString(
                R.string.inbox_time_unknown,
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(whenMs))
            )
        } else {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(whenMs))
        }
    }

    private fun renderSegments(group: android.widget.LinearLayout, session: InboxProgress): Unit {
        val count: Int = session.total.coerceIn(0, MAX_SEGMENTS)
        if (group.childCount != count) {
            group.removeAllViews()
            val height: Int = resources.getDimensionPixelSize(R.dimen.comp_bar_thin)
            val gap: Int = resources.getDimensionPixelSize(R.dimen.space_4)
            repeat(count) {
                val segment: View = View(requireContext())
                val params: android.widget.LinearLayout.LayoutParams = android.widget.LinearLayout.LayoutParams(0, height, 1f)
                params.marginEnd = gap
                segment.layoutParams = params
                group.addView(segment)
            }
        }
        val filled: Int = if (session.total == 0) 0 else session.filed * count / session.total
        for (index in 0 until group.childCount) {
            group.getChildAt(index).setBackgroundColor(
                androidx.core.content.ContextCompat.getColor(
                    requireContext(),
                    if (index < filled) R.color.c_accent_default else R.color.c_border_subtle
                )
            )
        }
    }

    private fun setUpCategoryPager(pager: RecyclerView): Unit {
        val pagerAdapter: CategoryKeyPagerAdapter = CategoryKeyPagerAdapter(
            onKeyClick = { key: CategoryKeyModel, button: View ->
                HapticFeedbacks.performClick(button)
                val transactionId: String? = viewModel.uiState.value.currentReviewItem?.transactionId
                if (transactionId != null) {
                    val next: String? = if (key.state == CategoryKeyState.SELECTED) null else key.categoryId
                    viewModel.onEvent(NotificationsEvent.SelectCategory(transactionId, next))
                }
            },
            onKeyLongClick = { key: CategoryKeyModel ->
                viewModel.uiState.value.categories.firstOrNull { category -> category.id == key.categoryId }
                    ?.let { category -> showCategoryDialog(category, category.label) }
            },
            onMoreClick = { showCategoryCreateDialog() }
        )
        val layoutManager: LinearLayoutManager = LinearLayoutManager(requireContext(), RecyclerView.VERTICAL, false)
        val snap: PagerSnapHelper = PagerSnapHelper()
        pager.layoutManager = layoutManager
        // Payload rebinds keep each key view, so no change crossfade and selection animates in place.
        pager.itemAnimator = null
        pager.adapter = pagerAdapter
        snap.attachToRecyclerView(pager)
        val rows: Int = resources.getInteger(R.integer.inbox_category_key_max) / CATEGORY_KEY_COLUMNS
        pager.layoutParams.height = CategoryKeyPagerAdapter.pageHeight(requireContext(), rows)
        pager.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int): Unit {
                if (newState != RecyclerView.SCROLL_STATE_IDLE) {
                    return
                }
                val snapped: View = snap.findSnapView(layoutManager) ?: return
                val position: Int = layoutManager.getPosition(snapped)
                if (position != RecyclerView.NO_POSITION && position != categoryPage) {
                    categoryPage = position
                    renderPageDots(categoryPageCount)
                }
            }
        })
        categoryPagerAdapter = pagerAdapter
        categoryPageSnap = snap
    }

    private fun bindCategoryKeys(item: TransactionInboxItem, state: NotificationsUiState): Unit {
        if (item.transactionId == null) {
            return
        }
        val pageSize: Int = resources.getInteger(R.integer.inbox_category_key_max)
        val keys: List<CategoryKeyModel> = InboxUiModels.categoryKeys(item, state, slots = Int.MAX_VALUE)
        val pages: List<List<CategoryKeyModel?>> = InboxUiModels.categoryPages(keys, pageSize)
        categoryPagerAdapter?.submit(pages)
        renderPageDots(pages.size)
    }

    private fun renderPageDots(count: Int): Unit {
        val card = binding?.reviewCard ?: return
        val dots: android.widget.LinearLayout = card.categoryPageDots
        categoryPageCount = count
        categoryPage = categoryPage.coerceIn(0, (count - 1).coerceAtLeast(0))
        dots.isVisible = count > 1
        card.categoryKeyPager.contentDescription = if (count > 1) {
            getString(R.string.inbox_category_page, categoryPage + 1, count)
        } else {
            null
        }
        if (dots.childCount != count) {
            dots.removeAllViews()
            val size: Int = resources.getDimensionPixelSize(R.dimen.comp_bar_thin)
            val gap: Int = resources.getDimensionPixelSize(R.dimen.space_4)
            repeat(count) { index: Int ->
                val dot: View = View(requireContext())
                val params: android.widget.LinearLayout.LayoutParams = android.widget.LinearLayout.LayoutParams(size, size)
                params.topMargin = if (index == 0) 0 else gap
                dot.layoutParams = params
                dot.setBackgroundResource(R.drawable.bg_page_dot)
                dots.addView(dot)
            }
        }
        val current: Int = ContextCompat.getColor(requireContext(), R.color.c_accent_default)
        val other: Int = ContextCompat.getColor(requireContext(), R.color.c_border_subtle)
        for (index in 0 until dots.childCount) {
            dots.getChildAt(index).backgroundTintList =
                ColorStateList.valueOf(if (index == categoryPage) current else other)
        }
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
                    title = getString(R.string.inbox_filter_empty_title),
                    body = getString(R.string.inbox_filter_empty_body),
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
                EmptyStateModel(
                    kind = EmptyStateKind.INBOX_ZERO,
                    title = getString(R.string.inbox_zero_title),
                    body = if (total > 0) {
                        resources.getQuantityString(R.plurals.inbox_zero_sorted, total, total)
                    } else {
                        getString(R.string.notifications_empty_body)
                    },
                    actionLabel = getString(R.string.inbox_zero_see_month, month)
                )
            }
        }
        viewBinding.emptyState.bind(model)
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
        val more: Chip = inflateFilterChip(group)
        more.id = R.id.inbox_filter_more_chip
        more.text = getString(R.string.inbox_filter_more)
        more.isCheckable = false
        more.setOnClickListener { showInboxFilterSheet() }
        group.addView(more)
        if (state.filter.isActive) {
            val clear: Chip = inflateFilterChip(group)
            clear.text = getString(R.string.inbox_filter_clear)
            clear.isCheckable = false
            clear.setOnClickListener { viewModel.onEvent(NotificationsEvent.ClearFilters) }
            group.addView(clear)
        }
    }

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

    private fun showCategoryCreateDialog(): Unit {
        val sheet: BottomSheetDialog = BottomSheetDialog(
            requireContext(),
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        val dialogBinding: DialogCategoryPickBinding = DialogCategoryPickBinding.inflate(layoutInflater)
        sheet.setContentView(dialogBinding.root)
        val state: NotificationsUiState = viewModel.uiState.value
        val item: TransactionInboxItem? = state.currentReviewItem
        val transactionId: String? = item?.transactionId
        val merchant: String? = item?.merchantName?.takeIf { name: String -> name.isNotBlank() }
        val amount: String? = item?.amountMinor?.let { minor: Long ->
            MoneyFormats.formatAbsolute(minor, item.currencyCode ?: "INR")
        }
        dialogBinding.categorySheetSubtitle.text = if (merchant != null && amount != null) {
            getString(R.string.inbox_category_sheet_subtitle, merchant, amount)
        } else {
            getString(R.string.inbox_category_sheet_subtitle_plain)
        }
        val selectedId: String? = item?.let { row: TransactionInboxItem -> state.categoryIdFor(row) }
        fun refreshMatches(): Unit {
            val query: String = dialogBinding.categoryNameInput.text?.toString().orEmpty()
            val trimmed: String = InboxUiModels.titleCase(query)
            dialogBinding.categorySearchClear.isVisible = query.isNotEmpty()
            val matches: List<LedgerCategory> = CategoryLabelMatch.containing(state.rankedCategories, query)
            val showEmpty: Boolean = trimmed.isNotEmpty() && matches.isEmpty()
            dialogBinding.categoryPickScroll.isVisible = !showEmpty
            dialogBinding.categoryPickEmpty.isVisible = showEmpty
            if (showEmpty) {
                dialogBinding.categoryPickEmptyTitle.text = getString(R.string.inbox_category_no_match, query.trim())
                dialogBinding.categoryPickCreateMatch.text = getString(R.string.inbox_category_create_named, trimmed)
                dialogBinding.categoryPickCreateMatch.setOnClickListener {
                    viewModel.onEvent(NotificationsEvent.CreateCategory(trimmed, EmojiSuggester.suggest(trimmed), isEmojiPicked = false))
                    sheet.dismiss()
                }
            }
            // ponytail: categories stay a short catalog, so rows are built in a LinearLayout. Upgrade path is a RecyclerView if the catalog grows past a screen.
            dialogBinding.categoryMatchList.removeAllViews()
            if (!showEmpty) {
                matches.forEach { category: LedgerCategory ->
                    dialogBinding.categoryMatchList.addView(
                        categoryPickRow(category, category.id == selectedId) {
                            if (transactionId != null) {
                                viewModel.onEvent(NotificationsEvent.SelectCategory(transactionId, category.id))
                            }
                            sheet.dismiss()
                        }
                    )
                }
                dialogBinding.categoryMatchList.addView(categoryCreateRow {
                    sheet.dismiss()
                    showCategoryDialog(category = null, prefill = trimmed)
                })
            }
        }
        refreshMatches()
        dialogBinding.categoryNameInput.doAfterTextChanged { refreshMatches() }
        dialogBinding.categorySearchClear.setOnClickListener {
            dialogBinding.categoryNameInput.text?.clear()
        }
        dialogBinding.categorySheetClose.setOnClickListener { sheet.dismiss() }
        sheet.setOnShowListener { dialogBinding.categoryNameInput.requestFocus() }
        sheet.show()
    }

    private fun categoryPickRow(
        category: LedgerCategory,
        isSelected: Boolean,
        onClick: () -> Unit
    ): View {
        val row: ItemCategoryPickRowBinding = ItemCategoryPickRowBinding.inflate(layoutInflater)
        CategoryVisuals.bindTile(
            tile = row.categoryPickTile,
            icon = row.categoryPickIcon,
            emojiView = row.categoryPickEmoji,
            visual = CategoryVisuals.forId(category.id),
            emoji = category.emoji.takeUnless { category.isBuiltIn }
        )
        row.categoryPickLabel.text = category.label
        val accent: Int = ContextCompat.getColor(requireContext(), R.color.c_accent_default)
        if (isSelected) {
            row.categoryPickCard.setCardBackgroundColor(
                ContextCompat.getColor(requireContext(), R.color.c_accent_subtle)
            )
            row.categoryPickCard.strokeWidth = resources.getDimensionPixelSize(R.dimen.comp_stroke_focus)
            row.categoryPickCard.strokeColor = accent
            row.categoryPickLabel.setTextColor(
                ContextCompat.getColor(requireContext(), R.color.c_accent_on_subtle)
            )
            row.categoryPickMark.setImageResource(R.drawable.ic_check)
            row.categoryPickMark.imageTintList = ColorStateList.valueOf(accent)
        }
        row.categoryPickCard.setOnClickListener { onClick() }
        return row.root
    }

    private fun categoryCreateRow(onClick: () -> Unit): View {
        val row: ItemCategoryPickRowBinding = ItemCategoryPickRowBinding.inflate(layoutInflater)
        row.categoryPickIcon.setImageResource(R.drawable.ic_plus)
        val accent: Int = ContextCompat.getColor(requireContext(), R.color.c_accent_default)
        row.categoryPickIcon.imageTintList = ColorStateList.valueOf(accent)
        row.categoryPickTile.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(requireContext(), R.color.c_accent_subtle)
        )
        row.categoryPickLabel.setText(R.string.inbox_category_create_row)
        row.categoryPickLabel.setTextColor(accent)
        row.categoryPickMark.isVisible = false
        row.categoryPickCard.setOnClickListener { onClick() }
        return row.root
    }

    /** Create (category == null) selects the new category; filing still waits for Approve. Built-ins edit the name only. */
    private fun showCategoryDialog(category: LedgerCategory?, prefill: String): Unit {
        val dialogBinding: DialogCategoryLabelBinding = DialogCategoryLabelBinding.inflate(layoutInflater)
        val showsEmoji: Boolean = category?.isBuiltIn != true
        val options: Array<String> = resources.getStringArray(R.array.category_emoji_options)
        val names: Array<String> = resources.getStringArray(R.array.category_emoji_option_names)
        var emoji: String = category?.emoji ?: EmojiSuggester.suggest(category?.label ?: prefill)
        var isEmojiPicked: Boolean = category?.emoji != null
        dialogBinding.categoryLabelBody.isVisible = category == null
        dialogBinding.categoryNameLayout.helperText = getString(R.string.inbox_category_name_help)
        dialogBinding.categoryNameInput.setText(category?.label ?: prefill)
        dialogBinding.categoryEmojiSection.isVisible = showsEmoji
        dialogBinding.categoryEmojiPreview.isSelected = true
        fun renderEmoji(): Unit {
            dialogBinding.categoryEmojiPreview.text = emoji
            options.forEachIndexed { index: Int, option: String ->
                dialogBinding.categoryEmojiGrid.getChildAt(index).isSelected = option == emoji
            }
        }
        fun pickEmoji(value: String): Unit {
            emoji = value
            isEmojiPicked = true
            renderEmoji()
        }
        options.forEachIndexed { index: Int, option: String ->
            dialogBinding.categoryEmojiGrid.addView(emojiOption(option, names[index]) { pickEmoji(option) })
        }
        renderEmoji()
        dialogBinding.categoryNameInput.doAfterTextChanged { text ->
            if (!isEmojiPicked) {
                emoji = EmojiSuggester.suggest(text?.toString().orEmpty())
                renderEmoji()
            }
        }
        dialogBinding.categoryEmojiKeyboardButton.setOnClickListener {
            dialogBinding.categoryEmojiInputLayout.isVisible = true
            dialogBinding.categoryEmojiInput.requestFocus()
            ViewCompat.getWindowInsetsController(dialogBinding.categoryEmojiInput)
                ?.show(androidx.core.view.WindowInsetsCompat.Type.ime())
        }
        dialogBinding.categoryEmojiInput.doAfterTextChanged { text ->
            val typed: String = text?.toString().orEmpty()
            val valid: String? = runCatching { CategoryEmoji.normalize(typed, isBuiltIn = false) }.getOrNull()
            dialogBinding.categoryEmojiInputLayout.error = if (typed.isNotBlank() && valid == null) {
                getString(R.string.inbox_category_emoji_invalid)
            } else {
                null
            }
            valid?.let { value: String -> pickEmoji(value) }
        }
        val builder: MaterialAlertDialogBuilder = MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (category == null) R.string.inbox_category_create_title else R.string.inbox_category_edit_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(if (category == null) R.string.inbox_category_create else R.string.inbox_category_save) { _, _ ->
                val label: String = dialogBinding.categoryNameInput.text?.toString().orEmpty()
                val chosen: String? = emoji.takeIf { showsEmoji }
                viewModel.onEvent(
                    if (category == null) {
                        NotificationsEvent.CreateCategory(label, chosen, isEmojiPicked)
                    } else {
                        NotificationsEvent.UpdateCategory(category.id, label, chosen)
                    }
                )
            }
        if (category != null) {
            builder.setNeutralButton(R.string.inbox_category_delete) { _, _ -> showCategoryDeleteConfirm(category) }
        }
        builder.show()
    }

    private fun emojiOption(emoji: String, name: String, onClick: () -> Unit): View {
        val size: Int = resources.getDimensionPixelSize(R.dimen.size_touch_min)
        val gap: Int = resources.getDimensionPixelSize(R.dimen.space_2)
        val cell: android.widget.TextView = android.widget.TextView(requireContext())
        cell.text = emoji
        cell.gravity = android.view.Gravity.CENTER
        cell.setTextAppearance(R.style.TextAppearance_Ftracker_Title_M)
        cell.setTextColor(ContextCompat.getColor(requireContext(), R.color.c_text_primary))
        cell.setBackgroundResource(R.drawable.bg_category_emoji_option)
        cell.contentDescription = name
        cell.isClickable = true
        cell.isFocusable = true
        requireContext().withStyledAttributes(attrs = intArrayOf(android.R.attr.selectableItemBackground)) {
            cell.foreground = getDrawable(0)
        }
        val params: GridLayout.LayoutParams = GridLayout.LayoutParams()
        params.width = size
        params.height = size
        params.setMargins(0, 0, gap, gap)
        cell.layoutParams = params
        cell.setOnClickListener { view: View ->
            HapticFeedbacks.performClick(view)
            onClick()
        }
        return cell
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
            is NotificationsEffect.PromptCreditLimit -> showCreditLimitDialog(effect)
            is NotificationsEffect.CreditLimitSaved -> {
                creditLimitCommitted = true
                creditLimitDialog?.dismiss()
                creditLimitDialog = null
                creditLimitBinding = null
            }
            is NotificationsEffect.CreditLimitFailed -> showCreditLimitFailure(effect.messageResId)
            is NotificationsEffect.ShowMessage -> showSnackbar(getString(effect.messageResId))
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
        val params: ViewGroup.MarginLayoutParams = viewBinding.inboxToast.layoutParams as ViewGroup.MarginLayoutParams
        val gap: Int = resources.getDimensionPixelSize(R.dimen.space_8)
        val fallback: Int = resources.getDimensionPixelSize(R.dimen.space_16)
        if (viewBinding.reviewContainer.isVisible) {
            val actionRow: View = viewBinding.reviewCard.actionRow
            val rect: Rect = Rect()
            actionRow.getDrawingRect(rect)
            viewBinding.root.offsetDescendantRectToMyCoords(actionRow, rect)
            params.bottomMargin = viewBinding.root.height - rect.top + gap
        } else {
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

    private fun showEditDialog(item: TransactionInboxItem): Unit {
        EditTransactionDialog.show(
            fragment = this,
            item = item.copy(
                categoryId = viewModel.uiState.value.pendingCategoryByTransactionId[item.transactionId]
                    ?: item.categoryId
            ),
            accounts = viewModel.uiState.value.accounts,
            categories = viewModel.uiState.value.categories,
            onSave = { update ->
                viewModel.onEvent(NotificationsEvent.EditAndApprove(update))
            }
        )
    }

    private companion object {
        private const val KEY_SESSION_TOTAL: String = "inbox_session_total"
        private const val MAX_SEGMENTS: Int = 12
        private const val CATEGORY_KEY_COLUMNS: Int = 4
    }
}
