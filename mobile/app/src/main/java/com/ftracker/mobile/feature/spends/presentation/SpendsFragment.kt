package com.ftracker.mobile.feature.spends.presentation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.ftracker.mobile.MainActivity
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.core.ui.components.ToastModel
import com.ftracker.mobile.core.ui.components.ToastType
import com.ftracker.mobile.databinding.FragmentSpendsBinding
import com.ftracker.mobile.databinding.SheetOrganiseBinding
import com.ftracker.mobile.databinding.SheetSpendFiltersBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.LedgerCategories
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.presentation.EditTransactionDialog
import com.ftracker.mobile.feature.transactions.presentation.LedgerItems
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.datepicker.MaterialDatePicker
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

class SpendsFragment : Fragment() {
    private var binding: FragmentSpendsBinding? = null
    private val viewModel: SpendsViewModel by viewModels()
    private val adapter: SpendsAdapter = SpendsAdapter { row: TransactionEntity -> showEditDialog(row) }
    private var showAllCategories: Boolean = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return FragmentSpendsBinding.inflate(inflater, container, false).also { binding = it }.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val screen: FragmentSpendsBinding = requireNotNull(binding)
        screen.spendsList.layoutManager = LinearLayoutManager(requireContext())
        screen.spendsList.adapter = adapter
        screen.spendsFilterButton.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            showFilters(viewModel.uiState.value)
        }
        screen.spendsOrganiseButton.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            showOrganiseSheet()
        }
        screen.spendsSearchClear.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            screen.spendsSearchInput.text?.clear()
        }
        screen.spendsInboxBanner.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            findNavController().navigate(R.id.action_global_notifications)
        }
        screen.spendsSearchInput.doAfterTextChanged { text ->
            screen.spendsSearchClear.isVisible = !text.isNullOrEmpty()
            viewModel.onEvent(SpendsEvent.QueryChanged(text?.toString().orEmpty()))
        }
        screen.spendsEmptyPrimary.setOnClickListener { button: View ->
            HapticFeedbacks.performConfirm(button)
            onEmptyPrimary(viewModel.uiState.value)
        }
        screen.spendsEmptySecondary.setOnClickListener { button: View ->
            HapticFeedbacks.performClick(button)
            findNavController().navigate(R.id.action_global_add)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state: SpendsUiState -> render(state) }
                }
                launch {
                    viewModel.effects.collect { effect: SpendsEffect -> handleEffect(effect) }
                }
            }
        }
        if (arguments?.getBoolean(ARG_FOCUS_SEARCH, false) == true) {
            // Consumed once, so a view recreation does not grab focus again.
            arguments?.remove(ARG_FOCUS_SEARCH)
            screen.spendsSearchInput.post {
                screen.spendsSearchInput.requestFocus()
                requireContext().getSystemService(InputMethodManager::class.java)
                    .showSoftInput(screen.spendsSearchInput, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    override fun onDestroyView(): Unit {
        binding?.spendsList?.adapter = null
        binding = null
        super.onDestroyView()
    }

    private fun render(state: SpendsUiState): Unit {
        val screen: FragmentSpendsBinding = binding ?: return
        if (screen.spendsSearchInput.text?.toString().orEmpty() != state.query) {
            screen.spendsSearchInput.setText(state.query)
        }
        screen.spendsSearchClear.isVisible = state.query.isNotEmpty()
        val inboxMatch: TransactionInboxItem? = state.pendingInboxMatches.firstOrNull()
        screen.spendsInboxBanner.isVisible = state.query.isNotBlank() && inboxMatch != null
        if (inboxMatch != null) {
            screen.spendsInboxBannerTitle.text = resources.getQuantityString(
                R.plurals.spends_inbox_matches,
                state.pendingInboxMatches.size,
                state.pendingInboxMatches.size
            )
            val amount: String = inboxMatch.amountMinor?.let { minor ->
                MoneyFormats.formatAbsolute(minor, inboxMatch.currencyCode ?: "INR")
            }.orEmpty()
            screen.spendsInboxBannerSubtitle.text = getString(
                if (inboxMatch.isPossibleDuplicate) R.string.spends_inbox_match_duplicate
                else R.string.spends_inbox_match_pending,
                amount
            )
        }
        screen.spendsLoading.isVisible = !state.isLoaded
        screen.spendsSubtitle.text = if (state.query.isNotBlank()) {
            searchSubtitle(state.result)
        } else {
            getString(
                R.string.spends_subtitle_month,
                rangeLabel(state.filters.range),
                MoneyFormats.formatAbsolute(state.result.spendMinor.coerceAtLeast(0L), "INR")
            )
        }
        renderQuickFilters(screen.spendsQuickFilters, state)
        adapter.submit(state.result.sections, state.accounts, state.categories, state.nowEpochMs)
        val isEmpty: Boolean = state.isLoaded && state.result.sections.isEmpty()
        screen.spendsEmptyState.isVisible = isEmpty
        screen.spendsList.isVisible = state.result.sections.isNotEmpty()
        if (isEmpty) {
            val hasQuery: Boolean = state.query.isNotBlank()
            val hasOtherFilters: Boolean = state.filters.accountId != null ||
                state.filters.cashOnly || state.filters.categoryId != null || state.filters.kind != null
            screen.spendsEmptyTitle.text = when {
                hasQuery -> getString(R.string.spends_empty_search_title, state.query.trim())
                hasOtherFilters -> getString(R.string.spends_empty_filter_title)
                else -> getString(R.string.spends_empty_month_title)
            }
            screen.spendsEmptyBody.text = when {
                hasQuery -> getString(R.string.spends_empty_search_body)
                hasOtherFilters -> getString(R.string.spends_empty_filter_body)
                else -> getString(R.string.spends_empty_month_body)
            }
            screen.spendsEmptyPrimary.text = getString(
                when {
                    hasQuery || hasOtherFilters -> R.string.spends_search_everything
                    else -> R.string.spends_go_to_inbox
                }
            )
            screen.spendsEmptySecondary.isVisible = true
            screen.spendsEmptySecondary.text = getString(R.string.spends_add_cash)
            earlierMonth(state)?.let { earlier ->
                val shown: YearMonth = (state.filters.range as SpendsRange.Month).month
                screen.spendsEmptyTitle.text = getString(R.string.spends_empty_new_month_title, monthLabel(shown))
                screen.spendsEmptyBody.text = getString(R.string.spends_empty_new_month_body)
                screen.spendsEmptyPrimary.text = getString(R.string.spends_see_month, monthLabel(earlier))
            }
        } else {
            screen.spendsEmptySecondary.isVisible = false
        }
    }

    private fun renderQuickFilters(group: ChipGroup, state: SpendsUiState): Unit {
        group.removeAllViews()
        val filters: SpendsFilters = state.filters
        val hasActiveFilters: Boolean = filters.accountId != null || filters.cashOnly ||
            filters.categoryId != null || filters.kind != null
        group.isVisible = state.query.isBlank() || hasActiveFilters
        if (state.query.isNotBlank() && !hasActiveFilters) {
            return
        }
        addQuickFilter(group, rangeLabel(filters.range), filters.range !is SpendsRange.Month) {
            showFilters(state)
        }
        if (state.query.isBlank() || filters.accountId != null || filters.cashOnly) {
            val accountName: String = when {
                filters.cashOnly -> getString(R.string.spends_cash)
                filters.accountId != null -> state.accounts.firstOrNull { it.id == filters.accountId }?.displayName
                    ?: getString(R.string.spends_all_accounts)
                else -> getString(R.string.spends_all_accounts)
            }
            addQuickFilter(group, accountName, filters.accountId != null || filters.cashOnly) {
                showFilters(state)
            }
        }
        if (state.query.isBlank() || filters.categoryId != null) {
            val categoryName: String = filters.categoryId?.let { id ->
                state.categories.firstOrNull { category -> category.id == id }?.label ?: LedgerCategories.label(id)
            } ?: getString(R.string.spends_any_category)
            addQuickFilter(group, categoryName, filters.categoryId != null) { showFilters(state) }
        }
        if (state.query.isBlank() || filters.kind != null) {
            val kindName: String = filters.kind?.let { kind -> getString(kind.labelResId()) }
                ?: getString(R.string.spends_any_kind)
            addQuickFilter(group, kindName, filters.kind != null) { showFilters(state) }
        }
    }

    private fun addQuickFilter(
        group: ChipGroup,
        label: String,
        isActive: Boolean,
        onClick: () -> Unit
    ): Unit {
        val chip: Chip = createChip(label, isChecked = isActive, singleChoice = true)
        chip.setOnClickListener { onClick() }
        group.addView(chip)
    }

    private fun showFilters(state: SpendsUiState): Unit {
        val dialog: BottomSheetDialog = BottomSheetDialog(
            requireContext(),
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        val sheet: SheetSpendFiltersBinding = SheetSpendFiltersBinding.inflate(layoutInflater)
        dialog.setContentView(sheet.root)
        var pending: SpendsFilters = state.filters
        showAllCategories = false
        fun rebuild(): Unit {
            renderWhenChips(sheet.spendsWhenChips, state, pending) { next ->
                pending = pending.copy(range = next)
                rebuild()
            }
            renderAccountChips(sheet.spendsAccountChips, state.accounts, pending) { accountId, cash ->
                pending = pending.copy(accountId = accountId, cashOnly = cash)
                rebuild()
            }
            renderCategoryChips(sheet.spendsCategoryChips, state.categories, pending, showAllCategories) { categoryId, showMore ->
                if (showMore) {
                    showAllCategories = !showAllCategories
                } else {
                    pending = pending.copy(categoryId = categoryId)
                }
                rebuild()
            }
            renderKindChips(sheet.spendsKindChips, pending) { kind ->
                pending = pending.copy(kind = kind)
                rebuild()
            }
            val result: SpendsListResult = SpendsListBuilder.build(
                state.transactions,
                state.accounts,
                state.categories,
                state.query,
                pending,
                state.nowEpochMs
            )
            sheet.spendsFilterApply.text = getString(
                R.string.spends_filter_apply,
                resources.getQuantityString(
                    R.plurals.spends_filter_show,
                    result.rowCount,
                    result.rowCount,
                    MoneyFormats.formatAbsolute(result.spendMinor.coerceAtLeast(0L), "INR")
                )
            )
        }
        sheet.spendsFilterClear.setOnClickListener {
            pending = SpendsFilters(SpendsRange.Month(YearMonth.from(SpendPeriod.istDate(state.nowEpochMs))))
            showAllCategories = false
            rebuild()
        }
        sheet.spendsFilterApply.setOnClickListener {
            viewModel.onEvent(SpendsEvent.FiltersChanged(pending))
            dialog.dismiss()
        }
        renderCategoryChips(sheet.spendsCategoryChips, state.categories, pending, showAllCategories) { categoryId, showMore ->
            if (showMore) {
                showAllCategories = !showAllCategories
            } else {
                pending = pending.copy(categoryId = categoryId)
            }
            rebuild()
        }
        rebuild()
        dialog.setOnShowListener {
            dialog.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
        }
        dialog.show()
    }

    private fun renderWhenChips(
        group: ChipGroup,
        state: SpendsUiState,
        filters: SpendsFilters,
        onRange: (SpendsRange) -> Unit
    ): Unit {
        group.removeAllViews()
        val currentMonth: YearMonth = YearMonth.from(SpendPeriod.istDate(state.nowEpochMs))
        val months: List<YearMonth> = (state.result.monthsWithRows + currentMonth)
            .distinct()
            .sortedDescending()
        months.forEach { month ->
            val range: SpendsRange = SpendsRange.Month(month)
            addChoice(group, monthLabel(month), filters.range == range) { onRange(range) }
        }
        addChoice(group, getString(R.string.spends_last_30_days), filters.range == SpendsRange.Last30Days) {
            onRange(SpendsRange.Last30Days)
        }
        addChoice(group, getString(R.string.spends_pick_dates), filters.range is SpendsRange.Dates) {
            showDatePicker(filters.range as? SpendsRange.Dates) { range -> onRange(range) }
        }
    }

    private fun renderAccountChips(
        group: ChipGroup,
        accounts: List<AccountEntity>,
        filters: SpendsFilters,
        onAccount: (String?, Boolean) -> Unit
    ): Unit {
        group.removeAllViews()
        addChoice(
            group,
            getString(R.string.spends_all_accounts),
            filters.accountId == null && !filters.cashOnly
        ) { onAccount(null, false) }
        accounts.filter { account ->
            account.deletedAtEpochMs == null && !account.isArchived
        }.forEach { account ->
            addChoice(group, account.displayName, filters.accountId == account.id) {
                onAccount(account.id, false)
            }
        }
        addChoice(group, getString(R.string.spends_cash), filters.cashOnly) { onAccount(null, true) }
    }

    private fun renderCategoryChips(
        group: ChipGroup,
        categories: List<LedgerCategory>,
        filters: SpendsFilters,
        showAll: Boolean,
        onCategory: (String?, Boolean) -> Unit
    ): Unit {
        group.removeAllViews()
        addChoice(group, getString(R.string.spends_any_category), filters.categoryId == null) {
            onCategory(null, false)
        }
        val sorted: List<LedgerCategory> = categories.sortedBy { category -> category.label.lowercase(Locale.getDefault()) }
        val initiallyShown: List<LedgerCategory> = if (sorted.size <= 6) {
            sorted
        } else {
            (sorted.take(5) + sorted.firstOrNull { it.id == filters.categoryId }).filterNotNull().distinctBy { it.id }
        }
        val visible: List<LedgerCategory> = if (showAll) sorted else initiallyShown
        visible.forEach { category ->
            addChoice(group, category.label, filters.categoryId == category.id) {
                onCategory(category.id, false)
            }
        }
        if (sorted.size > 6) {
            addChoice(group, getString(R.string.spends_more_categories), false) {
                onCategory(null, true)
            }
        }
    }

    private fun renderKindChips(
        group: ChipGroup,
        filters: SpendsFilters,
        onKind: (SpendsKind?) -> Unit
    ): Unit {
        group.removeAllViews()
        addChoice(group, getString(R.string.spends_any_kind), filters.kind == null) { onKind(null) }
        SpendsKind.entries.forEach { kind ->
            addChoice(group, getString(kind.labelResId()), filters.kind == kind) { onKind(kind) }
        }
    }

    private fun addChoice(
        group: ChipGroup,
        label: String,
        isChecked: Boolean,
        onClick: () -> Unit
    ): Unit {
        val chip: Chip = createChip(label, isChecked, singleChoice = true)
        chip.setOnClickListener { onClick() }
        group.addView(chip)
    }

    private fun createChip(label: String, isChecked: Boolean, singleChoice: Boolean): Chip =
        Chip(requireContext(), null, com.google.android.material.R.attr.chipStyle).apply {
            text = label
            isCheckable = singleChoice
            if (singleChoice) {
                setChecked(isChecked)
            }
            isClickable = true
            isFocusable = true
            chipMinHeight = resources.getDimension(R.dimen.comp_filter_chip_height)
            chipCornerRadius = resources.getDimension(R.dimen.radius_full)
            setChipBackgroundColorResource(R.color.component_filter_chip_bg)
            setChipStrokeColorResource(R.color.component_filter_chip_stroke)
            setChipStrokeWidth(resources.getDimension(R.dimen.comp_stroke))
            setTextColor(resources.getColorStateList(R.color.component_filter_chip_fg, null))
            setTextAppearance(R.style.TextAppearance_Ftracker_Label_M)
            setOnClickListener { }
        }

    private fun showDatePicker(initial: SpendsRange.Dates?, onSelected: (SpendsRange) -> Unit): Unit {
        val currentDate: LocalDate = SpendPeriod.istDate(viewModel.uiState.value.nowEpochMs)
        val start: LocalDate = initial?.start ?: currentDate.withDayOfMonth(1)
        val end: LocalDate = initial?.endInclusive ?: currentDate
        val selection: androidx.core.util.Pair<Long, Long> = androidx.core.util.Pair(
            start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            end.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        val picker: MaterialDatePicker<androidx.core.util.Pair<Long, Long>> = MaterialDatePicker.Builder.dateRangePicker()
            .setTitleText(R.string.spends_pick_dates)
            .setSelection(selection)
            .build()
        picker.addOnPositiveButtonClickListener { selected ->
            if (selected != null) {
                val start: LocalDate = Instant.ofEpochMilli(selected.first).atZone(ZoneOffset.UTC).toLocalDate()
                val end: LocalDate = Instant.ofEpochMilli(selected.second).atZone(ZoneOffset.UTC).toLocalDate()
                onSelected(SpendsRange.Dates(start, end))
            }
        }
        picker.show(childFragmentManager, "spends-date-range")
    }

    private fun showOrganiseSheet(): Unit {
        val dialog: BottomSheetDialog = BottomSheetDialog(
            requireContext(),
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        val sheet: SheetOrganiseBinding = SheetOrganiseBinding.inflate(layoutInflater)
        dialog.setContentView(sheet.root)
        sheet.spendsOrganiseClose.setOnClickListener { dialog.dismiss() }
        sheet.spendsOrganiseMerchants.setOnClickListener {
            openDestination(R.id.action_global_counterparties, dialog)
        }
        sheet.spendsOrganiseRules.setOnClickListener {
            openDestination(R.id.action_global_rules, dialog)
        }
        sheet.spendsOrganiseCategories.setOnClickListener {
            openDestination(R.id.action_global_categories, dialog)
        }
        sheet.spendsOrganiseBudgets.setOnClickListener {
            openDestination(R.id.action_global_budgets, dialog)
        }
        sheet.spendsOrganiseExport.setOnClickListener {
            openDestination(R.id.action_global_settings, dialog)
        }
        dialog.show()
    }

    private fun openDestination(actionId: Int, dialog: BottomSheetDialog): Unit {
        dialog.dismiss()
        findNavController().navigate(actionId)
    }

    private fun showEditDialog(row: TransactionEntity): Unit {
        val state: SpendsUiState = viewModel.uiState.value
        val item: TransactionInboxItem = LedgerItems.fromEntity(row, state.accounts)
        EditTransactionDialog.show(
            fragment = this,
            item = item,
            accounts = state.accounts,
            categories = state.categories,
            onDelete = { viewModel.onEvent(SpendsEvent.DeleteTransaction(row.id)) },
            onSave = { update -> viewModel.onEvent(SpendsEvent.SaveTransaction(update)) }
        )
    }

    private fun onEmptyPrimary(state: SpendsUiState): Unit {
        val earlier: YearMonth? = earlierMonth(state)
        if (earlier != null) {
            viewModel.onEvent(SpendsEvent.FiltersChanged(state.filters.copy(range = SpendsRange.Month(earlier))))
        } else if (state.query.isNotBlank() || state.filters.accountId != null ||
            state.filters.cashOnly || state.filters.categoryId != null || state.filters.kind != null
        ) {
            viewModel.onEvent(
                SpendsEvent.FiltersChanged(
                    state.filters.copy(
                        accountId = null,
                        cashOnly = false,
                        categoryId = null,
                        kind = null,
                        range = SpendsRange.Month(YearMonth.from(SpendPeriod.istDate(state.nowEpochMs)))
                    )
                )
            )
        } else {
            findNavController().navigate(R.id.action_global_notifications)
        }
    }

    private fun handleEffect(effect: SpendsEffect): Unit {
        val activity: MainActivity = activity as? MainActivity ?: return
        when (effect) {
            is SpendsEffect.ShowUndo -> activity.showFeedbackToast(
                ToastModel(ToastType.UNDO, getString(effect.messageResId), getString(R.string.action_undo))
            ) {
                viewModel.onEvent(SpendsEvent.RestoreTransaction(effect.transactionId))
            }
            is SpendsEffect.ShowMessage -> activity.showFeedbackToast(
                ToastModel(
                    if (effect.messageResId == R.string.notification_action_failed) ToastType.ERROR else ToastType.SUCCESS,
                    getString(effect.messageResId),
                    null
                ),
                null
            )
        }
    }

    private fun searchSubtitle(result: SpendsListResult): String = when (result.searchSummary) {
        SpendsSearchSummary.SPEND -> getString(
            R.string.spends_subtitle_search,
            result.rowCount,
            MoneyFormats.formatAbsolute(result.spendMinor.coerceAtLeast(0L), "INR")
        )
        SpendsSearchSummary.TRANSFERS_ONLY -> resources.getQuantityString(
            R.plurals.spends_subtitle_search_transfers,
            result.rowCount,
            result.rowCount
        )
        SpendsSearchSummary.NOT_COUNTED -> getString(R.string.spends_subtitle_search_not_counted, result.rowCount)
    }

    private fun rangeLabel(range: SpendsRange): String = when (range) {
        is SpendsRange.Month -> monthLabel(range.month)
        SpendsRange.Last30Days -> getString(R.string.spends_last_30_days)
        is SpendsRange.Dates -> getString(
            R.string.spends_date_range,
            range.start.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())),
            range.endInclusive.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
        )
    }

    private fun monthLabel(month: YearMonth): String {
        val today: LocalDate = SpendPeriod.istDate(viewModel.uiState.value.nowEpochMs)
        val pattern: String = if (month.year == today.year) "LLLL" else "LLLL yyyy"
        return month.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
    }

    /** The newest month with spends, when the screen is empty only because the shown month has none. */
    private fun earlierMonth(state: SpendsUiState): YearMonth? {
        val filters: SpendsFilters = state.filters
        val isPlainMonth: Boolean = state.query.isBlank() && filters.accountId == null && !filters.cashOnly &&
            filters.categoryId == null && filters.kind == null
        val shown: YearMonth = (filters.range as? SpendsRange.Month)?.month ?: return null
        return state.result.monthsWithRows.filter { month -> month < shown }.maxOrNull().takeIf { isPlainMonth }
    }

    private fun SpendsKind.labelResId(): Int = when (this) {
        SpendsKind.EVERYDAY -> R.string.spends_kind_everyday
        SpendsKind.ONE_OFF -> R.string.spends_kind_one_off
        SpendsKind.MONEY_IN -> R.string.spends_kind_money_in
        SpendsKind.MOVED -> R.string.spends_kind_moved
        SpendsKind.INVESTMENT -> R.string.spends_kind_investment
    }

    private companion object {
        /** Bundle boolean, set by Home to open Spends with the search box focused. */
        const val ARG_FOCUS_SEARCH: String = "focus_search"
    }
}
