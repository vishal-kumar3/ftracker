package com.ftracker.mobile.feature.home.presentation

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.ftracker.mobile.MainActivity
import com.ftracker.mobile.R
import com.ftracker.mobile.core.notifications.CaptureHeartbeat
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.core.ui.PermissionPrompts
import com.ftracker.mobile.core.ui.components.ListRowModel
import com.ftracker.mobile.core.ui.components.ListRowTrailing
import com.ftracker.mobile.core.ui.components.ToastModel
import com.ftracker.mobile.core.ui.components.ToastType
import com.ftracker.mobile.core.ui.components.bindStatus
import com.ftracker.mobile.core.ui.toastTypeFor
import com.ftracker.mobile.databinding.FragmentHomeBinding
import com.ftracker.mobile.feature.accounts.domain.DueGroupId
import com.ftracker.mobile.feature.accounts.domain.DueTimelineItem
import com.ftracker.mobile.feature.accounts.presentation.AccountSheets
import com.ftracker.mobile.feature.accounts.presentation.AccountsEvent
import com.ftracker.mobile.feature.accounts.presentation.AccountsViewModel
import com.ftracker.mobile.feature.accounts.presentation.CardDetailFragment
import com.ftracker.mobile.feature.accounts.presentation.RecordPaymentSheet
import com.ftracker.mobile.feature.home.domain.PeriodSpendComparison
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.time.ZonedDateTime
import java.util.Locale

class HomeFragment : Fragment() {
    private var binding: FragmentHomeBinding? = null
    private val viewModel: HomeViewModel by viewModels()
    private val accountsViewModel: AccountsViewModel by viewModels()
    private var deckAdapter: HomeDeckAdapter? = null
    private var selectedPageKey: String? = null
    private var latestState: HomeUiState = HomeUiState()
    private var isPagerInitialized: Boolean = false
    private var lastPageKeys: List<String> = emptyList()
    private var hasOfferedListenerTrust: Boolean = false
    private val pageChangeCallback: ViewPager2.OnPageChangeCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int): Unit {
            val page: HomeDeckPage? = deckAdapter?.pageAt(position)
            if (page != null) {
                if (selectedPageKey != null && selectedPageKey != page.key && isPagerInitialized) {
                    HapticFeedbacks.performClick(binding?.deckPager ?: return)
                }
                selectedPageKey = page.key
                markSelectedDot(position)
                renderSelectedPage(latestState)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?): Unit {
        super.onCreate(savedInstanceState)
        selectedPageKey = savedInstanceState?.getString(STATE_SELECTED_PAGE)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentHomeBinding = binding!!
        val adapter: HomeDeckAdapter = HomeDeckAdapter(::onDeckPageTap)
        deckAdapter = adapter
        viewBinding.deckPager.adapter = adapter
        viewBinding.deckPager.offscreenPageLimit = 1
        val pagerRecyclerView: RecyclerView = viewBinding.deckPager.getChildAt(0) as RecyclerView
        pagerRecyclerView.clipToPadding = false
        pagerRecyclerView.clipChildren = false
        viewBinding.deckPager.setPageTransformer { page: View, position: Float ->
            val scale: Float = if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                0.9f + (1f - kotlin.math.abs(position).coerceAtMost(1f)) * 0.1f
            } else {
                1f
            }
            page.scaleX = scale
            page.scaleY = scale
            page.alpha = if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                0.75f + (1f - kotlin.math.abs(position).coerceAtMost(1f)) * 0.25f
            } else {
                1f
            }
        }
        viewBinding.deckPager.registerOnPageChangeCallback(pageChangeCallback)
        viewBinding.captureButton.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            if (!viewModel.uiState.value.isListenerEnabled) {
                showListenerTrustDialog()
            } else {
                findNavController().navigate(R.id.action_global_settings)
            }
        }
        viewBinding.searchButton.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            findNavController().navigate(R.id.action_global_spends)
        }
        viewBinding.firstRunCapture.setOnClickListener { button: View ->
            HapticFeedbacks.performConfirm(button)
            showListenerTrustDialog()
        }
        viewBinding.captureNoticeAction.setOnClickListener { button: View ->
            HapticFeedbacks.performConfirm(button)
            showListenerTrustDialog()
        }
        viewBinding.firstRunAddAccount.setOnClickListener { button: View ->
            HapticFeedbacks.performConfirm(button)
            showAddAccount()
        }
        viewBinding.firstRunCashSpend.setOnClickListener { row: View ->
            HapticFeedbacks.performConfirm(row)
            findNavController().navigate(R.id.action_global_add)
        }
        viewBinding.billsRow.setOnClickListener { row: View ->
            HapticFeedbacks.performClick(row)
            showBillsSheet()
        }
        viewBinding.pendingRow.setOnClickListener { row: View ->
            HapticFeedbacks.performClick(row)
            findNavController().navigate(R.id.action_global_notifications)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state: HomeUiState -> render(state) }
                }
                launch {
                    viewModel.effects.collect { effect: HomeEffect -> handleEffect(effect) }
                }
            }
        }
    }

    override fun onResume(): Unit {
        super.onResume()
        viewModel.onEvent(HomeEvent.RefreshListenerStatus)
    }

    override fun onSaveInstanceState(outState: Bundle): Unit {
        val page: HomeDeckPage? = deckAdapter?.pageAt(binding?.deckPager?.currentItem ?: 0)
        outState.putString(STATE_SELECTED_PAGE, page?.key ?: selectedPageKey)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroyView(): Unit {
        binding?.deckPager?.unregisterOnPageChangeCallback(pageChangeCallback)
        binding?.deckPager?.adapter = null
        binding?.homeToast?.dismiss()
        isPagerInitialized = false
        lastPageKeys = emptyList()
        deckAdapter = null
        binding = null
        super.onDestroyView()
    }

    private fun render(state: HomeUiState): Unit {
        val viewBinding: FragmentHomeBinding = binding ?: return
        latestState = state
        val isFirstRun: Boolean = HomeAttention.isFirstRun(state)
        val isLoaded: Boolean = state.periodSpend != null
        viewBinding.homeGreeting.text = greeting(state.nowEpochMs)
        renderHeader(viewBinding, state)
        viewBinding.homeLoading.isVisible = !isLoaded
        viewBinding.firstRunGroup.isVisible = isLoaded && isFirstRun
        viewBinding.deckGroup.isVisible = isLoaded && !isFirstRun
        viewBinding.captureNotice.isVisible = isLoaded && !isFirstRun &&
            (!state.isListenerEnabled || !state.isCaptureLikelyAlive)
        renderDeck(state, isFirstRun)
        (activity as? MainActivity)?.updateInboxBadge(state.pendingCount)
        markTrustSeenWhenAlreadyGranted(state)
    }

    private fun renderHeader(viewBinding: FragmentHomeBinding, state: HomeUiState): Unit {
        val openBills: List<DueTimelineItem> = state.dueTimelineItems.filter { item -> item.outstandingMinor > 0L }
        val dueTotal: Long = openBills.sumOf { item -> item.outstandingMinor }
        val dueAccountCount: Int = openBills.mapNotNull { item -> item.account?.id }.distinct().size
        viewBinding.homeSubtitle.text = if (dueTotal > 0L) {
            resources.getQuantityString(
                R.plurals.home_deck_header_due,
                dueAccountCount,
                MoneyFormats.formatAbsolute(dueTotal, "INR"),
                dueAccountCount
            )
        } else if (HomeAttention.showsAllClear(state)) {
            getString(R.string.home_attention_clear)
        } else {
            getString(R.string.home_on_this_phone)
        }
        val isCaptureIssue: Boolean = !state.isListenerEnabled || !state.isCaptureLikelyAlive
        viewBinding.captureButton.contentDescription = getString(
            if (!state.isListenerEnabled) R.string.home_capture_status_off else
                if (!state.isCaptureLikelyAlive) R.string.home_capture_status_paused else R.string.home_capture_settings
        )
        viewBinding.captureButton.setIconResource(
            if (isCaptureIssue) R.drawable.ic_bell else R.drawable.ic_v3_smartphone
        )
        viewBinding.homeCaptureOffSlash.isVisible = isCaptureIssue
        viewBinding.captureButton.iconTint = ColorStateList.valueOf(
            ContextCompat.getColor(
                requireContext(),
                if (isCaptureIssue) R.color.c_status_warning else R.color.c_text_primary
            )
        )
        if (isCaptureIssue) {
            viewBinding.captureNoticeText.text = getString(
                if (!state.isListenerEnabled) R.string.home_capture_status_off else R.string.home_capture_status_paused
            )
            viewBinding.captureNoticeText.compoundDrawableTintList = ColorStateList.valueOf(
                ContextCompat.getColor(requireContext(), R.color.c_status_warning)
            )
            viewBinding.captureNoticeText.setCompoundDrawablesRelativeWithIntrinsicBounds(
                R.drawable.ic_bell,
                0,
                0,
                0
            )
        }
    }

    private fun renderDeck(state: HomeUiState, isFirstRun: Boolean): Unit {
        val viewBinding: FragmentHomeBinding = binding ?: return
        val pages: List<HomeDeckPage> = HomeUiModels.deckPages(
            state.accounts.map { account ->
                HomeDeckAccount(
                    id = account.id,
                    isApproved = account.isApproved,
                    isArchived = account.isArchived,
                    kind = account.kind
                )
            }
        )
        val keys: List<String> = pages.map { page -> page.key }
        deckAdapter?.submit(pages, state)
        if (isFirstRun || state.periodSpend == null) {
            renderPageDots(pages, 0)
            return
        }
        if (!isPagerInitialized) {
            val restoredIndex: Int = deckAdapter?.indexOfKey(selectedPageKey) ?: -1
            val index: Int = if (restoredIndex >= 0) {
                restoredIndex
            } else {
                HomeUiModels.initialDeckPageIndex(pages, state.mostUrgentAccountId)
            }
            selectedPageKey = pages.getOrNull(index)?.key
            isPagerInitialized = true
            viewBinding.deckPager.setCurrentItem(index, false)
        } else if (lastPageKeys != keys) {
            val preservedIndex: Int = deckAdapter?.indexOfKey(selectedPageKey) ?: -1
            val index: Int = if (preservedIndex >= 0) {
                preservedIndex
            } else {
                HomeUiModels.initialDeckPageIndex(pages, state.mostUrgentAccountId)
            }
            selectedPageKey = pages.getOrNull(index)?.key
            viewBinding.deckPager.setCurrentItem(index, false)
        }
        lastPageKeys = keys
        renderPageDots(pages, viewBinding.deckPager.currentItem)
        renderSelectedPage(state)
    }

    private fun renderSelectedPage(state: HomeUiState): Unit {
        val viewBinding: FragmentHomeBinding = binding ?: return
        if (!viewBinding.deckGroup.isVisible || state.periodSpend == null) {
            return
        }
        val page: HomeDeckPage = deckAdapter?.pageAt(viewBinding.deckPager.currentItem) ?: return
        val dueItems: List<DueTimelineItem> = state.dueTimelineItems.filter { item -> item.outstandingMinor > 0L }
        val pendingCount: Int = state.pendingCount
        viewBinding.deckAmount.isVisible = page.type != HomeDeckPageType.ADD_ACCOUNT
        viewBinding.deckAmountLabel.isVisible = page.type != HomeDeckPageType.ADD_ACCOUNT
        viewBinding.deckAmountDetail.isVisible = page.type != HomeDeckPageType.ADD_ACCOUNT
        viewBinding.pendingRow.isVisible = pendingCount > 0 && page.type != HomeDeckPageType.ADD_ACCOUNT
        if (viewBinding.pendingRow.isVisible) {
            viewBinding.pendingRow.bind(
                ListRowModel(
                    title = getString(R.string.home_deck_pending, pendingCount),
                    subtitle = getString(R.string.home_needs_inbox_body),
                    iconRes = R.drawable.ic_inbox,
                    trailing = ListRowTrailing.CHEVRON
                )
            )
        }
        viewBinding.billsRow.isVisible = dueItems.isNotEmpty() && page.type != HomeDeckPageType.ADD_ACCOUNT
        if (viewBinding.billsRow.isVisible) {
            val amountMinor: Long = dueItems.sumOf { item -> item.outstandingMinor }
            viewBinding.billsRow.bind(
                ListRowModel(
                    title = getString(R.string.home_deck_all_bills, dueItems.size),
                    subtitle = MoneyFormats.formatAbsolute(amountMinor, "INR"),
                    iconRes = R.drawable.ic_receipt,
                    trailing = ListRowTrailing.CHEVRON
                )
            )
        }
        viewBinding.allClearText.isVisible = HomeAttention.showsAllClear(state) &&
            page.type != HomeDeckPageType.ADD_ACCOUNT
        when (page.type) {
            HomeDeckPageType.MONTH -> bindMonthPage(viewBinding, state)
            HomeDeckPageType.ACCOUNT -> bindAccountPage(viewBinding, state, page.accountId, dueItems)
            HomeDeckPageType.ADD_ACCOUNT -> bindAddAccountPage(viewBinding)
        }
        val count: Int = deckAdapter?.itemCount ?: 0
        viewBinding.deckPager.contentDescription = getString(
            R.string.home_deck_page_position,
            viewBinding.deckPager.currentItem + 1,
            count
        )
    }

    private fun bindMonthPage(viewBinding: FragmentHomeBinding, state: HomeUiState): Unit {
        val summary = state.periodSpend ?: return
        viewBinding.deckAmount.text = MoneyFormats.formatAbsolute(summary.spendMinor, "INR")
        viewBinding.deckAmountLabel.text = getString(R.string.home_deck_period_spent, summary.monthLabel)
        val comparison: String? = when (summary.comparison) {
            PeriodSpendComparison.BUDGET -> summary.comparisonMinor?.let { amount ->
                getString(R.string.home_deck_budget, MoneyFormats.formatAbsolute(amount, "INR"))
            }
            PeriodSpendComparison.AVAILABLE -> summary.comparisonMinor?.let { amount ->
                getString(R.string.home_deck_available, MoneyFormats.formatAbsolute(amount, "INR"))
            }
            PeriodSpendComparison.NONE -> null
        }
        viewBinding.deckAmountDetail.text = comparison.orEmpty()
        viewBinding.deckAmountDetail.isVisible = !comparison.isNullOrBlank()
        viewBinding.deckPrimaryAction.text = getString(R.string.home_deck_see_month)
        viewBinding.deckPrimaryAction.contentDescription = getString(R.string.home_deck_see_month)
        viewBinding.deckPrimaryAction.setOnClickListener { button: View ->
            HapticFeedbacks.performConfirm(button)
            findNavController().navigate(R.id.action_global_month)
        }
    }

    private fun bindAccountPage(
        viewBinding: FragmentHomeBinding,
        state: HomeUiState,
        accountId: String?,
        dueItems: List<DueTimelineItem>
    ): Unit {
        val account = state.accounts.firstOrNull { row -> row.id == accountId } ?: return
        val dueItem: DueTimelineItem? = dueItems.filter { item -> item.account?.id == account.id }
            .minByOrNull { item -> item.statement.dueDateEpochMs }
        val amountMinor: Long = dueItem?.outstandingMinor ?: state.accountSpendMinor[account.id] ?: 0L
        viewBinding.deckAmount.text = MoneyFormats.formatAbsolute(amountMinor, account.currencyCode)
        viewBinding.deckAmountLabel.text = if (dueItem != null) {
            getString(R.string.home_deck_due_amount)
        } else {
            getString(R.string.home_deck_spent_from, account.displayName, state.periodName)
        }
        viewBinding.deckAmountDetail.text = dueItem?.let { item -> dueDateDetail(item, state.nowEpochMs) }.orEmpty()
        viewBinding.deckAmountDetail.isVisible = dueItem != null
        viewBinding.deckPrimaryAction.text = getString(
            if (dueItem != null) R.string.home_deck_paid_bill else R.string.home_deck_open_account
        )
        viewBinding.deckPrimaryAction.contentDescription = viewBinding.deckPrimaryAction.text
        viewBinding.deckPrimaryAction.setOnClickListener { button: View ->
            HapticFeedbacks.performConfirm(button)
            if (dueItem != null) {
                showRecordPayment(dueItem.statement.id)
            } else {
                openAccount(account.id)
            }
        }
    }

    private fun bindAddAccountPage(viewBinding: FragmentHomeBinding): Unit {
        viewBinding.deckAmount.text = ""
        viewBinding.deckAmountLabel.text = ""
        viewBinding.deckAmountDetail.text = ""
        viewBinding.deckPrimaryAction.text = getString(R.string.home_add_account)
        viewBinding.deckPrimaryAction.contentDescription = getString(R.string.home_add_account)
        viewBinding.deckPrimaryAction.setOnClickListener { button: View ->
            HapticFeedbacks.performConfirm(button)
            showAddAccount()
        }
    }

    private fun renderPageDots(pages: List<HomeDeckPage>, selectedIndex: Int): Unit {
        val viewBinding: FragmentHomeBinding = binding ?: return
        val dots: LinearLayout = viewBinding.deckDots
        dots.removeAllViews()
        dots.isVisible = pages.size > 1
        for (index: Int in pages.indices) {
            val dot: TextView = TextView(requireContext())
            dot.setTextAppearance(R.style.TextAppearance_Ftracker_Title_S)
            dot.contentDescription = getString(R.string.home_deck_page_position, index + 1, pages.size)
            dot.isClickable = true
            dot.isFocusable = true
            dot.setOnClickListener { view: View ->
                HapticFeedbacks.performClick(view)
                viewBinding.deckPager.setCurrentItem(index, android.animation.ValueAnimator.areAnimatorsEnabled())
            }
            val params: LinearLayout.LayoutParams = LinearLayout.LayoutParams(
                resources.getDimensionPixelSize(R.dimen.size_touch_min),
                resources.getDimensionPixelSize(R.dimen.size_touch_min)
            )
            dot.gravity = android.view.Gravity.CENTER
            dots.addView(dot, params)
        }
        markSelectedDot(selectedIndex)
        ViewCompat.setScreenReaderFocusable(dots, false)
    }

    private fun markSelectedDot(selectedIndex: Int): Unit {
        val dots: LinearLayout = binding?.deckDots ?: return
        for (index: Int in 0 until dots.childCount) {
            val dot: TextView = dots.getChildAt(index) as TextView
            val isSelected: Boolean = index == selectedIndex
            dot.text = if (isSelected) "●" else "○"
            dot.isSelected = isSelected
            dot.setTextColor(
                ContextCompat.getColor(
                    requireContext(),
                    if (isSelected) R.color.c_accent_default else R.color.c_text_tertiary
                )
            )
        }
    }

    private fun onDeckPageTap(page: HomeDeckPage): Unit {
        HapticFeedbacks.performClick(binding?.deckPager ?: return)
        when (page.type) {
            HomeDeckPageType.MONTH -> findNavController().navigate(R.id.action_global_month)
            HomeDeckPageType.ACCOUNT -> page.accountId?.let { accountId -> openAccount(accountId) }
            HomeDeckPageType.ADD_ACCOUNT -> showAddAccount()
        }
    }

    private fun openAccount(accountId: String): Unit {
        findNavController().navigate(
            R.id.action_global_cardDetail,
            CardDetailFragment.args(accountId)
        )
    }

    private fun showAddAccount(): Unit {
        AccountSheets.showAddDialog(this) { event: AccountsEvent -> accountsViewModel.onEvent(event) }
    }

    private fun showRecordPayment(statementId: String): Unit {
        RecordPaymentSheet.show(parentFragmentManager, statementId)
    }

    private fun showBillsSheet(): Unit {
        val items: List<DueTimelineItem> = latestState.dueTimelineItems
            .filter { item -> item.outstandingMinor > 0L }
        val dialog: BottomSheetDialog = BottomSheetDialog(requireContext(), R.style.ThemeOverlay_Ftracker_BottomSheetDialog)
        val content: LinearLayout = LinearLayout(requireContext())
        content.orientation = LinearLayout.VERTICAL
        val padding: Int = resources.getDimensionPixelSize(R.dimen.space_20)
        content.setPadding(padding, padding, padding, resources.getDimensionPixelSize(R.dimen.space_32))
        val title: TextView = sheetText(getString(R.string.home_bills_sheet_title), R.style.TextAppearance_Ftracker_Title_M, R.color.c_text_primary)
        ViewCompat.setAccessibilityHeading(title, true)
        content.addView(title)
        val dueTotal: Long = items.sumOf { item -> item.outstandingMinor }
        val note: TextView = sheetText(
            getString(R.string.home_bills_sheet_note, MoneyFormats.formatAbsolute(dueTotal, "INR")),
            R.style.TextAppearance_Ftracker_Body_S,
            R.color.c_text_secondary
        )
        content.addView(note, sheetParams(topMargin = resources.getDimensionPixelSize(R.dimen.space_8)))
        val grouped: List<Pair<DueGroupId, List<DueTimelineItem>>> = listOf(
            DueGroupId.OVERDUE,
            DueGroupId.DUE_SOON,
            DueGroupId.LATER
        ).mapNotNull { groupId ->
            val groupItems: List<DueTimelineItem> = items.filter { item -> item.group == groupId }
            groupItems.takeIf { list -> list.isNotEmpty() }?.let { list -> groupId to list }
        }
        for ((groupId, groupItems) in grouped) {
            val labelRes: Int = when (groupId) {
                DueGroupId.OVERDUE -> R.string.home_bills_overdue
                DueGroupId.DUE_SOON -> R.string.home_bills_due_soon
                DueGroupId.LATER -> R.string.home_bills_later
                DueGroupId.PAID -> continue
            }
            val heading: TextView = sheetText(getString(labelRes), R.style.TextAppearance_Ftracker_Title_S, R.color.c_text_primary)
            ViewCompat.setAccessibilityHeading(heading, true)
            content.addView(heading, sheetParams(topMargin = resources.getDimensionPixelSize(R.dimen.space_20)))
            for (item in groupItems) {
                content.addView(dueItemView(item, dialog))
            }
        }
        if (items.isEmpty()) {
            content.addView(
                sheetText(getString(R.string.home_bills_empty), R.style.TextAppearance_Ftracker_Body_M, R.color.c_text_secondary),
                sheetParams(topMargin = resources.getDimensionPixelSize(R.dimen.space_16))
            )
        }
        val close: com.google.android.material.button.MaterialButton =
            com.google.android.material.button.MaterialButton(requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
        close.text = getString(R.string.home_close_bills)
        close.setOnClickListener { dialog.dismiss() }
        content.addView(close, sheetParams(topMargin = resources.getDimensionPixelSize(R.dimen.space_16)))
        val scroll: ScrollView = ScrollView(requireContext())
        scroll.addView(content)
        dialog.setContentView(scroll)
        dialog.show()
    }

    private fun dueItemView(item: DueTimelineItem, dialog: BottomSheetDialog): View {
        val row: LinearLayout = LinearLayout(requireContext())
        row.orientation = LinearLayout.VERTICAL
        row.isClickable = true
        row.isFocusable = true
        row.minimumHeight = resources.getDimensionPixelSize(R.dimen.size_touch_min)
        row.setPadding(0, resources.getDimensionPixelSize(R.dimen.space_12), 0, resources.getDimensionPixelSize(R.dimen.space_12))
        val accountName: String = item.account?.displayName.orEmpty()
        val dueDate: String = formatDate(item.statement.dueDateEpochMs)
        val title: TextView = sheetText(accountName, R.style.TextAppearance_Ftracker_Label_L, R.color.c_text_primary)
        row.addView(title)
        val subtitle: TextView = sheetText(
            getString(
                if (item.group == DueGroupId.OVERDUE) R.string.home_due_overdue_from_account else R.string.home_due_from_account,
                MoneyFormats.formatAbsolute(item.outstandingMinor, item.account?.currencyCode ?: "INR"),
                dueDate
            ),
            R.style.TextAppearance_Ftracker_Body_S,
            R.color.c_text_secondary
        )
        row.addView(subtitle)
        row.contentDescription = "$accountName, ${subtitle.text}"
        row.setOnClickListener { view: View ->
            HapticFeedbacks.performClick(view)
            dialog.dismiss()
            findNavController().navigate(R.id.action_global_accounts)
        }
        return row
    }

    private fun sheetText(text: String, appearance: Int, colorRes: Int): TextView {
        return TextView(requireContext()).apply {
            setTextAppearance(appearance)
            setTextColor(ContextCompat.getColor(requireContext(), colorRes))
            this.text = text
        }
    }

    private fun sheetParams(topMargin: Int): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            this.topMargin = topMargin
        }
    }

    private fun dueDateDetail(item: DueTimelineItem, nowEpochMs: Long): String {
        val date: java.time.LocalDate = Instant.ofEpochMilli(item.statement.dueDateEpochMs)
            .atZone(SpendPeriod.IST)
            .toLocalDate()
        val today: java.time.LocalDate = SpendPeriod.istDate(nowEpochMs)
        return if (item.group == DueGroupId.OVERDUE) {
            val days: Int = ChronoUnit.DAYS.between(date, today).toInt().coerceAtLeast(1)
            resources.getQuantityString(R.plurals.home_deck_overdue_days, days, days)
        } else {
            getString(R.string.home_deck_due_date, formatDate(item.statement.dueDateEpochMs))
        }
    }

    private fun formatDate(epochMs: Long): String {
        return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(Locale.getDefault())
            .withZone(SpendPeriod.IST)
            .format(Instant.ofEpochMilli(epochMs))
    }

    private fun greeting(nowEpochMs: Long): String {
        val now: ZonedDateTime = Instant.ofEpochMilli(nowEpochMs.takeIf { value -> value > 0L } ?: System.currentTimeMillis())
            .atZone(SpendPeriod.IST)
        val hour: Int = now.hour
        val weekday: String = now.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
        return getString(
            when {
                hour < 12 -> R.string.home_greeting_morning
                hour < 17 -> R.string.home_greeting_afternoon
                else -> R.string.home_greeting_evening
            },
            weekday
        )
    }

    private fun handleEffect(effect: HomeEffect): Unit {
        when (effect) {
            is HomeEffect.OpenIntent -> startActivity(effect.intent)
            is HomeEffect.ShowUndo -> showToast(
                ToastModel(ToastType.UNDO, getString(effect.messageResId), getString(R.string.action_undo))
            ) { viewModel.onEvent(effect.undo) }
            is HomeEffect.ShowMessage -> showToast(
                ToastModel(toastTypeFor(getString(effect.messageResId), null), getString(effect.messageResId), null),
                null
            )
            HomeEffect.OpenInbox -> findNavController().navigate(R.id.action_global_notifications)
            HomeEffect.OpenAccounts -> findNavController().navigate(R.id.action_global_accounts)
        }
    }

    private fun showToast(model: ToastModel, onAction: (() -> Unit)?): Unit {
        (activity as? MainActivity)?.dismissFeedbackToast()
        binding?.homeToast?.show(model, onAction)
    }

    private fun markTrustSeenWhenAlreadyGranted(state: HomeUiState): Unit {
        if (hasOfferedListenerTrust || !state.isListenerEnabled || !isAdded) {
            return
        }
        hasOfferedListenerTrust = true
        if (!CaptureHeartbeat.hasSeenListenerTrust(requireContext())) {
            CaptureHeartbeat.markListenerTrustSeen(requireContext())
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
                viewModel.onEvent(HomeEvent.OpenListenerSettings)
            }
        )
    }

    companion object {
        private const val STATE_SELECTED_PAGE: String = "home.selectedDeckPage"
    }
}
