package com.ftracker.mobile.feature.home.presentation

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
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
import com.ftracker.mobile.core.ui.toastTypeFor
import com.ftracker.mobile.databinding.DialogSpendPeriodBinding
import com.ftracker.mobile.databinding.FragmentHomeBinding
import com.ftracker.mobile.databinding.ItemComparisonCauseBinding
import com.ftracker.mobile.databinding.ItemInsightBinding
import com.ftracker.mobile.feature.insights.domain.Insight
import com.ftracker.mobile.feature.insights.domain.InsightKind
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.insights.domain.MoneyKindTags
import com.ftracker.mobile.feature.home.domain.PeriodSpendComparison
import com.ftracker.mobile.feature.accounts.presentation.AccountCopy
import com.ftracker.mobile.feature.accounts.presentation.CardDetailFragment
import com.ftracker.mobile.feature.insights.domain.CardCycleRow
import com.ftracker.mobile.feature.insights.domain.CauseDelta
import com.ftracker.mobile.feature.insights.domain.ComparisonChoice
import com.ftracker.mobile.feature.insights.domain.PeriodChoice
import com.ftracker.mobile.feature.insights.domain.ResolvedSpendChoice
import com.ftracker.mobile.feature.insights.domain.SpendBreakdown
import com.ftracker.mobile.feature.insights.domain.SpendBridge
import com.ftracker.mobile.feature.insights.domain.SpendChoice
import com.ftracker.mobile.feature.insights.domain.SpendComparisonResult
import com.ftracker.mobile.feature.insights.domain.SpendLabelText
import com.ftracker.mobile.feature.insights.domain.SpendLabels
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.insights.domain.SpendScope
import com.ftracker.mobile.feature.transactions.domain.LedgerCategories
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.datepicker.MaterialDatePicker
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import com.ftracker.mobile.feature.transactions.presentation.EditTransactionDialog
import com.google.android.material.chip.Chip
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Currency
import java.util.Date

class HomeFragment : Fragment() {
    private var binding: FragmentHomeBinding? = null
    private val viewModel: HomeViewModel by viewModels()
    private var hasOfferedListenerTrust: Boolean = false
    private var isSearchOpen: Boolean = false
    private var isComparisonExpanded: Boolean = false
    private val adapter: HomeRecentAdapter = HomeRecentAdapter { item ->
        EditTransactionDialog.show(
            fragment = this,
            item = item,
            accounts = viewModel.uiState.value.accounts,
            categories = viewModel.uiState.value.categories,
            onDelete = { item.transactionId?.let { id -> viewModel.onEvent(HomeEvent.DeleteTransaction(id)) } },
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
        val openBridge: (View) -> Unit = { target: View ->
            HapticFeedbacks.performClick(target)
            viewModel.uiState.value.let { state: HomeUiState ->
                state.bridge?.let { bridge -> showBridgeSheet(bridge, state) }
            }
        }
        viewBinding.heroBridgeButton.setOnClickListener(openBridge)
        viewBinding.periodSpendAmount.setOnClickListener(openBridge)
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
        binding?.homeToast?.dismiss()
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
        renderComparison(viewBinding, state, isFirstRun)
        renderInsights(viewBinding, state, isFirstRun)
        renderCardCycles(viewBinding, state, isFirstRun)
        renderLedger(viewBinding, state, isFirstRun)
        (activity as? MainActivity)?.updateInboxBadge(state.pendingCount)
        markTrustSeenWhenAlreadyGranted(state)
    }

    private fun renderHero(viewBinding: FragmentHomeBinding, state: HomeUiState, isFirstRun: Boolean): Unit {
        val today: LocalDate = SpendPeriod.istDate(state.nowEpochMs)
        val period: SpendPeriod? = state.resolvedChoice?.period
        val isOpen: Boolean = period == null || HomeUiModels.isHeroOpen(period, today)
        val hero: HomeHeroModel? = if (period == null) {
            HomeUiModels.hero(state.periodSpend, today)
        } else {
            HomeUiModels.hero(
                state.periodSpend,
                today,
                elapsedDays = state.comparison?.currentDays ?: period.dayCount,
                totalDays = period.dayCount,
                isOpen = isOpen
            )
        }
        viewBinding.periodSpendCard.isVisible = hero != null && !isFirstRun
        if (hero == null) {
            return
        }
        viewBinding.periodSpendLabel.text = if (hero.isOpen) {
            getString(R.string.home_hero_eyebrow, hero.monthLabel, hero.dayOfMonth, hero.daysInMonth)
        } else if (HomeUiModels.closedEyebrowIsLabelOnly(period)) {
            hero.monthLabel
        } else {
            resources.getQuantityString(
                R.plurals.home_hero_eyebrow_closed, hero.daysInMonth, hero.monthLabel, hero.daysInMonth
            )
        }
        viewBinding.periodSpendAmount.bind(hero.amount)
        val budget: HomeBudgetPace? = hero.budget
        val comparisonMinor: Long? = hero.comparisonMinor
        viewBinding.periodSpendComparison.text = when {
            budget != null && budget.status == HomePaceStatus.OVER -> getString(
                R.string.home_period_spend_over_budget,
                money(budget.overMinor),
                money(budget.capMinor)
            )
            budget != null && hero.proratedDays != null ->
                resources.getQuantityString(
                    R.plurals.home_hero_prorated_of_budget, hero.proratedDays, money(budget.capMinor), hero.proratedDays
                )
            budget != null -> getString(R.string.home_hero_of_budget, money(budget.capMinor))
            hero.comparison == PeriodSpendComparison.AVAILABLE && comparisonMinor != null ->
                getString(HomeUiModels.availableStringRes(state.spendChoice.scope), money(comparisonMinor))
            else -> getString(R.string.home_hero_spent)
        }
        viewBinding.heroBudgetGroup.isVisible = budget != null
        viewBinding.heroSafeGroup.isVisible = budget?.perDayMinor != null
        if (budget != null) {
            renderBudgetPace(viewBinding, budget, hero.isOpen)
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

    private fun renderInsights(viewBinding: FragmentHomeBinding, state: HomeUiState, isFirstRun: Boolean): Unit {
        val result: SpendComparisonResult? = state.comparison
        val resolved: ResolvedSpendChoice? = state.resolvedChoice
        val bridge: SpendBridge? = state.bridge
        val insights: List<Insight> = if (viewBinding.comparisonCard.isVisible) {
            state.insights.filter { insight: Insight -> insight.kind != InsightKind.CHANGE }
        } else {
            state.insights
        }
        viewBinding.insightCard.isVisible = !isFirstRun && insights.isNotEmpty() &&
            result != null && resolved != null && bridge != null
        viewBinding.insightList.removeAllViews()
        if (!viewBinding.insightCard.isVisible || result == null || resolved == null || bridge == null) {
            return
        }
        val today: LocalDate = SpendPeriod.istDate(state.nowEpochMs)
        viewBinding.insightPeriod.text = SpendLabels.period(
            resolved.period, today, Locale.getDefault(), ResSpendLabelText(resources), state.scopeName
        )
        val fullLabel: String = SpendLabels.comparison(resolved.basis, today, Locale.getDefault(), ResSpendLabelText(resources))
        val against: String = HomeUiModels.comparisonHeadlineLabel(
            resolved.basis, result.comparisonDays, fullLabel
        ) { label: String -> getString(R.string.home_compare_same_days_of, label) }
        // Insight dates are IST calendar days (expected charge, due date), so show them in IST on any device zone.
        val dateFormat: java.text.DateFormat = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).apply {
            timeZone = java.util.TimeZone.getTimeZone("Asia/Kolkata")
        }
        for (insight: Insight in insights) {
            val row: ItemInsightBinding = ItemInsightBinding.inflate(layoutInflater, viewBinding.insightList, false)
            row.insightTitle.text = insightTitle(insight, against, state, dateFormat)
            row.insightDetail.text = insightDetail(insight, against, dateFormat, resolved.period)
            ViewCompat.replaceAccessibilityAction(
                row.root, AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
                getString(
                    if (insight.kind == InsightKind.CARD_DUE) R.string.home_insight_open_card else R.string.home_insight_show_rows
                ),
                null
            )
            row.root.setOnClickListener { target: View ->
                HapticFeedbacks.performClick(target)
                val cardId: String? = insight.subjectId.takeIf { insight.kind == InsightKind.CARD_DUE }
                if (cardId != null) {
                    findNavController().navigate(R.id.action_global_cardDetail, CardDetailFragment.args(cardId))
                    return@setOnClickListener
                }
                SpendBridgeSheet.showRows(
                    fragment = this,
                    title = row.insightTitle.text.toString(),
                    bridge = bridge,
                    rows = insight.rowIds.mapNotNull { id: String -> state.insightRows[id] },
                    onSetTags = { id: String, note: String?, tags: List<String> ->
                        viewModel.onEvent(HomeEvent.SetTags(id, note, tags))
                    },
                    actions = insightActions(insight, state)
                )
            }
            viewBinding.insightList.addView(row.root)
        }
    }

    /** "Change category" on every listed row (with Undo), and "Not recurring" on a recurring insight. */
    private fun insightActions(insight: Insight, state: HomeUiState): SpendBridgeSheet.InsightActions {
        val rows: List<TransactionEntity> = insight.rowIds.mapNotNull { id: String -> state.insightRows[id] }
        val target: TransactionEntity? = MoneyKindTags.notRecurringTarget(rows)
            .takeIf { insight.kind == InsightKind.RECURRING }
        return SpendBridgeSheet.InsightActions(
            categories = state.categories,
            onSetCategory = { row: TransactionEntity, categoryId: String ->
                viewModel.onEvent(
                    HomeEvent.SetCategory(
                        row.id, categoryId,
                        undo = HomeEvent.SetCategory(row.id, row.categoryId, R.string.home_insight_change_undone)
                    )
                )
            },
            onNotRecurring = target?.let { row: TransactionEntity ->
                {
                    val tags: List<String> = TransactionTags.decode(row.tagsJson)
                    viewModel.onEvent(
                        HomeEvent.SetTags(
                            row.id, row.note, tags + MoneyKindTags.NOT_RECURRING,
                            messageResId = R.string.home_insight_not_recurring_saved,
                            undo = HomeEvent.SetTags(row.id, row.note, tags, R.string.home_insight_change_undone)
                        )
                    )
                }
            }
        )
    }

    private fun insightTitle(
        insight: Insight,
        against: String,
        state: HomeUiState,
        dateFormat: java.text.DateFormat
    ): String {
        val merchant: String = merchantCauseLabel(insight.merchantKey ?: SpendBreakdown.UNKNOWN_MERCHANT)
        return when (insight.kind) {
            InsightKind.BUDGET_PACE -> if (insight.amountMinor > insight.capMinor) {
                getString(
                    R.string.home_insight_budget_over_title, categoryCauseLabel(insight.subjectId, state),
                    money(insight.amountMinor - insight.capMinor)
                )
            } else {
                getString(R.string.home_insight_budget_ahead_title, categoryCauseLabel(insight.subjectId, state))
            }
            InsightKind.CARD_DUE -> getString(
                if (insight.isOverdue) R.string.home_insight_due_overdue_title else R.string.home_insight_due_title,
                state.accounts.firstOrNull { account -> account.id == insight.subjectId }?.displayName
                    ?: getString(R.string.home_insight_due_card_fallback),
                money(insight.amountMinor),
                dateFormat.format(java.util.Date(insight.dateEpochMs))
            )
            InsightKind.CHANGE -> if (insight.amountMinor > 0L) {
                getString(R.string.home_compare_more, money(insight.amountMinor), against)
            } else {
                getString(R.string.home_compare_less, money(-insight.amountMinor), against)
            }
            InsightKind.ONE_OFF -> resources.getQuantityString(R.plurals.home_insight_one_off_title, insight.count, insight.count)
            InsightKind.NEW_HABIT -> getString(R.string.home_insight_new_habit_title, merchant)
            InsightKind.RECURRING -> getString(
                when (insight.cadenceDays) {
                    7 -> R.string.home_insight_recurring_weekly
                    30 -> R.string.home_insight_recurring_monthly
                    91 -> R.string.home_insight_recurring_quarterly
                    else -> R.string.home_insight_recurring_yearly
                },
                merchant
            )
        }
    }

    private fun insightDetail(
        insight: Insight,
        against: String,
        dateFormat: java.text.DateFormat,
        period: SpendPeriod
    ): String {
        val merchant: String = merchantCauseLabel(insight.merchantKey ?: SpendBreakdown.UNKNOWN_MERCHANT)
        return when (insight.kind) {
            InsightKind.BUDGET_PACE -> listOfNotNull(
                getString(
                    R.string.home_insight_budget_detail, money(insight.amountMinor), money(insight.capMinor),
                    money(insight.causeMinor)
                ),
                period.dayCount.takeIf { period !is SpendPeriod.CalendarMonth }
                    ?.let { days: Int -> resources.getQuantityString(R.plurals.home_insight_budget_prorated, days, days) },
                (insight.count - 1).takeIf { more: Int -> more > 0 }
                    ?.let { more: Int -> resources.getQuantityString(R.plurals.home_insight_budget_more, more, more) }
            ).joinToString(" ")
            InsightKind.CARD_DUE -> listOfNotNull(
                getString(R.string.home_insight_due_detail),
                (insight.count - 1).takeIf { more: Int -> more > 0 }
                    ?.let { more: Int -> resources.getQuantityString(R.plurals.home_insight_due_more, more, more) }
            ).joinToString(" ")
            InsightKind.CHANGE -> {
                val without: Long = insight.amountMinor - insight.causeMinor
                when {
                    insight.merchantKey == null -> getString(R.string.home_insight_no_cause)
                    without > 0L -> getString(R.string.home_insight_cause_more, merchant, money(kotlin.math.abs(insight.causeMinor)), money(without))
                    without < 0L -> getString(R.string.home_insight_cause_less, merchant, money(kotlin.math.abs(insight.causeMinor)), money(-without))
                    else -> getString(R.string.home_insight_cause_same, merchant, money(kotlin.math.abs(insight.causeMinor)))
                }
            }
            InsightKind.ONE_OFF -> getString(
                R.string.home_insight_one_off_detail, money(insight.amountMinor), merchant,
                dateFormat.format(java.util.Date(insight.dateEpochMs))
            )
            InsightKind.NEW_HABIT -> getString(R.string.home_insight_new_habit_detail, insight.count, money(insight.amountMinor), against)
            InsightKind.RECURRING -> getString(
                R.string.home_insight_recurring_detail, money(insight.amountMinor),
                dateFormat.format(java.util.Date(insight.dateEpochMs)), insight.count
            )
        }
    }

    private fun renderComparison(viewBinding: FragmentHomeBinding, state: HomeUiState, isFirstRun: Boolean): Unit {
        val result: SpendComparisonResult? = state.comparison
        val resolved: ResolvedSpendChoice? = state.resolvedChoice
        viewBinding.comparisonCard.isVisible = !isFirstRun && result != null && resolved != null
        if (result == null || resolved == null) {
            return
        }
        val today: LocalDate = SpendPeriod.istDate(state.nowEpochMs)
        val labelText: SpendLabelText = ResSpendLabelText(resources)
        val currentLabel: String = SpendLabels.period(
            resolved.period, today, Locale.getDefault(), labelText, state.scopeName
        )
        val fullLabel: String = SpendLabels.comparison(resolved.basis, today, Locale.getDefault(), labelText)
        val comparisonLabel: String = HomeUiModels.comparisonHeadlineLabel(
            resolved.basis, result.comparisonDays, fullLabel
        ) { label: String -> getString(R.string.home_compare_same_days_of, label) }
        viewBinding.comparisonHeadline.text = when {
            result.deltaMinor > 0L -> getString(R.string.home_compare_more, money(result.deltaMinor), comparisonLabel)
            result.deltaMinor < 0L -> getString(R.string.home_compare_less, money(-result.deltaMinor), comparisonLabel)
            else -> getString(R.string.home_compare_same, comparisonLabel)
        }
        viewBinding.comparisonPeriods.text = getString(R.string.home_compare_periods, currentLabel, fullLabel)
        viewBinding.comparisonPerDay.isVisible = result.showPerDay
        if (result.showPerDay) {
            viewBinding.comparisonPerDay.text = getString(
                R.string.home_compare_per_day,
                resources.getQuantityString(R.plurals.home_compare_days, result.currentDays, result.currentDays),
                resources.getQuantityString(R.plurals.home_compare_days, result.comparisonDays, result.comparisonDays),
                wholeRupees(result.currentPerDayMinor),
                wholeRupees(result.comparisonPerDayMinor)
            )
        }
        val hasCauses: Boolean = result.topCategoryCauses.isNotEmpty() || result.topMerchantCauses.isNotEmpty()
        fillCauses(viewBinding.comparisonCategoryCauses, result.topCategoryCauses) { key: String? ->
            categoryCauseLabel(key, state)
        }
        fillCauses(viewBinding.comparisonMerchantCauses, result.topMerchantCauses) { key: String ->
            merchantCauseLabel(key)
        }
        viewBinding.comparisonCausesTitle.isVisible = result.topCategoryCauses.isNotEmpty()
        viewBinding.comparisonMerchantTitle.isVisible = result.topMerchantCauses.isNotEmpty()
        if (!hasCauses) {
            viewBinding.comparisonCausesTitle.isVisible = true
            viewBinding.comparisonCausesTitle.setText(R.string.home_compare_no_causes)
        } else {
            viewBinding.comparisonCausesTitle.setText(R.string.home_compare_causes_category)
        }
        viewBinding.comparisonChangeButton.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            showSpendSheet(state.spendChoice)
        }
        viewBinding.comparisonDetails.isVisible = isComparisonExpanded
        viewBinding.comparisonSeeCauses.isVisible = !isComparisonExpanded
        val toggleCauses: (View) -> Unit = { target: View ->
            HapticFeedbacks.performClick(target)
            isComparisonExpanded = !isComparisonExpanded
            viewBinding.comparisonDetails.isVisible = isComparisonExpanded
            viewBinding.comparisonSeeCauses.isVisible = !isComparisonExpanded
        }
        viewBinding.comparisonHeadline.setOnClickListener(toggleCauses)
        viewBinding.comparisonSeeCauses.setOnClickListener(toggleCauses)
        viewBinding.comparisonCard.setOnClickListener(toggleCauses)
    }

    private fun renderCardCycles(viewBinding: FragmentHomeBinding, state: HomeUiState, isFirstRun: Boolean): Unit {
        val show: Boolean = !isFirstRun && (state.cardCycles.isNotEmpty() || state.cyclelessCards.isNotEmpty())
        viewBinding.cardCyclesGroup.isVisible = show
        val list: ViewGroup = viewBinding.cardCyclesList
        list.removeAllViews()
        if (!show) {
            return
        }
        val today: LocalDate = SpendPeriod.istDate(state.nowEpochMs)
        val text: SpendLabelText = ResSpendLabelText(resources)
        for (row: CardCycleRow in state.cardCycles) {
            val facts: String = resources.getQuantityString(
                R.plurals.home_cycle_spent, row.daysLeft, money(row.spendMinor), row.daysLeft
            )
            val bill: String? = row.lastStatement?.let { statement ->
                getString(
                    R.string.home_cycle_last_bill,
                    money(statement.totalDueMinor),
                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(statement.dueDateEpochMs)),
                    AccountCopy.statementStatusLabel(requireContext(), statement.status)
                )
            }
            addCycleRow(
                list,
                row.account.id,
                ListRowModel(
                    title = SpendLabels.period(row.cycle, today, Locale.getDefault(), text, row.account.displayName),
                    subtitle = listOfNotNull(facts, bill).joinToString(" · "),
                    iconRes = R.drawable.ic_wallet,
                    trailing = ListRowTrailing.CHEVRON
                )
            )
        }
        for (account in state.cyclelessCards) {
            addCycleRow(
                list,
                account.id,
                ListRowModel(
                    title = account.displayName,
                    subtitle = getString(R.string.home_cycle_set_day),
                    iconRes = R.drawable.ic_pencil,
                    trailing = ListRowTrailing.CHEVRON
                )
            )
        }
    }

    private fun addCycleRow(list: ViewGroup, accountId: String, model: ListRowModel): Unit {
        val row: ListRowView = ListRowView(requireContext())
        row.bind(model)
        row.setOnClickListener { view: View ->
            HapticFeedbacks.performClick(view)
            findNavController().navigate(R.id.action_global_cardDetail, CardDetailFragment.args(accountId))
        }
        list.addView(
            row,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
    }

    private fun <K> fillCauses(container: ViewGroup, causes: List<CauseDelta<K>>, labelOf: (K) -> String): Unit {
        container.removeAllViews()
        for (cause: CauseDelta<K> in causes) {
            val row: ItemComparisonCauseBinding = ItemComparisonCauseBinding.inflate(layoutInflater, container, false)
            row.causeLabel.text = labelOf(cause.key)
            val text: CauseDeltaText = HomeUiModels.causeDeltaText(cause.deltaMinor)
            row.causeDelta.text = getString(text.stringRes, money(text.absMinor))
            container.addView(row.root)
        }
    }

    private fun categoryCauseLabel(key: String?, state: HomeUiState): String {
        if (key == null) {
            return getString(R.string.home_compare_uncategorized)
        }
        return state.categories.firstOrNull { category -> category.id == key }?.label ?: LedgerCategories.label(key)
    }

    private fun merchantCauseLabel(key: String): String {
        if (key == SpendBreakdown.UNKNOWN_MERCHANT) {
            return getString(R.string.home_compare_unknown_merchant)
        }
        return key.split(" ").joinToString(" ") { word: String ->
            word.replaceFirstChar { ch: Char -> ch.titlecase(Locale.getDefault()) }
        }
    }

    private fun showBridgeSheet(bridge: SpendBridge, state: HomeUiState): Unit {
        SpendBridgeSheet.show(
            fragment = this,
            bridge = bridge,
            hideInvestments = state.spendChoice.hideInvestments,
            onHideInvestments = { hide: Boolean ->
                viewModel.onEvent(HomeEvent.SetSpendChoice(state.spendChoice.copy(hideInvestments = hide)))
            },
            onSetTags = { id: String, note: String?, tags: List<String> ->
                viewModel.onEvent(HomeEvent.SetTags(id, note, tags))
            }
        )
    }

    private fun showSpendSheet(initial: SpendChoice): Unit {
        val sheet: BottomSheetDialog = BottomSheetDialog(
            requireContext(),
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        val sheetBinding: DialogSpendPeriodBinding = DialogSpendPeriodBinding.inflate(layoutInflater)
        sheet.setContentView(sheetBinding.root)
        var choice: SpendChoice = initial
        lateinit var refresh: () -> Unit
        fun apply(next: SpendChoice): Unit {
            choice = next
            viewModel.onEvent(HomeEvent.SetSpendChoice(next))
            refresh()
        }
        refresh = { bindSpendSheet(sheetBinding, choice, ::apply) }
        refresh()
        sheetBinding.spendSheetClose.setOnClickListener { sheet.dismiss() }
        sheet.show()
    }

    private fun bindSpendSheet(
        sheetBinding: DialogSpendPeriodBinding,
        choice: SpendChoice,
        onChange: (SpendChoice) -> Unit
    ): Unit {
        val now: Long = viewModel.uiState.value.nowEpochMs.takeIf { value: Long -> value > 0L }
            ?: System.currentTimeMillis()
        val today: LocalDate = SpendPeriod.istDate(now)
        val locale: Locale = Locale.getDefault()
        val period: PeriodChoice = choice.period
        val comparison: ComparisonChoice = choice.comparison
        val state: HomeUiState = viewModel.uiState.value
        sheetBinding.spendScopeGroup.isVisible = state.scopeAccounts.isNotEmpty()
        val scopeGroup = sheetBinding.spendScopeChips
        scopeGroup.removeAllViews()
        addChoiceChip(scopeGroup, getString(R.string.home_compare_scope_combined), choice.scope == SpendScope.Combined) {
            if (choice.scope != SpendScope.Combined) {
                onChange(choice.withScope(SpendScope.Combined, null))
            }
        }
        val selectedIds: List<String> = when (val scope: SpendScope = choice.scope) {
            SpendScope.Combined -> emptyList()
            is SpendScope.Account -> listOf(scope.accountId)
            is SpendScope.Selected -> scope.accountIds
        }
        for (account in state.scopeAccounts) {
            addChoiceChip(scopeGroup, account.displayName, account.id in selectedIds) {
                val nextIds: List<String> = SpendScope.nextIdsAfterToggle(selectedIds, account.id)
                if (nextIds == selectedIds) {
                    onChange(choice)
                    return@addChoiceChip
                }
                val next: SpendScope = SpendScope.ofIds(nextIds)
                val day: Int? = (next as? SpendScope.Account)?.let { s: SpendScope.Account ->
                    state.statementDays[s.accountId]
                }
                onChange(choice.withScope(next, day))
            }
        }
        val cycleDay: Int? = (choice.scope as? SpendScope.Account)?.let { s: SpendScope.Account ->
            state.statementDays[s.accountId]
        }
        val periodGroup = sheetBinding.spendPeriodChips
        periodGroup.removeAllViews()
        if (cycleDay != null) {
            addChoiceChip(periodGroup, getString(R.string.home_compare_period_this_cycle), period == PeriodChoice.ThisCycle) {
                onChange(choice.copy(period = PeriodChoice.ThisCycle))
            }
            addChoiceChip(periodGroup, getString(R.string.home_compare_period_last_cycle), period == PeriodChoice.LastCycle) {
                onChange(choice.copy(period = PeriodChoice.LastCycle))
            }
        }
        addChoiceChip(periodGroup, getString(R.string.home_compare_period_this_month), period == PeriodChoice.ThisMonth) {
            onChange(choice.copy(period = PeriodChoice.ThisMonth))
        }
        addChoiceChip(periodGroup, getString(R.string.home_compare_period_last_month), period == PeriodChoice.LastMonth) {
            onChange(choice.copy(period = PeriodChoice.LastMonth))
        }
        addChoiceChip(periodGroup, getString(R.string.home_compare_period_last_30), period == PeriodChoice.Last30Days) {
            onChange(choice.copy(period = PeriodChoice.Last30Days))
        }
        addChoiceChip(
            periodGroup,
            (period as? PeriodChoice.Custom)?.let { custom: PeriodChoice.Custom ->
                SpendLabels.range(custom.start, custom.endInclusive, today, locale)
            } ?: getString(R.string.home_compare_period_custom),
            period is PeriodChoice.Custom
        ) {
            showRangePicker(R.string.home_compare_pick_period) { start: LocalDate, end: LocalDate ->
                onChange(choice.copy(period = PeriodChoice.Custom(start, end)))
            }
        }
        val comparisonGroup = sheetBinding.spendComparisonChips
        comparisonGroup.removeAllViews()
        addChoiceChip(comparisonGroup, getString(R.string.home_compare_against_previous), comparison == ComparisonChoice.Previous) {
            onChange(choice.copy(comparison = ComparisonChoice.Previous))
        }
        addChoiceChip(comparisonGroup, getString(R.string.home_compare_against_last_year), comparison == ComparisonChoice.SameLastYear) {
            onChange(choice.copy(comparison = ComparisonChoice.SameLastYear))
        }
        addChoiceChip(comparisonGroup, getString(R.string.home_compare_against_average), comparison == ComparisonChoice.Average3) {
            onChange(choice.copy(comparison = ComparisonChoice.Average3))
        }
        addChoiceChip(
            comparisonGroup,
            (comparison as? ComparisonChoice.Custom)?.let { custom: ComparisonChoice.Custom ->
                SpendLabels.range(custom.start, custom.endInclusive, today, locale)
            } ?: getString(R.string.home_compare_against_custom),
            comparison is ComparisonChoice.Custom
        ) {
            showRangePicker(R.string.home_compare_pick_against) { start: LocalDate, end: LocalDate ->
                onChange(choice.copy(comparison = ComparisonChoice.Custom(start, end)))
            }
        }
        val isOpen: Boolean = today < choice.resolve(now, cycleDay).period.endDateExclusive
        sheetBinding.spendDaysGroup.isVisible = isOpen
        val daysGroup = sheetBinding.spendDaysChips
        daysGroup.removeAllViews()
        addChoiceChip(daysGroup, getString(R.string.home_compare_days_same), choice.sameDayToDate) {
            onChange(choice.copy(sameDayToDate = true))
        }
        addChoiceChip(daysGroup, getString(R.string.home_compare_days_full), !choice.sameDayToDate) {
            onChange(choice.copy(sameDayToDate = false))
        }
    }

    private fun addChoiceChip(
        group: com.google.android.material.chip.ChipGroup,
        label: String,
        isChecked: Boolean,
        onClick: () -> Unit
    ): Unit {
        val chip: Chip = layoutInflater.inflate(R.layout.view_filter_chip, group, false) as Chip
        chip.text = label
        chip.isChecked = isChecked
        chip.setOnClickListener { onClick() }
        group.addView(chip)
    }

    private fun showRangePicker(titleRes: Int, onPicked: (LocalDate, LocalDate) -> Unit): Unit {
        val picker: MaterialDatePicker<androidx.core.util.Pair<Long, Long>> =
            MaterialDatePicker.Builder.dateRangePicker().setTitleText(titleRes).build()
        picker.addOnPositiveButtonClickListener { selection ->
            val first: Long = selection.first ?: return@addOnPositiveButtonClickListener
            val second: Long = selection.second ?: first
            // The picker returns UTC midnight for each picked day.
            fun day(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
            onPicked(day(first), day(second))
        }
        picker.show(parentFragmentManager, "home_spend_range")
    }

    private fun renderBudgetPace(viewBinding: FragmentHomeBinding, budget: HomeBudgetPace, isOpen: Boolean): Unit {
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
            HomePaceStatus.ON_TRACK -> R.drawable.ic_sparkles to when (HomeUiModels.onTrackChip(isOpen)) {
                OnTrackChip.UNDER_TODAYS_PACE ->
                    getString(R.string.home_pace_on_track, wholeRupees(budget.underPaceMinor))
                OnTrackChip.CLOSED_UNDER_BUDGET ->
                    getString(R.string.home_hero_closed_under_budget, wholeRupees(budget.remainingMinor))
            }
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
        val resolved: ResolvedSpendChoice? = state.resolvedChoice
        val isDefaultView: Boolean = state.spendChoice.period == PeriodChoice.ThisMonth &&
            state.spendChoice.scope == SpendScope.Combined
        viewBinding.recentTitle.text = if (resolved == null || isDefaultView) {
            getString(R.string.home_recent_title)
        } else {
            SpendLabels.period(
                resolved.period,
                SpendPeriod.istDate(state.nowEpochMs),
                Locale.getDefault(),
                ResSpendLabelText(resources),
                state.scopeName
            )
        }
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
            categories = state.categories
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
            is HomeEffect.ShowUndo -> showHomeToast(
                ToastModel(ToastType.UNDO, getString(effect.messageResId), getString(R.string.action_undo))
            ) { viewModel.onEvent(effect.undo) }
            is HomeEffect.ShowMessage -> showHomeToast(
                ToastModel(
                    toastTypeFor(getString(effect.messageResId), null),
                    getString(effect.messageResId),
                    null
                ),
                null
            )
            HomeEffect.OpenInbox -> {
                (activity as? MainActivity)?.bottomNavigation?.selectedItemId = R.id.notificationsFragment
            }
            HomeEffect.OpenAccounts -> {
                (activity as? MainActivity)?.bottomNavigation?.selectedItemId = R.id.accountsFragment
            }
        }
    }

    private fun showHomeToast(model: ToastModel, onAction: (() -> Unit)?): Unit {
        (activity as? MainActivity)?.dismissFeedbackToast()
        binding?.homeToast?.show(model, onAction)
    }

    /**
     * Access is already on (granted in system settings, by an earlier version, or by adb), so asking "Allow
     * notification access?" is the wrong question. Remember the trust step as done and stay quiet.
     */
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
}
