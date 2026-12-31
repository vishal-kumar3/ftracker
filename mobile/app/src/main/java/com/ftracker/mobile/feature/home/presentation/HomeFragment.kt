package com.ftracker.mobile.feature.home.presentation

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.GestureDetector
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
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
import com.ftracker.mobile.core.ui.PermissionPrompts
import com.ftracker.mobile.core.ui.components.ToastModel
import com.ftracker.mobile.core.ui.components.ToastType
import com.ftracker.mobile.core.ui.toastTypeFor
import com.ftracker.mobile.databinding.FragmentHomeBinding
import com.ftracker.mobile.feature.accounts.domain.DueTimelineItem
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.ftracker.mobile.feature.accounts.presentation.AccountSheets
import com.ftracker.mobile.feature.accounts.presentation.AccountsEvent
import com.ftracker.mobile.feature.accounts.presentation.AccountsViewModel
import com.ftracker.mobile.feature.accounts.presentation.BillsSheet
import com.ftracker.mobile.feature.accounts.presentation.CardDetailFragment
import com.ftracker.mobile.feature.accounts.presentation.RecordPaymentSheet
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.ZonedDateTime
import java.util.Locale
import kotlin.math.abs

class HomeFragment : Fragment(), HomeNavigation {
    private var binding: FragmentHomeBinding? = null
    private val viewModel: HomeViewModel by viewModels()
    private val accountsViewModel: AccountsViewModel by viewModels()
    private var deckAdapter: HomeDeckAdapter? = null
    private var selectedPageKey: String? = null
    private var latestState: HomeUiState = HomeUiState()
    private var isPagerInitialized: Boolean = false
    private var lastPageKeys: List<String> = emptyList()
    private var hasOfferedListenerTrust: Boolean = false
    private var defaultCaptureTint: ColorStateList? = null
    private val pageChangeCallback: ViewPager2.OnPageChangeCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int): Unit {
            val page: HomeDeckPage? = deckAdapter?.pageAt(position)
            if (page != null) {
                if (selectedPageKey != null && selectedPageKey != page.key && isPagerInitialized) {
                    HapticFeedbacks.performClick(binding?.deckPager ?: return)
                }
                selectedPageKey = page.key
                markSelectedDot(position)
                // Can fire mid-layout, where rows added now would be measured but never laid out.
                binding?.deckPager?.post { renderSelectedPage(latestState) }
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
        val peekPx: Int = resources.getDimensionPixelSize(R.dimen.home_deck_peek)
        pagerRecyclerView.setPadding(peekPx, 0, peekPx, 0)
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
        defaultCaptureTint = viewBinding.captureButton.backgroundTintList
        viewBinding.searchButton.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            findNavController().navigate(R.id.action_global_spends, bundleOf("focus_search" to true))
        }
        listOf(viewBinding.deckAmount, viewBinding.deckDetailRow, viewBinding.deckNote).forEach { area: View ->
            attachDeckSwipe(area)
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
            addAccount()
        }
        viewBinding.firstRunCashSpend.setOnClickListener { row: View ->
            HapticFeedbacks.performConfirm(row)
            findNavController().navigate(R.id.action_global_add)
        }
        viewBinding.headerText.setOnClickListener { header: View ->
            HapticFeedbacks.performClick(header)
            BillsSheet.show(this)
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
        renderHeader(viewBinding, state, isFirstRun)
        viewBinding.homeLoading.isVisible = !isLoaded
        viewBinding.firstRunGroup.isVisible = isLoaded && isFirstRun
        viewBinding.deckGroup.isVisible = isLoaded && !isFirstRun
        renderDeck(state, isFirstRun)
        (activity as? MainActivity)?.updateInboxBadge(state.pendingCount)
        markTrustSeenWhenAlreadyGranted(state)
    }

    private fun renderHeader(viewBinding: FragmentHomeBinding, state: HomeUiState, isFirstRun: Boolean): Unit {
        val openBills: List<DueTimelineItem> = state.dueTimelineItems.filter { item -> item.outstandingMinor > 0L }
        val dueTotal: Long = openBills.sumOf { item -> item.outstandingMinor }
        val dueAccountCount: Int = openBills.mapNotNull { item -> item.account?.id }.distinct().size
        viewBinding.homeGreeting.text =
            when {
                isFirstRun -> getString(R.string.home_first_run_greeting)
                HomeAttention.isWaitingForFirstAlert(state) -> getString(R.string.home_waiting_greeting)
                else -> greeting(state.nowEpochMs)
            }
        viewBinding.homeSubtitle.text = when {
            isFirstRun -> getString(R.string.home_first_run_header)
            HomeAttention.isWaitingForFirstAlert(state) -> getString(R.string.home_waiting_header)
            HomeAttention.showsAllClear(state) -> getString(R.string.home_header_clear)
            dueTotal > 0L -> resources.getQuantityString(
                R.plurals.home_deck_header_due,
                dueAccountCount,
                HomeMoney.format(dueTotal),
                dueAccountCount
            )
            else -> getString(R.string.home_on_this_phone)
        }
        val hasBills: Boolean = !isFirstRun && (
            state.dueTimelineItems.any { item -> item.outstandingMinor > 0L } ||
                state.digest.unbilledCards.isNotEmpty() || state.digest.paidStatements.isNotEmpty()
            )
        viewBinding.headerText.isClickable = hasBills
        viewBinding.headerText.isFocusable = hasBills
        if (hasBills) {
            ViewCompat.replaceAccessibilityAction(
                viewBinding.headerText,
                AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
                getString(R.string.home_show_bills),
                null
            )
        }
        val isCaptureIssue: Boolean = !isFirstRun && (!state.isListenerEnabled || !state.isCaptureLikelyAlive)
        viewBinding.captureButton.contentDescription = getString(
            when {
                !isCaptureIssue -> R.string.home_settings
                !state.isListenerEnabled -> R.string.home_capture_status_off
                else -> R.string.home_capture_status_paused
            }
        )
        viewBinding.captureButton.setIconResource(
            if (isCaptureIssue) R.drawable.ic_bell else R.drawable.ic_settings
        )
        viewBinding.homeCaptureOffSlash.isVisible = isCaptureIssue
        viewBinding.captureButton.iconTint = colorList(
            if (isCaptureIssue) R.color.c_status_warning else R.color.c_text_primary
        )
        viewBinding.captureButton.backgroundTintList =
            if (isCaptureIssue) colorList(R.color.c_status_warning_subtle) else defaultCaptureTint
    }

    private fun renderCaptureNotice(viewBinding: FragmentHomeBinding, state: HomeUiState, isShown: Boolean): Unit {
        viewBinding.captureNotice.isVisible = isShown
        if (!isShown) {
            return
        }
        viewBinding.captureNoticeTitle.text = getString(
            if (!state.isListenerEnabled) R.string.home_capture_off_title else R.string.home_capture_paused_title
        )
        viewBinding.captureNoticeTitle.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_bell, 0, 0, 0)
        viewBinding.captureNoticeTitle.compoundDrawableTintList = colorList(R.color.c_status_warning)
        val disconnectedAt: Long = CaptureHeartbeat.disconnectedAtEpochMs(requireContext())
        val isKnownToday: Boolean = disconnectedAt > CaptureHeartbeat.connectedAtEpochMs(requireContext()) &&
            SpendPeriod.istDate(disconnectedAt) == SpendPeriod.istDate(System.currentTimeMillis())
        viewBinding.captureNoticeText.text = if (isKnownToday) {
            getString(
                R.string.home_capture_missed_since,
                DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
                    .withLocale(Locale.getDefault())
                    .withZone(SpendPeriod.IST)
                    .format(Instant.ofEpochMilli(disconnectedAt))
            )
        } else {
            getString(R.string.home_capture_missed)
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
            val index: Int = HomeUiModels.deckIndexAfterPagesChange(
                pages,
                lastPageKeys,
                selectedPageKey,
                state.mostUrgentAccountId
            )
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
        val content: HomePageContent = HomePageBuilder(requireContext(), state, this).build(page) ?: return
        viewBinding.deckAmount.isVisible = content.amount != null
        viewBinding.deckAmount.setTextAppearance(
            if (content.isAmountHeadline) {
                R.style.TextAppearance_Ftracker_Title_L
            } else {
                R.style.TextAppearance_Ftracker_Money_Hero
            }
        )
        viewBinding.deckAmount.setTextColor(colorList(R.color.c_text_primary))
        viewBinding.deckAmount.text = content.amount.orEmpty()
        viewBinding.deckAmount.contentDescription = content.amountDescription
        val chip: HomeChip? = content.chip
        viewBinding.deckDetailRow.isVisible = chip != null || content.note != null
        viewBinding.deckChip.isVisible = chip != null
        if (chip != null) {
            viewBinding.deckChip.text = chip.text
            viewBinding.deckChip.setTextColor(colorList(chip.colorRes))
            viewBinding.deckChip.backgroundTintList = colorList(chip.backgroundRes)
            viewBinding.deckChip.setCompoundDrawablesRelativeWithIntrinsicBounds(chip.iconRes, 0, 0, 0)
            viewBinding.deckChip.compoundDrawableTintList = colorList(chip.colorRes)
        }
        viewBinding.deckNote.isVisible = content.note != null
        viewBinding.deckNote.text = content.note.orEmpty()
        val action: HomeAction = content.action
        viewBinding.deckPrimaryAction.text = action.label
        viewBinding.deckPrimaryAction.backgroundTintList =
            colorList(if (action.isFilled) R.color.c_accent_default else R.color.c_accent_subtle)
        viewBinding.deckPrimaryAction.setTextColor(
            colorList(if (action.isFilled) R.color.c_text_on_accent else R.color.c_accent_on_subtle)
        )
        viewBinding.deckPrimaryAction.setOnClickListener { button: View ->
            HapticFeedbacks.performConfirm(button)
            action.onClick()
        }
        renderCaptureNotice(
            viewBinding,
            state,
            page.type != HomeDeckPageType.ADD_ACCOUNT &&
                (!state.isListenerEnabled || !state.isCaptureLikelyAlive)
        )
        viewBinding.deckRowsCard.isVisible = content.rows.isNotEmpty()
        viewBinding.deckRows.submitHomeRows(content.rows)
        viewBinding.deckPager.contentDescription = getString(
            R.string.home_deck_page_position,
            viewBinding.deckPager.currentItem + 1,
            deckAdapter?.itemCount ?: 0
        )
    }

    private fun renderPageDots(pages: List<HomeDeckPage>, selectedIndex: Int): Unit {
        val viewBinding: FragmentHomeBinding = binding ?: return
        val dots: LinearLayout = viewBinding.deckDots
        dots.removeAllViews()
        viewBinding.deckDotsScroll.isVisible = pages.size > 1
        val touchSize: Int = resources.getDimensionPixelSize(R.dimen.size_touch_min)
        for (index: Int in pages.indices) {
            val target: FrameLayout = FrameLayout(requireContext())
            target.contentDescription = getString(
                R.string.home_chip_description,
                pageName(pages[index]),
                index + 1,
                pages.size
            )
            target.isClickable = true
            target.isFocusable = true
            target.setOnClickListener { view: View ->
                HapticFeedbacks.performClick(view)
                viewBinding.deckPager.setCurrentItem(index, android.animation.ValueAnimator.areAnimatorsEnabled())
            }
            target.addView(View(requireContext()), FrameLayout.LayoutParams(0, 0, Gravity.CENTER))
            dots.addView(target, LinearLayout.LayoutParams(touchSize, touchSize))
        }
        markSelectedDot(selectedIndex)
    }

    private fun pageName(page: HomeDeckPage): String = when (page.type) {
        HomeDeckPageType.MONTH -> latestState.periodName.ifBlank { getString(R.string.home_nav_month) }
        HomeDeckPageType.ACCOUNT ->
            latestState.accounts.firstOrNull { account -> account.id == page.accountId }?.displayName.orEmpty()
        HomeDeckPageType.ADD_ACCOUNT -> getString(R.string.home_add_account)
    }

    /** The selected chip is larger and outlined, so colour is never the only sign of the page. */
    private fun markSelectedDot(selectedIndex: Int): Unit {
        val viewBinding: FragmentHomeBinding = binding ?: return
        val dots: LinearLayout = viewBinding.deckDots
        for (index: Int in 0 until dots.childCount) {
            val target: FrameLayout = dots.getChildAt(index) as FrameLayout
            val page: HomeDeckPage = deckAdapter?.pageAt(index) ?: continue
            val isSelected: Boolean = index == selectedIndex
            val chip: View = target.getChildAt(0)
            val shape: GradientDrawable = GradientDrawable()
            shape.cornerRadius = resources.getDimension(R.dimen.home_chip_radius)
            shape.setColor(
                ContextCompat.getColor(
                    requireContext(),
                    when (page.type) {
                        HomeDeckPageType.MONTH -> R.color.card_paper
                        HomeDeckPageType.ACCOUNT -> cardColorRes(
                            latestState.accounts.firstOrNull { account -> account.id == page.accountId }
                        )
                        HomeDeckPageType.ADD_ACCOUNT -> android.R.color.transparent
                    }
                )
            )
            if (isSelected || page.type == HomeDeckPageType.ADD_ACCOUNT) {
                shape.setStroke(
                    resources.getDimensionPixelSize(R.dimen.comp_stroke),
                    ContextCompat.getColor(requireContext(), R.color.c_text_primary)
                )
            }
            chip.background = shape
            chip.layoutParams = FrameLayout.LayoutParams(
                resources.getDimensionPixelSize(
                    if (isSelected) R.dimen.home_chip_width_selected else R.dimen.home_chip_width
                ),
                resources.getDimensionPixelSize(
                    if (isSelected) R.dimen.home_chip_height_selected else R.dimen.home_chip_height
                ),
                Gravity.CENTER
            )
            target.isSelected = isSelected
            if (isSelected) {
                viewBinding.deckDotsScroll.post {
                    binding?.deckDotsScroll?.smoothScrollTo(
                        target.left + target.width / 2 - viewBinding.deckDotsScroll.width / 2,
                        0
                    )
                }
            }
        }
    }

    private fun onDeckPageTap(page: HomeDeckPage): Unit {
        val viewBinding: FragmentHomeBinding = binding ?: return
        HapticFeedbacks.performClick(viewBinding.deckPager)
        val index: Int = deckAdapter?.indexOfKey(page.key) ?: -1
        if (index < 0) {
            return
        }
        if (index != viewBinding.deckPager.currentItem) {
            viewBinding.deckPager.setCurrentItem(index, android.animation.ValueAnimator.areAnimatorsEnabled())
            return
        }
        when (page.type) {
            HomeDeckPageType.MONTH -> findNavController().navigate(R.id.action_global_month)
            HomeDeckPageType.ACCOUNT -> page.accountId?.let { accountId -> openAccount(accountId) }
            HomeDeckPageType.ADD_ACCOUNT -> addAccount()
        }
    }

    /** Horizontal flings on the amount and note text turn the deck; vertical flings fall through to the scroll view. */
    private fun attachDeckSwipe(area: View): Unit {
        val detector: GestureDetector = GestureDetector(
            requireContext(),
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onFling(
                    downEvent: MotionEvent?,
                    upEvent: MotionEvent,
                    velocityX: Float,
                    velocityY: Float
                ): Boolean {
                    val pager: ViewPager2 = binding?.deckPager ?: return false
                    if (abs(velocityX) <= abs(velocityY)) {
                        return false
                    }
                    val target: Int = pager.currentItem + if (velocityX < 0f) 1 else -1
                    if (target in 0 until (pager.adapter?.itemCount ?: 0)) {
                        pager.setCurrentItem(target, android.animation.ValueAnimator.areAnimatorsEnabled())
                    }
                    return true
                }
            }
        )
        area.setOnTouchListener { _: View, event: MotionEvent ->
            detector.onTouchEvent(event)
            true
        }
    }

    override fun openMonth(): Unit {
        findNavController().navigate(R.id.action_global_month)
    }

    override fun openInbox(): Unit {
        findNavController().navigate(R.id.action_global_notifications)
    }

    override fun openAccount(accountId: String): Unit {
        findNavController().navigate(
            R.id.action_global_cardDetail,
            CardDetailFragment.args(accountId)
        )
    }

    override fun addAccount(): Unit {
        AccountSheets.showAddDialog(
            fragment = this,
            existingLooks = viewModel.uiState.value.accounts.map { account -> CardLook.of(account.colorHex, account.id) }
        ) { event: AccountsEvent -> accountsViewModel.onEvent(event) }
    }

    override fun recordPayment(statementId: String): Unit {
        RecordPaymentSheet.show(parentFragmentManager, statementId)
    }

    override fun addSpend(): Unit {
        findNavController().navigate(R.id.action_global_add)
    }

    override fun openPhone(): Unit {
        findNavController().navigate(R.id.action_global_settings)
    }

    override fun openBudgets(): Unit {
        findNavController().navigate(R.id.budgetsFragment)
    }

    override fun turnOnAutoApprove(): Unit {
        viewModel.onEvent(HomeEvent.SetAutoApprove(true))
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

    private fun colorList(colorRes: Int): ColorStateList =
        ColorStateList.valueOf(ContextCompat.getColor(requireContext(), colorRes))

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
