package com.ftracker.mobile.feature.home.presentation

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ftracker.mobile.MainActivity
import com.ftracker.mobile.R
import com.ftracker.mobile.core.notifications.CaptureHeartbeat
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.core.ui.PermissionPrompts
import com.ftracker.mobile.core.ui.components.EmptyStateKind
import com.ftracker.mobile.core.ui.components.EmptyStateModel
import com.ftracker.mobile.core.ui.components.ListRowModel
import com.ftracker.mobile.core.ui.components.ListRowTrailing
import com.ftracker.mobile.core.ui.components.ListRowView
import com.ftracker.mobile.core.ui.components.StatusTone
import com.ftracker.mobile.core.ui.components.ToastModel
import com.ftracker.mobile.core.ui.components.ToastType
import com.ftracker.mobile.core.ui.components.bindStatus
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.FragmentHomeBinding
import com.ftracker.mobile.feature.home.domain.PeriodSpendComparison
import com.ftracker.mobile.feature.transactions.presentation.EditTransactionDialog
import com.google.android.material.chip.Chip
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Currency
import java.util.Date

class HomeFragment : Fragment() {
    private var binding: FragmentHomeBinding? = null
    private val viewModel: HomeViewModel by viewModels()
    private var hasOfferedListenerTrust: Boolean = false
    private var isSearchOpen: Boolean = false
    private val adapter: HomeRecentAdapter = HomeRecentAdapter { item ->
        EditTransactionDialog.show(
            fragment = this,
            item = item,
            accounts = viewModel.uiState.value.accounts,
            categories = viewModel.uiState.value.categories,
            onSave = { update -> viewModel.onEvent(HomeEvent.EditAndApprove(update)) }
        )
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
        viewBinding.recentList.adapter = adapter
        viewBinding.privacyPill.bindStatus(StatusTone.NEUTRAL, getString(R.string.home_on_this_phone))
        viewBinding.firstRunEmpty.bind(
            EmptyStateModel(
                kind = EmptyStateKind.CAPTURE_OFF,
                title = getString(R.string.home_welcome_title),
                body = getString(R.string.home_welcome_body),
                actionLabel = getString(R.string.home_enable_capture)
            )
        )
        viewBinding.firstRunEmpty.setOnActionClick {
            HapticFeedbacks.performConfirm(viewBinding.firstRunEmpty)
            showListenerTrustDialog()
        }
        listOf(viewBinding.trustLocalRow, viewBinding.trustAlertsRow, viewBinding.trustLeaveRow)
            .forEach { row: ListRowView -> row.isClickable = false }
        viewBinding.captureRow.setOnClickListener { row: View ->
            if (!viewModel.uiState.value.isListenerEnabled) {
                HapticFeedbacks.performConfirm(row)
                showListenerTrustDialog()
            }
        }
        viewBinding.duesRow.setOnClickListener { row: View ->
            HapticFeedbacks.performConfirm(row)
            viewModel.onEvent(HomeEvent.OpenAccounts)
        }
        viewBinding.openInboxButton.setOnClickListener { button: View ->
            HapticFeedbacks.performConfirm(button)
            viewModel.onEvent(HomeEvent.OpenInbox)
        }
        viewBinding.ledgerSearchToggle.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            isSearchOpen = !isSearchOpen
            if (!isSearchOpen) {
                viewBinding.ledgerSearchInput.setText("")
            }
            render(viewModel.uiState.value)
            if (isSearchOpen) {
                viewBinding.ledgerSearchInput.requestFocus()
            }
        }
        viewBinding.addSpendButton.setOnClickListener { button: View ->
            HapticFeedbacks.performConfirm(button)
            EditTransactionDialog.showCreate(
                fragment = this,
                accounts = viewModel.uiState.value.accounts,
                categories = viewModel.uiState.value.categories,
                onSave = { create -> viewModel.onEvent(HomeEvent.AddSpend(create)) }
            )
        }
        viewBinding.ledgerSearchInput.doAfterTextChanged { text ->
            viewModel.onEvent(HomeEvent.LedgerQueryChanged(text?.toString().orEmpty()))
        }
        ViewCompat.setScreenReaderFocusable(viewBinding.periodSpendCard, true)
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
        viewModel.onEvent(HomeEvent.RefreshListenerStatus)
    }

    override fun onDestroyView(): Unit {
        binding = null
        super.onDestroyView()
    }

    private fun render(state: HomeUiState): Unit {
        val viewBinding: FragmentHomeBinding = binding ?: return
        val isFirstRun: Boolean = HomeAttention.isFirstRun(state)
        viewBinding.firstRunGroup.isVisible = isFirstRun
        viewBinding.addSpendButton.isVisible = !isFirstRun
        renderHero(viewBinding, state, isFirstRun)
        renderNeeds(viewBinding, state, isFirstRun)
        renderLedger(viewBinding, state, isFirstRun)
        (activity as? MainActivity)?.updateInboxBadge(state.pendingCount)
        maybeShowGrantedListenerTrust(state)
    }

    private fun renderHero(viewBinding: FragmentHomeBinding, state: HomeUiState, isFirstRun: Boolean): Unit {
        val today: LocalDate = Instant.ofEpochMilli(state.nowEpochMs).atZone(ZoneId.systemDefault()).toLocalDate()
        val hero: HomeHeroModel? = HomeUiModels.hero(state.periodSpend, today)
        viewBinding.periodSpendCard.isVisible = hero != null && !isFirstRun
        if (hero == null) {
            return
        }
        viewBinding.periodSpendLabel.text = getString(
            R.string.home_hero_eyebrow,
            hero.monthLabel,
            hero.dayOfMonth,
            hero.daysInMonth
        )
        viewBinding.periodSpendAmount.bind(hero.amount)
        val budget: HomeBudgetPace? = hero.budget
        val comparisonMinor: Long? = hero.comparisonMinor
        viewBinding.periodSpendComparison.text = when {
            budget != null && budget.status == HomePaceStatus.OVER -> getString(
                R.string.home_period_spend_over_budget,
                money(budget.overMinor),
                money(budget.capMinor)
            )
            budget != null -> getString(R.string.home_hero_of_budget, money(budget.capMinor))
            hero.comparison == PeriodSpendComparison.AVAILABLE && comparisonMinor != null ->
                getString(R.string.home_period_spend_vs_available, money(comparisonMinor))
            else -> getString(R.string.home_hero_spent)
        }
        viewBinding.heroBudgetGroup.isVisible = budget != null
        viewBinding.heroSafeGroup.isVisible = budget?.perDayMinor != null
        if (budget != null) {
            renderBudgetPace(viewBinding, budget)
        }
        viewBinding.heroCountedNote.text = if (state.pendingCount > 0) {
            resources.getQuantityString(R.plurals.home_counted_note, state.pendingCount, state.pendingCount)
        } else {
            getString(R.string.home_counted_note_clear)
        }
        viewBinding.periodSpendCard.contentDescription = listOfNotNull(
            viewBinding.periodSpendLabel.text?.toString(),
            viewBinding.periodSpendAmount.contentDescription?.toString(),
            viewBinding.periodSpendComparison.text?.toString(),
            viewBinding.heroPaceChip.text?.toString()?.takeIf { budget != null },
            viewBinding.heroSafeValue.text?.toString()?.takeIf { budget?.perDayMinor != null }
                ?.let { value: String -> getString(R.string.home_safe_to_spend) + " " + value },
            viewBinding.heroCountedNote.text?.toString()
        ).joinToString(". ")
    }

    private fun renderBudgetPace(viewBinding: FragmentHomeBinding, budget: HomeBudgetPace): Unit {
        val track: LinearProgressIndicator = viewBinding.heroBudgetTrack
        track.setIndicatorColor(
            ContextCompat.getColor(
                requireContext(),
                if (budget.status == HomePaceStatus.OVER) R.color.c_hero_over else R.color.c_brand_marigold
            )
        )
        track.trackColor = ContextCompat.getColor(requireContext(), R.color.c_hero_track)
        track.setProgressCompat(budget.fillPercent, android.animation.ValueAnimator.areAnimatorsEnabled())
        viewBinding.heroBudgetStart.text = money(0L)
        viewBinding.heroBudgetCap.text = money(budget.capMinor)
        track.doOnLayout { laidOut: View ->
            val fromStart: Float = budget.paceFraction * laidOut.width
            val marker: View = viewBinding.heroPaceMarker
            val signed: Float = if (laidOut.layoutDirection == View.LAYOUT_DIRECTION_RTL) -fromStart else fromStart
            marker.translationX = signed - marker.width / 2f
        }
        val iconAndLabel: Pair<Int, String> = when (budget.status) {
            HomePaceStatus.ON_TRACK -> R.drawable.ic_sparkles to
                getString(R.string.home_pace_on_track, wholeRupees(budget.underPaceMinor))
            HomePaceStatus.AHEAD -> R.drawable.ic_clock to resources.getQuantityString(
                R.plurals.home_pace_ahead,
                budget.daysLeft,
                wholeRupees(budget.remainingMinor),
                budget.daysLeft
            )
            HomePaceStatus.OVER -> R.drawable.ic_triangle_alert to
                getString(R.string.component_budget_over, wholeRupees(budget.overMinor))
        }
        val iconColor: Int = when (budget.status) {
            HomePaceStatus.ON_TRACK -> R.color.c_brand_marigold
            HomePaceStatus.AHEAD -> R.color.c_status_warning
            HomePaceStatus.OVER -> R.color.c_hero_over
        }
        bindHeroPace(viewBinding.heroPaceChip, iconAndLabel.first, iconColor, iconAndLabel.second)
        budget.perDayMinor?.let { perDay: Long ->
            viewBinding.heroSafeValue.text = getString(R.string.home_per_day, wholeRupees(perDay))
        }
    }

    private fun bindHeroPace(chip: Chip, iconRes: Int, iconColorRes: Int, label: String): Unit {
        val onHero: Int = ContextCompat.getColor(requireContext(), R.color.c_text_on_hero)
        chip.text = label
        chip.setTextColor(onHero)
        chip.setChipIconResource(iconRes)
        chip.chipIconTint = ColorStateList.valueOf(ContextCompat.getColor(requireContext(), iconColorRes))
        chip.chipBackgroundColor = ColorStateList.valueOf(
            ContextCompat.getColor(requireContext(), R.color.c_hero_pill_bg)
        )
        chip.chipStrokeWidth = 0f
    }

    private fun renderNeeds(viewBinding: FragmentHomeBinding, state: HomeUiState, isFirstRun: Boolean): Unit {
        val rows: List<HomeNeedsRow> = if (isFirstRun || state.periodSpend == null) {
            emptyList()
        } else {
            HomeAttention.needsRows(state)
        }
        val showNeeds: Boolean = HomeAttention.showsNeeds(state)
        viewBinding.needsHeader.isVisible = showNeeds
        viewBinding.needsCard.isVisible = showNeeds
        viewBinding.allClearBanner.isVisible = HomeAttention.showsAllClear(state)
        viewBinding.needsCount.text = NumberFormat.getIntegerInstance().format(rows.size)
        viewBinding.needsTitle.contentDescription = getString(
            R.string.home_needs_a11y,
            rows.size,
            getString(
                HomeAttention.resolveHeadlineRes(state.isListenerEnabled, state.pendingCount, state.dueAttentionCount)
            )
        )
        val isCaptureOff: Boolean = HomeNeedsRow.CAPTURE_OFF in rows
        val isPaused: Boolean = HomeNeedsRow.CAPTURE_PAUSED in rows
        viewBinding.captureRow.isVisible = isCaptureOff || isPaused
        if (isCaptureOff || isPaused) {
            viewBinding.captureRow.bind(
                ListRowModel(
                    title = getString(if (isCaptureOff) R.string.home_capture_off else R.string.home_capture_paused),
                    subtitle = getString(
                        if (isCaptureOff) R.string.home_capture_off_detail else R.string.home_capture_paused_detail
                    ),
                    iconRes = R.drawable.ic_bell,
                    trailing = if (isCaptureOff) ListRowTrailing.CHEVRON else ListRowTrailing.VALUE
                )
            )
            viewBinding.captureRow.isClickable = isCaptureOff
        }
        viewBinding.pendingCard.isVisible = HomeNeedsRow.INBOX in rows
        viewBinding.pendingCountText.text = resources.getQuantityString(
            R.plurals.home_needs_inbox_title,
            state.pendingCount,
            state.pendingCount
        )
        viewBinding.duesRow.isVisible = HomeNeedsRow.DUES in rows
        if (HomeNeedsRow.DUES in rows) {
            viewBinding.duesRow.bind(dueRowModel(state))
        }
    }

    private fun dueRowModel(state: HomeUiState): ListRowModel {
        val attention: String? = state.dueAttentionCount.takeIf { count: Int -> count > 0 }?.let { count: Int ->
            resources.getQuantityString(R.plurals.home_dues_attention_count, count, count)
        }
        val nextDue: HomeNextDue = state.nextDue ?: return ListRowModel(
            title = attention.orEmpty(),
            subtitle = getString(R.string.home_open_accounts),
            iconRes = R.drawable.ic_clock,
            trailing = ListRowTrailing.CHEVRON
        )
        val amount: String = MoneyFormats.formatAbsolute(nextDue.outstandingMinor, nextDue.currencyCode)
        val date: String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(nextDue.dueDateEpochMs))
        val subtitle: String = getString(
            if (nextDue.isOverdue) R.string.home_due_overdue_subtitle else R.string.home_due_subtitle,
            amount,
            date
        )
        return ListRowModel(
            title = getString(
                if (nextDue.isOverdue) R.string.home_due_overdue_title else R.string.home_due_title,
                nextDue.accountDisplayName
            ),
            subtitle = listOfNotNull(subtitle, attention?.takeIf { state.dueAttentionCount > 1 }).joinToString(" · "),
            iconRes = if (nextDue.isOverdue) R.drawable.ic_triangle_alert else R.drawable.ic_clock,
            trailing = ListRowTrailing.CHEVRON
        )
    }

    private fun renderLedger(viewBinding: FragmentHomeBinding, state: HomeUiState, isFirstRun: Boolean): Unit {
        viewBinding.recentTitle.isVisible = !isFirstRun
        viewBinding.ledgerSearchLayout.isVisible = !isFirstRun && (isSearchOpen || state.ledgerQuery.isNotBlank())
        val searchText: String = viewBinding.ledgerSearchInput.text?.toString().orEmpty()
        if (searchText != state.ledgerQuery) {
            viewBinding.ledgerSearchInput.setText(state.ledgerQuery)
        }
        val isEmpty: Boolean = state.ledgerItems.isEmpty()
        viewBinding.recentCard.isVisible = !isEmpty
        viewBinding.recentEmptyState.isVisible = isEmpty && !isFirstRun
        if (isEmpty && !isFirstRun) {
            val hasQuery: Boolean = state.ledgerQuery.isNotBlank()
            viewBinding.recentEmptyState.bind(
                EmptyStateModel(
                    kind = if (!hasQuery && !state.isListenerEnabled) {
                        EmptyStateKind.CAPTURE_OFF
                    } else {
                        EmptyStateKind.NO_RESULTS
                    },
                    title = getString(R.string.home_recent_empty_title),
                    body = getString(
                        when {
                            hasQuery -> R.string.home_ledger_empty_no_match
                            state.isListenerEnabled -> R.string.home_recent_empty
                            else -> R.string.home_recent_empty_capture_off
                        }
                    ),
                    actionLabel = null
                )
            )
        }
        adapter.submit(
            items = state.ledgerItems,
            labels = state.categories.associate { category -> category.id to category.label }
        )
    }

    private fun money(amountMinor: Long): String = MoneyFormats.formatAbsolute(amountMinor, "INR")

    private fun wholeRupees(amountMinor: Long): String {
        val rupees: Long = (kotlin.math.abs(amountMinor) + 50L) / 100L
        val signed: Long = if (amountMinor < 0L) -rupees else rupees
        val formatter: NumberFormat = NumberFormat.getCurrencyInstance()
        formatter.currency = Currency.getInstance("INR")
        formatter.maximumFractionDigits = 0
        formatter.minimumFractionDigits = 0
        return formatter.format(signed)
    }

    private fun handleEffect(effect: HomeEffect): Unit {
        when (effect) {
            is HomeEffect.OpenIntent -> startActivity(effect.intent)
            is HomeEffect.ShowMessage -> if (effect.messageResId == R.string.home_spend_added) {
                binding?.homeToast?.show(ToastModel(ToastType.SUCCESS, getString(effect.messageResId), null), null)
            } else {
                showAnchoredSnackbar(effect.messageResId)
            }
            HomeEffect.OpenInbox -> {
                (activity as? MainActivity)?.bottomNavigation?.selectedItemId = R.id.notificationsFragment
            }
            HomeEffect.OpenAccounts -> {
                (activity as? MainActivity)?.bottomNavigation?.selectedItemId = R.id.accountsFragment
            }
        }
    }

    private fun maybeShowGrantedListenerTrust(state: HomeUiState): Unit {
        if (hasOfferedListenerTrust || !state.isListenerEnabled || !isAdded) {
            return
        }
        if (CaptureHeartbeat.hasSeenListenerTrust(requireContext())) {
            return
        }
        hasOfferedListenerTrust = true
        PermissionPrompts.showRationale(
            fragment = this,
            titleResId = R.string.listener_trust_title,
            bodyResId = R.string.listener_trust_body,
            continueResId = R.string.listener_trust_continue,
            cancelResId = R.string.listener_trust_cancel,
            onContinue = { CaptureHeartbeat.markListenerTrustSeen(requireContext()) },
            onCancel = { CaptureHeartbeat.markListenerTrustSeen(requireContext()) }
        )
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
}
