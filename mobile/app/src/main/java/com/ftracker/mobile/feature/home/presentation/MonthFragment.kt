package com.ftracker.mobile.feature.home.presentation

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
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
import com.ftracker.mobile.core.ui.components.BudgetBarModel
import com.ftracker.mobile.core.ui.components.BudgetBarView
import com.ftracker.mobile.core.ui.components.ListRowModel
import com.ftracker.mobile.core.ui.components.ListRowTrailing
import com.ftracker.mobile.core.ui.components.ListRowView
import com.ftracker.mobile.core.ui.components.ToastModel
import com.ftracker.mobile.core.ui.components.ToastType
import com.ftracker.mobile.core.ui.toastTypeFor
import com.ftracker.mobile.databinding.DialogSpendPeriodBinding
import com.ftracker.mobile.databinding.FragmentMonthBinding
import com.ftracker.mobile.databinding.ItemComparisonCauseBinding
import com.ftracker.mobile.databinding.ItemScreensInsightBinding
import com.ftracker.mobile.core.ui.components.CategoryVisuals
import com.ftracker.mobile.core.ui.components.TornPaperDrawable
import com.ftracker.mobile.core.ui.components.AmountTone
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
import com.ftracker.mobile.feature.insights.domain.BridgeLine
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow
import com.ftracker.mobile.feature.transactions.domain.LedgerCategories
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.datepicker.MaterialDatePicker
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.time.ZoneOffset
import java.time.YearMonth
import java.util.Locale
import com.google.android.material.chip.Chip
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import java.text.DateFormat
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Currency
import java.util.Date

private enum class MonthSection {
    WHAT_CHANGED, BUDGETS, ADDS_UP
}

private data class BridgeDisplayLine(
    val line: BridgeLine,
    val labelRes: Int,
    val amountMinor: Long,
    val sign: String,
    val isStrong: Boolean
)

class MonthFragment : Fragment() {
    private var binding: FragmentMonthBinding? = null
    private val viewModel: HomeViewModel by viewModels()
    private var hasOfferedListenerTrust: Boolean = false
    private var isComparisonExpanded: Boolean = true
    private var section: MonthSection = MonthSection.WHAT_CHANGED

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentMonthBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentMonthBinding = binding!!
        viewBinding.monthBackButton.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            findNavController().navigate(R.id.action_global_home)
        }
        viewBinding.monthMoreButton.setOnClickListener { button: View -> showMoreActions(button) }
        viewBinding.monthScopePicker.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            showSpendSheet(viewModel.uiState.value.spendChoice)
        }
        viewBinding.monthWhatChangedTab.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            section = MonthSection.WHAT_CHANGED
            renderSection(viewBinding)
        }
        viewBinding.monthBudgetsTab.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            section = MonthSection.BUDGETS
            renderSection(viewBinding)
        }
        viewBinding.monthAddsUpTab.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            section = MonthSection.ADDS_UP
            renderSection(viewBinding)
        }
        viewBinding.monthBridgeReceipt.background = TornPaperDrawable(requireContext())
        ViewCompat.setScreenReaderFocusable(viewBinding.periodSpendCard, true)
        val openBridge: (View) -> Unit = { target: View ->
            HapticFeedbacks.performClick(target)
            viewModel.uiState.value.let { state: HomeUiState ->
                state.bridge?.let { bridge -> showBridgeSheet(bridge, state) }
            }
        }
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
        val viewBinding: FragmentMonthBinding = binding ?: return
        renderHero(viewBinding, state)
        renderComparison(viewBinding, state)
        renderInsights(viewBinding, state)
        renderCardCycles(viewBinding, state)
        renderBudgets(viewBinding, state)
        renderBridge(viewBinding, state)
        renderSection(viewBinding)
        (activity as? MainActivity)?.updateInboxBadge(state.pendingCount)
        markTrustSeenWhenAlreadyGranted(state)
    }

    private fun renderHero(viewBinding: FragmentMonthBinding, state: HomeUiState): Unit {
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
        viewBinding.periodSpendCard.isVisible = hero != null
        if (hero == null) {
            return
        }
        val monthLabel: String = period?.let { choice ->
            if (choice is SpendPeriod.CalendarMonth) {
                YearMonth.of(choice.year, choice.month).month.getDisplayName(
                    java.time.format.TextStyle.FULL,
                    Locale.getDefault()
                )
            } else {
                SpendLabels.period(
                    choice,
                    today,
                    Locale.getDefault(),
                    ResSpendLabelText(resources),
                    state.scopeName
                )
            }
        } ?: hero.monthLabel
        val elapsedDays: Int = if (period != null && hero.isOpen) {
            (ChronoUnit.DAYS.between(period.startDate, today) + 1L).toInt().coerceIn(1, period.dayCount)
        } else {
            period?.dayCount ?: hero.daysInMonth
        }
        viewBinding.monthPeriodTitle.text = monthLabel
        viewBinding.monthPeriodDay.text = getString(
            R.string.month_period_day,
            elapsedDays,
            period?.dayCount ?: hero.daysInMonth
        )
        viewBinding.monthScopePicker.text = getString(
            if (hero.isOpen) R.string.month_scope_picker else R.string.month_scope_picker_full,
            monthLabel,
            state.scopeName ?: getString(R.string.month_scope_all)
        )
        viewBinding.periodSpendAmount.bind(hero.amount.copy(tone = AmountTone.NEUTRAL))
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
            else -> ""
        }
        viewBinding.periodSpendComparison.isVisible = viewBinding.periodSpendComparison.text.isNotBlank()
        viewBinding.periodSpendCard.contentDescription = listOfNotNull(
            monthLabel,
            viewBinding.monthPeriodDay.text?.toString(),
            viewBinding.periodSpendAmount.contentDescription?.toString(),
            viewBinding.periodSpendComparison.text?.toString(),
        ).joinToString(". ")
    }

    private fun renderInsights(viewBinding: FragmentMonthBinding, state: HomeUiState): Unit {
        val result: SpendComparisonResult? = state.comparison
        val resolved: ResolvedSpendChoice? = state.resolvedChoice
        val bridge: SpendBridge? = state.bridge
        val insights: List<Insight> = if (viewBinding.comparisonCard.isVisible) {
            state.insights.filter { insight: Insight -> insight.kind != InsightKind.CHANGE }
        } else {
            state.insights
        }
        viewBinding.insightCard.isVisible = insights.isNotEmpty() && result != null && resolved != null && bridge != null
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
            val row: ItemScreensInsightBinding = ItemScreensInsightBinding.inflate(layoutInflater, viewBinding.insightList, false)
            row.insightTitle.text = insightTitle(insight, against, state, dateFormat)
            row.insightDetail.text = insightDetail(insight, against, dateFormat, resolved.period)
            row.insightIcon.setImageResource(insightIcon(insight.kind))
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

    private fun insightIcon(kind: InsightKind): Int = when (kind) {
        InsightKind.CHANGE -> R.drawable.ic_arrow_left_right
        InsightKind.ONE_OFF -> R.drawable.ic_sparkles
        InsightKind.BUDGET_PACE -> R.drawable.ic_target
        InsightKind.CARD_DUE -> R.drawable.ic_v3_calendar
        InsightKind.NEW_HABIT -> R.drawable.ic_tag
        InsightKind.RECURRING -> R.drawable.ic_rotate_ccw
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

    private fun renderComparison(viewBinding: FragmentMonthBinding, state: HomeUiState): Unit {
        val result: SpendComparisonResult? = state.comparison
        val resolved: ResolvedSpendChoice? = state.resolvedChoice
        viewBinding.comparisonCard.isVisible = result != null && resolved != null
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
            !result.comparisonHasData -> getString(R.string.home_compare_no_period_data, fullLabel)
            result.deltaMinor > 0L -> getString(R.string.home_compare_more, money(result.deltaMinor), comparisonLabel)
            result.deltaMinor < 0L -> getString(R.string.home_compare_less, money(-result.deltaMinor), comparisonLabel)
            else -> getString(R.string.home_compare_same, comparisonLabel)
        }
        viewBinding.comparisonPeriods.text = getString(R.string.home_compare_periods, currentLabel, fullLabel)
        viewBinding.comparisonPerDay.isVisible = result.showPerDay && result.comparisonHasData
        if (result.showPerDay && result.comparisonHasData) {
            viewBinding.comparisonPerDay.text = getString(
                R.string.home_compare_per_day,
                resources.getQuantityString(R.plurals.home_compare_days, result.currentDays, result.currentDays),
                resources.getQuantityString(R.plurals.home_compare_days, result.comparisonDays, result.comparisonDays),
                wholeRupees(result.currentPerDayMinor),
                wholeRupees(result.comparisonPerDayMinor)
            )
        }
        val hasCauses: Boolean = result.topCategoryCauses.isNotEmpty() || result.allMerchantCauses.isNotEmpty()
        fillCauses(
            viewBinding.comparisonCategoryCauses,
            allCategoryCauses(result),
            iconOf = { key: String? -> CategoryVisuals.forId(key).iconRes },
            showDelta = result.comparisonHasData
        ) { key: String? -> categoryCauseLabel(key, state) }
        fillCauses(
            viewBinding.comparisonMerchantCauses,
            result.allMerchantCauses,
            showDelta = result.comparisonHasData
        ) { key: String -> merchantCauseLabel(key) }
        viewBinding.comparisonCategoryCauses.isVisible = viewBinding.comparisonCategoryCauses.childCount > 0
        viewBinding.comparisonCausesTitle.isVisible = result.current.byCategory.isNotEmpty() ||
            result.comparison.byCategory.isNotEmpty()
        viewBinding.comparisonMerchantTitle.isVisible = result.allMerchantCauses.isNotEmpty()
        viewBinding.comparisonCausesTitle.setText(
            if (result.comparisonHasData) R.string.month_change_by_category else R.string.month_spent_by_category
        )
        viewBinding.comparisonMerchantTitle.setText(
            if (result.comparisonHasData) R.string.home_compare_causes_merchant else R.string.month_spent_by_merchant
        )
        if (!hasCauses) {
            viewBinding.comparisonCausesTitle.isVisible = true
            viewBinding.comparisonCausesTitle.setText(R.string.home_compare_no_causes)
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

    private fun allCategoryCauses(result: SpendComparisonResult): List<CauseDelta<String?>> {
        val keys: Set<String?> = result.current.byCategory.keys + result.comparison.byCategory.keys
        return keys.map { key: String? ->
            val currentMinor: Long = result.current.byCategory[key] ?: 0L
            val comparisonMinor: Long = result.comparison.byCategory[key] ?: 0L
            CauseDelta(key, currentMinor, comparisonMinor, currentMinor - comparisonMinor)
        }.filter { cause: CauseDelta<String?> -> cause.deltaMinor != 0L }
            .sortedByDescending { cause: CauseDelta<String?> -> kotlin.math.abs(cause.deltaMinor) }
    }

    private fun renderCardCycles(viewBinding: FragmentMonthBinding, state: HomeUiState): Unit {
        val show: Boolean = state.cardCycles.isNotEmpty() || state.cyclelessCards.isNotEmpty()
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

    private fun <K> fillCauses(
        container: ViewGroup,
        causes: List<CauseDelta<K>>,
        iconOf: ((K) -> Int)? = null,
        showDelta: Boolean = true,
        labelOf: (K) -> String
    ): Unit {
        container.removeAllViews()
        val maxDelta: Long = causes.maxOfOrNull { cause: CauseDelta<K> -> kotlin.math.abs(cause.deltaMinor) } ?: 0L
        for (cause: CauseDelta<K> in causes) {
            val row: ItemComparisonCauseBinding = ItemComparisonCauseBinding.inflate(layoutInflater, container, false)
            row.causeLabel.text = labelOf(cause.key)
            row.causeIcon.isVisible = iconOf != null
            iconOf?.let { icon -> row.causeIcon.setImageResource(icon(cause.key)) }
            row.causeCurrent.text = money(cause.currentMinor)
            val text: CauseDeltaText = HomeUiModels.causeDeltaText(cause.deltaMinor)
            row.causeDelta.text = getString(text.stringRes, money(text.absMinor))
            row.causeDelta.isVisible = showDelta
            row.causeChart.isVisible = showDelta
            row.causeChart.doOnLayout { chart: View ->
                val halfWidth: Int = chart.width / 2
                val barWidth: Int = if (maxDelta == 0L) 0 else
                    (halfWidth.toDouble() * kotlin.math.abs(cause.deltaMinor).toDouble() / maxDelta).toInt()
                val params: FrameLayout.LayoutParams = FrameLayout.LayoutParams(
                    barWidth,
                    resources.getDimensionPixelSize(R.dimen.comp_bar),
                    Gravity.TOP or Gravity.START
                )
                params.marginStart = if (cause.deltaMinor >= 0L) halfWidth else halfWidth - barWidth
                row.causeBar.layoutParams = params
                row.causeBar.setBackgroundColor(
                    ContextCompat.getColor(
                        requireContext(),
                        if (cause.deltaMinor >= 0L) R.color.c_accent_default else R.color.c_text_tertiary
                    )
                )
            }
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
        val stateJob: Job = viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state -> bindComparisonButton(sheetBinding, state) }
            }
        }
        sheet.setOnDismissListener { stateJob.cancel() }
        sheetBinding.spendSheetClose.setOnClickListener { sheet.dismiss() }
        sheetBinding.spendSheetShowButton.setOnClickListener { button: View ->
            HapticFeedbacks.performConfirm(button)
            sheet.dismiss()
        }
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
        bindComparisonButton(sheetBinding, state)
    }

    private fun bindComparisonButton(sheetBinding: DialogSpendPeriodBinding, state: HomeUiState): Unit {
        sheetBinding.spendSheetShowButton.text = state.comparison?.let { result ->
            getString(
                R.string.month_compare_show,
                money(result.current.netMinor),
                money(result.comparison.netMinor)
            )
        } ?: getString(R.string.home_compare_change)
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

    private fun renderBudgets(viewBinding: FragmentMonthBinding, state: HomeUiState): Unit {
        val isCombined: Boolean = state.spendChoice.scope == SpendScope.Combined
        val budgetRows: Map<String, CategoryBudgetRow> = state.categoryBudgets.associateBy { row -> row.categoryId }
        val comparison: SpendComparisonResult? = state.comparison
        val currentSpend: Map<String?, Long> = comparison?.current?.byCategory.orEmpty()
        val totalCapMinor: Long = state.categoryBudgets.sumOf { row -> row.amountMinor }
        val totalSpentMinor: Long = comparison?.current?.netMinor ?: state.periodSpend?.spendMinor ?: 0L
        viewBinding.monthBudgetAllAccountsNote.isVisible = !isCombined
        viewBinding.monthBudgetSummaryCard.isVisible = isCombined && totalCapMinor > 0L
        viewBinding.monthBudgetPaceHint.isVisible = isCombined && totalCapMinor > 0L &&
            state.resolvedChoice?.period == SpendPeriod.currentMonth(state.nowEpochMs)
        if (totalCapMinor > 0L) {
            val overMinor: Long = (totalSpentMinor - totalCapMinor).coerceAtLeast(0L)
            val oneOff: String = state.bridge?.rows?.get(BridgeLine.ONE_OFF)?.firstOrNull()?.merchantName
                ?: getString(R.string.home_bridge_one_off)
            viewBinding.monthBudgetSpent.text = money(totalSpentMinor)
            viewBinding.monthBudgetCap.text = getString(
                R.string.component_budget_cap,
                money(totalCapMinor)
            )
            viewBinding.monthBudgetProgress.setIndicatorColor(
                ContextCompat.getColor(
                    requireContext(),
                    if (overMinor > 0L) R.color.c_status_overdue else R.color.c_text_primary
                )
            )
            viewBinding.monthBudgetProgress.setProgressCompat(
                com.ftracker.mobile.core.ui.components.BudgetProgress.of(totalSpentMinor, totalCapMinor).percent,
                android.animation.ValueAnimator.areAnimatorsEnabled()
            )
            val oneOffMinor: Long = state.bridge?.oneOffMinor ?: 0L
            viewBinding.monthBudgetSummary.text = if (overMinor > 0L && oneOffMinor > 0L) {
                val everydayMinor: Long = (totalSpentMinor - oneOffMinor).coerceAtLeast(0L)
                getString(R.string.month_budget_over_summary, money(overMinor), oneOff, money(everydayMinor))
            } else if (overMinor > 0L) {
                getString(R.string.component_budget_over, money(overMinor))
            } else {
                getString(R.string.month_budget_within_summary, money(totalCapMinor - totalSpentMinor))
            }
        }
        val budgetContainer: LinearLayout = viewBinding.monthBudgetRows
        budgetContainer.removeAllViews()
        val currentMonth: SpendPeriod = SpendPeriod.currentMonth(state.nowEpochMs)
        val paceFraction: Float? = currentMonth.takeIf { period -> state.resolvedChoice?.period == period }
            ?.let { period -> SpendPeriod.istDate(state.nowEpochMs).dayOfMonth.toFloat() / period.dayCount }
        val categoriesWithBudgets = state.categories.filter { category ->
            budgetRows[category.id]?.amountMinor?.let { cap -> cap > 0L } == true
        }.sortedBy { category -> category.position }
        viewBinding.monthBudgetSectionTitle.text = getString(
            if (categoriesWithBudgets.isEmpty()) R.string.month_budget_unset_title else R.string.month_budget_section_title
        )
        viewBinding.monthBudgetSectionTitle.isVisible = isCombined
        viewBinding.monthBudgetListCard.isVisible = isCombined && categoriesWithBudgets.isNotEmpty()
        for ((index: Int, category) in categoriesWithBudgets.withIndex()) {
            val budget: CategoryBudgetRow = budgetRows.getValue(category.id)
            val row: BudgetBarView = BudgetBarView(requireContext())
            val rowPadding: Int = resources.getDimensionPixelSize(R.dimen.space_16)
            row.setPadding(0, rowPadding, 0, rowPadding)
            row.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            row.bind(
                BudgetBarModel(
                    categoryId = category.id,
                    label = category.displayLabel,
                    spentMinor = currentSpend[category.id] ?: 0L,
                    capMinor = budget.amountMinor,
                    paceFraction = paceFraction,
                    footnote = null,
                    emoji = category.emoji
                )
            )
            budgetContainer.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            if (index < categoriesWithBudgets.lastIndex) {
                budgetContainer.addView(divider())
            }
        }
        val unbudgetedContainer: LinearLayout = viewBinding.monthUnbudgetedRows
        unbudgetedContainer.removeAllViews()
        val unbudgeted: List<Pair<String?, Long>> = currentSpend.entries
            .filter { (categoryId, amountMinor) ->
                (categoryId?.let { id -> budgetRows[id]?.amountMinor } ?: 0L) <= 0L && amountMinor > 0L
            }
            .sortedByDescending { entry -> entry.value }
            .map { entry -> entry.key to entry.value }
        val nonBudgetRows: MutableList<Triple<String, Int, String>> = unbudgeted.map { (categoryId, amountMinor) ->
            Triple(
                categoryCauseLabel(categoryId, state),
                com.ftracker.mobile.core.ui.components.CategoryVisuals.forId(categoryId).iconRes,
                money(amountMinor)
            )
        }.toMutableList()
        comparison?.current?.refundMinor?.takeIf { amount -> amount > 0L }?.let { amount ->
            nonBudgetRows.add(Triple(getString(R.string.home_bridge_refund), R.drawable.ic_rotate_ccw, "−${money(amount)}"))
        }
        comparison?.current?.cashbackMinor?.takeIf { amount -> amount > 0L }?.let { amount ->
            nonBudgetRows.add(Triple(getString(R.string.home_bridge_cashback), R.drawable.ic_arrow_down_left, "−${money(amount)}"))
        }
        comparison?.current?.splitPaybackMinor?.takeIf { amount -> amount > 0L }?.let { amount ->
            nonBudgetRows.add(Triple(getString(R.string.home_bridge_split_payback), R.drawable.ic_arrow_down_left, "−${money(amount)}"))
        }
        viewBinding.monthUnbudgetedCard.isVisible = isCombined && nonBudgetRows.isNotEmpty()
        viewBinding.monthUnbudgetedTitle.isVisible = isCombined && nonBudgetRows.isNotEmpty()
        for ((index: Int, rowData: Triple<String, Int, String>) in nonBudgetRows.withIndex()) {
            val row: ListRowView = ListRowView(requireContext())
            row.bind(
                ListRowModel(
                    title = rowData.first,
                    subtitle = null,
                    iconRes = rowData.second,
                    trailing = ListRowTrailing.VALUE,
                    value = rowData.third
                )
            )
            row.isClickable = false
            row.isFocusable = false
            unbudgetedContainer.addView(row)
            if (index < nonBudgetRows.lastIndex) {
                unbudgetedContainer.addView(divider())
            }
        }
        viewBinding.monthBudgetEditButton.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            findNavController().navigate(R.id.action_global_budgets)
        }
    }

    private fun divider(): View {
        val line: View = View(requireContext())
        line.setBackgroundColor(ContextCompat.getColor(requireContext(), R.color.c_border_subtle))
        val margin: Int = resources.getDimensionPixelSize(R.dimen.space_16)
        line.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            resources.getDimensionPixelSize(R.dimen.comp_stroke)
        ).apply {
            marginStart = margin
            marginEnd = margin
        }
        return line
    }

    private fun renderBridge(viewBinding: FragmentMonthBinding, state: HomeUiState): Unit {
        val bridge: SpendBridge? = state.bridge
        viewBinding.monthBridgeContent.isVisible = bridge != null
        if (bridge == null) {
            return
        }
        val periodName: String = state.resolvedChoice?.let { resolved ->
            SpendLabels.period(
                resolved.period,
                SpendPeriod.istDate(state.nowEpochMs),
                Locale.getDefault(),
                ResSpendLabelText(resources),
                state.scopeName
            )
        } ?: getString(R.string.month_title)
        viewBinding.monthBridgeTitle.text = getString(R.string.month_bridge_headline, periodName)
        viewBinding.monthBridgeLines.removeAllViews()
        val ink: Int = ContextCompat.getColor(requireContext(), R.color.screens_ink)
        val softInk: Int = ContextCompat.getColor(requireContext(), R.color.screens_ink_soft)
        for (line: BridgeDisplayLine in bridgeDisplayLines(bridge)) {
            val lineColor: Int = if (line.isStrong || line.line == BridgeLine.MONEY_OUT) ink else softInk
            val label: String = getString(line.labelRes)
            val amount: String = line.sign + money(line.amountMinor)
            val row: LinearLayout = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = resources.getDimensionPixelSize(R.dimen.size_touch_min)
                isClickable = true
                isFocusable = true
                contentDescription = "$label, $amount"
                val ripple: android.util.TypedValue = android.util.TypedValue()
                requireContext().theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
                setBackgroundResource(ripple.resourceId)
            }
            val labelView: TextView = TextView(requireContext()).apply {
                setTextAppearance(
                    if (line.isStrong) R.style.TextAppearance_Ftracker_Label_L else R.style.TextAppearance_Ftracker_Body_M
                )
                text = label
                setTextColor(lineColor)
            }
            val amountView: TextView = TextView(requireContext()).apply {
                setTextAppearance(
                    if (line.isStrong) R.style.TextAppearance_Ftracker_Label_L else R.style.TextAppearance_Ftracker_Body_M
                )
                text = amount
                setTextColor(lineColor)
            }
            row.addView(labelView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(amountView)
            row.setOnClickListener { target: View ->
                HapticFeedbacks.performClick(target)
                SpendBridgeSheet.showRows(
                    this,
                    label,
                    bridge,
                    bridge.rows.getValue(line.line),
                    { id: String, note: String?, tags: List<String> ->
                        viewModel.onEvent(HomeEvent.SetTags(id, note, tags))
                    }
                )
            }
            viewBinding.monthBridgeLines.addView(row)
        }
        viewBinding.monthBridgeTransfer.isVisible = bridge.transferMinor > 0L
        viewBinding.monthBridgeTransfer.text = getString(R.string.month_bridge_transfer, money(bridge.transferMinor))
        viewBinding.monthBridgeTransfer.setOnClickListener { target: View ->
            HapticFeedbacks.performClick(target)
            SpendBridgeSheet.showRows(
                this,
                getString(R.string.home_bridge_own_transfer),
                bridge,
                bridge.rows.getValue(BridgeLine.TRANSFER),
                { id: String, note: String?, tags: List<String> ->
                    viewModel.onEvent(HomeEvent.SetTags(id, note, tags))
                }
            )
        }
        val switch: MaterialSwitch = viewBinding.monthBridgeInvestmentsSwitch
        switch.setOnCheckedChangeListener(null)
        switch.isChecked = state.spendChoice.hideInvestments
        switch.contentDescription = getString(R.string.month_bridge_switch_description)
        switch.setOnCheckedChangeListener { _, hide: Boolean ->
            viewModel.onEvent(HomeEvent.SetSpendChoice(state.spendChoice.copy(hideInvestments = hide)))
        }
        viewBinding.monthBridgeInvestmentHint.text = getString(
            if (bridge.investmentMinor == 0L) R.string.month_bridge_no_investments else R.string.home_bridge_hide_investments_hint
        )
    }

    private fun bridgeDisplayLines(bridge: SpendBridge): List<BridgeDisplayLine> = listOfNotNull(
        BridgeDisplayLine(BridgeLine.MONEY_OUT, R.string.home_bridge_money_out, bridge.moneyOutMinor, "", false),
        BridgeDisplayLine(BridgeLine.OWN_TRANSFER, R.string.home_bridge_own_transfer, bridge.ownTransferMinor, "−", false)
            .takeIf { bridge.ownTransferMinor > 0L },
        BridgeDisplayLine(BridgeLine.BILL_PAYMENT, R.string.home_bridge_bill_payment, bridge.billPaymentMinor, "−", false)
            .takeIf { bridge.billPaymentMinor > 0L },
        BridgeDisplayLine(
            BridgeLine.INVESTMENT,
            if (bridge.investmentsHidden) R.string.home_bridge_investment_hidden else R.string.home_bridge_investment,
            bridge.investmentMinor,
            if (bridge.investmentsHidden) "−" else "",
            false
        ).takeIf { bridge.investmentMinor > 0L },
        BridgeDisplayLine(BridgeLine.GROSS, R.string.home_bridge_gross, bridge.grossMinor, "=", true),
        BridgeDisplayLine(BridgeLine.REFUND, R.string.home_bridge_refund, bridge.refundMinor, "−", false)
            .takeIf { bridge.refundMinor > 0L },
        BridgeDisplayLine(BridgeLine.CASHBACK, R.string.home_bridge_cashback, bridge.cashbackMinor, "−", false)
            .takeIf { bridge.cashbackMinor > 0L },
        BridgeDisplayLine(BridgeLine.SPLIT_PAYBACK, R.string.home_bridge_split_payback, bridge.splitPaybackMinor, "−", false)
            .takeIf { bridge.splitPaybackMinor > 0L },
        BridgeDisplayLine(BridgeLine.NET, R.string.home_bridge_net, bridge.netMinor, "=", true),
        BridgeDisplayLine(BridgeLine.ONE_OFF, R.string.home_bridge_one_off, bridge.oneOffMinor, "", false)
            .takeIf { bridge.oneOffMinor > 0L },
        BridgeDisplayLine(BridgeLine.EVERYDAY, R.string.home_bridge_everyday, bridge.everydayMinor, "=", true)
    )

    private fun renderSection(viewBinding: FragmentMonthBinding): Unit {
        val selectedTabId: Int = when (section) {
            MonthSection.WHAT_CHANGED -> R.id.monthWhatChangedTab
            MonthSection.BUDGETS -> R.id.monthBudgetsTab
            MonthSection.ADDS_UP -> R.id.monthAddsUpTab
        }
        viewBinding.monthTabs.check(selectedTabId)
        viewBinding.whatChangedPanel.isVisible = section == MonthSection.WHAT_CHANGED
        viewBinding.budgetsPanel.isVisible = section == MonthSection.BUDGETS
        viewBinding.addsUpPanel.isVisible = section == MonthSection.ADDS_UP
    }

    private fun showMoreActions(anchor: View): Unit {
        val state: HomeUiState = viewModel.uiState.value
        val menu: PopupMenu = PopupMenu(requireContext(), anchor)
        menu.menu.add(Menu.NONE, 1, 1, getString(R.string.month_menu_search))
        menu.menu.add(Menu.NONE, 2, 2, getString(R.string.month_menu_inbox))
        menu.menu.add(Menu.NONE, 3, 3, getString(R.string.month_menu_accounts))
        if (!state.isListenerEnabled) {
            menu.menu.add(Menu.NONE, 4, 4, getString(R.string.month_menu_capture))
        }
        menu.setOnMenuItemClickListener { item: MenuItem ->
            when (item.itemId) {
                1 -> findNavController().navigate(R.id.action_global_spends)
                2 -> viewModel.onEvent(HomeEvent.OpenInbox)
                3 -> viewModel.onEvent(HomeEvent.OpenAccounts)
                4 -> showListenerTrustDialog()
            }
            true
        }
        menu.show()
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
                findNavController().navigate(R.id.action_global_notifications)
            }
            HomeEffect.OpenAccounts -> {
                findNavController().navigate(R.id.action_global_accounts)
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
