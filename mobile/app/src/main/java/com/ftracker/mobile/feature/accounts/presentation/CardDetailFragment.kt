package com.ftracker.mobile.feature.accounts.presentation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.core.ui.components.SheetHeaderView
import com.ftracker.mobile.databinding.DialogPointValueBinding
import com.ftracker.mobile.databinding.DialogRewardEntryBinding
import com.ftracker.mobile.databinding.DialogUtilizationTargetBinding
import com.ftracker.mobile.databinding.FragmentCardDetailBinding
import com.ftracker.mobile.databinding.ItemRewardEntryBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity
import com.ftracker.mobile.feature.accounts.data.local.StatementSummaryEntity
import com.ftracker.mobile.feature.accounts.data.local.UtilizationTarget
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.ftracker.mobile.feature.accounts.domain.CardRewards
import com.ftracker.mobile.feature.accounts.domain.RewardsSummary
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import com.ftracker.mobile.feature.accounts.domain.StatementCost
import com.ftracker.mobile.feature.insights.domain.SpendLabels
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.LedgerCategories
import com.ftracker.mobile.feature.transactions.presentation.EditTransactionDialog
import com.ftracker.mobile.feature.transactions.presentation.LedgerItems
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.ftracker.mobile.databinding.ItemScreensCategoryTileBinding
import com.ftracker.mobile.core.ui.components.CategoryVisuals
import com.ftracker.mobile.core.ui.components.ListRowModel
import com.ftracker.mobile.core.ui.components.ListRowTrailing
import com.ftracker.mobile.core.ui.components.ListRowView
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.launch

class CardDetailFragment : Fragment() {
    private var binding: FragmentCardDetailBinding? = null
    private val viewModel: CardDetailViewModel by viewModels()
    private val transferTitleFor: (TransactionEntity) -> String? = { row ->
        // Name the other side of the move, not the account being viewed.
        val state: CardDetailUiState = viewModel.uiState.value
        val otherId: String? =
            if (row.accountId == state.account?.id) row.transferCounterpartyAccountId else row.accountId
        val otherName: String? = state.accounts.firstOrNull { account -> account.id == otherId }?.displayName
        val isIncoming: Boolean = row.accountId != state.account?.id
        when {
            otherName != null && isIncoming ->
                getString(R.string.card_detail_transfer_in_from, otherName)
            otherName != null ->
                getString(R.string.card_detail_transfer_out_to, otherName)
            isIncoming -> getString(R.string.card_detail_transfer_in)
            else -> getString(R.string.card_detail_transfer_out)
        }
    }
    private val activityAdapter: CardDetailActivityAdapter = CardDetailActivityAdapter(
        onClick = ::showActivityEditDialog,
        transferTitleFor = transferTitleFor
    )
    private val sinceBillAdapter: CardDetailActivityAdapter = CardDetailActivityAdapter(
        onClick = ::showActivityEditDialog,
        transferTitleFor = transferTitleFor
    )
    private val paymentAdapter: CardDetailActivityAdapter = CardDetailActivityAdapter(
        onClick = ::showActivityEditDialog,
        transferTitleFor = transferTitleFor
    )
    private val statementsAdapter: CardDetailStatementsAdapter = CardDetailStatementsAdapter { statement ->
        viewModel.selectBillOption("statement:${statement.id}")
    }
    private var activeTabId: Int = R.id.tabSpends
    private var isShowingPoints: Boolean = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentCardDetailBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentCardDetailBinding = binding!!
        viewBinding.cardDetailToolbar.setNavigationOnClickListener {
            findNavController().popBackStack()
        }
        val optionsItem: MenuItem = viewBinding.cardDetailToolbar.menu.add(
            Menu.NONE,
            MENU_OPTIONS,
            Menu.NONE,
            R.string.card_detail_options
        ).apply {
            setIcon(R.drawable.ic_card_more)
            setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            contentDescription = getString(R.string.card_detail_options)
        }
        viewBinding.cardDetailToolbar.setNavigationIconTint(
            requireContext().getColor(R.color.c_text_on_hero)
        )
        viewBinding.cardDetailToolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == optionsItem.itemId) {
                showOptionsSheet()
                true
            } else {
                false
            }
        }
        viewBinding.pointsToolbar.setNavigationOnClickListener { showPointsScreen(false) }
        viewBinding.activityList.adapter = activityAdapter
        viewBinding.sinceLastBillList.adapter = sinceBillAdapter
        viewBinding.paymentHistoryList.adapter = paymentAdapter
        viewBinding.statementsList.adapter = statementsAdapter
        viewBinding.activityMoreButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            viewModel.onEvent(AccountsEvent.LoadMoreActivity)
        }
        viewBinding.billPickerButton.setOnClickListener { showBillPicker() }
        viewBinding.accountDetailTabs.setOnCheckedChangeListener { _, checkedId ->
            activeTabId = checkedId
            render(viewModel.uiState.value)
        }
        viewBinding.ownAccountRow.setOnCheckedChange { isOwn ->
            viewModel.onEvent(AccountsEvent.SetOwnAccount(isOwn))
        }
        viewBinding.pointsToolbar.setSubtitle(R.string.card_detail_points_value_unknown)
        viewBinding.mergeCardRow.setOnClickListener { row ->
            HapticFeedbacks.performClick(row)
            val state: CardDetailUiState = viewModel.uiState.value
            val account: AccountEntity = state.account ?: return@setOnClickListener
            showMergePicker(account, state.accounts)
        }
        viewBinding.editAccountButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            showEditAccount()
        }
        viewBinding.editAccountButtonBank.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            showEditAccount()
        }
        viewBinding.accountIdentifiersButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            openAccountIdentifiers()
        }
        viewBinding.accountIdentifiersButtonBank.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            openAccountIdentifiers()
        }
        viewBinding.billDayButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            showEditAccount()
        }
        viewBinding.pointsSummaryButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            showPointsScreen(true)
        }
        viewBinding.utilizationTargetButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            val account: AccountEntity = viewModel.uiState.value.account ?: return@setOnClickListener
            showUtilizationTargetDialog(account)
        }
        viewBinding.rewardsSetValueButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            val account: AccountEntity = viewModel.uiState.value.account ?: return@setOnClickListener
            showPointValueDialog(account)
        }
        viewBinding.rewardsAddEntryButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            showRewardEntryDialog()
        }
        viewBinding.markPaidButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            val statementId: String = viewModel.uiState.value.selectedBill?.option?.statement?.id
                ?: return@setOnClickListener
            RecordPaymentSheet.show(parentFragmentManager, statementId)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state -> render(state) }
                }
                launch {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            is AccountsEffect.MergeConflict -> {
                                val date: String = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                                    .withLocale(resources.configuration.locales[0])
                                    .format(SpendPeriod.istDate(effect.periodEndEpochMs))
                                MaterialAlertDialogBuilder(requireContext())
                                    .setMessage(getString(R.string.card_merge_conflict, date))
                                    .setPositiveButton(R.string.edit_save_account, null)
                                    .show()
                            }
                            is AccountsEffect.ShowMessage -> showAnchoredSnackbar(effect.messageResId)
                            is AccountsEffect.StatementMarkedPaid -> showAnchoredSnackbar(
                                messageResId = R.string.card_detail_marked_paid,
                                actionLabelRes = R.string.action_undo_paid,
                                onAction = {
                                    viewModel.onEvent(AccountsEvent.UndoMarkPaid(effect.previous))
                                }
                            )
                            is AccountsEffect.ActivityTransactionDeleted -> showAnchoredSnackbar(
                                messageResId = R.string.transaction_deleted,
                                actionLabelRes = R.string.action_undo,
                                onAction = {
                                    viewModel.onEvent(AccountsEvent.RestoreActivityTransaction(effect.transactionId))
                                }
                            )
                            is AccountsEffect.RewardEntryDeleted -> showAnchoredSnackbar(
                                messageResId = R.string.rewards_entry_deleted,
                                actionLabelRes = R.string.action_undo,
                                onAction = {
                                    viewModel.onEvent(AccountsEvent.RestoreRewardEntry(effect.entryId))
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onDestroyView(): Unit {
        binding = null
        super.onDestroyView()
    }

    private fun render(state: CardDetailUiState): Unit {
        val viewBinding: FragmentCardDetailBinding = binding ?: return
        if (!state.isReady) {
            return
        }
        val account: AccountEntity? = state.account
        if (account == null) {
            findNavController().popBackStack()
            return
        }
        val isCard: Boolean = account.kind == "CREDIT_CARD"
        val locale: Locale = resources.configuration.locales[0]
        val nowEpochMs: Long = System.currentTimeMillis()
        val art: Int = when (CardLook.of(account.colorHex, account.id)) {
            CardLook.INK -> R.drawable.art_card_ink
            CardLook.PLUM -> R.drawable.art_card_plum
            CardLook.EMBER -> R.drawable.art_card_ember
            CardLook.TEAL -> R.drawable.art_card_teal
        }
        viewBinding.accountArt.setBackgroundResource(art)
        viewBinding.cardNameText.text = account.displayName
        ViewCompat.setAccessibilityHeading(viewBinding.cardNameText, true)
        val bankOrKind: String = account.bankCode?.takeIf { value -> value.isNotBlank() && value != "UNKNOWN" }
            ?: AccountCopy.kindLabel(requireContext(), account.kind)
        viewBinding.cardMetaText.text = getString(
            R.string.card_detail_art_meta,
            bankOrKind,
            account.lastDigits.orEmpty()
        )
        viewBinding.cardMetaText.isVisible = viewBinding.cardMetaText.text.toString() != account.displayName
        viewBinding.tabPayments.text = getString(
            if (isCard) R.string.card_detail_tab_payments else R.string.card_detail_tab_in_out
        )
        viewBinding.tabCard.text = getString(
            if (isCard) R.string.card_detail_tab_card else R.string.card_detail_tab_account
        )
        viewBinding.tabPayments.isVisible = true
        viewBinding.billPickerButton.isVisible = true
        viewBinding.billPickerButton.isClickable = isCard
        viewBinding.billPickerButton.isFocusable = isCard
        viewBinding.billPickerButton.text = if (isCard) {
            billPickerLabel(state, locale)
        } else {
            val month: String = DateTimeFormatter.ofPattern("MMMM", locale)
                .format(SpendPeriod.istDate(nowEpochMs))
            getString(R.string.card_detail_bank_spent_in, month)
        }
        viewBinding.summaryOutstandingText.text = if (isCard) {
            val amountMinor: Long = state.selectedBill?.amountMinor
                ?: state.metrics?.outstandingMinor
                ?: 0L
            MoneyFormats.formatAbsolute(amountMinor, account.currencyCode)
        } else {
            MoneyFormats.formatAbsolute(state.bankSpendMinor, account.currencyCode)
        }
        viewBinding.markPaidButton.isVisible = isCard &&
            state.selectedBill?.option?.statement?.let { row ->
                row.status != "PAID" && (row.totalDueMinor - row.paidMinor) > 0L
            } == true
        viewBinding.markPaidButton.contentDescription = getString(R.string.card_detail_paid_cta_full)
        if (isCard) {
            val statement: CardStatementEntity? = state.selectedBill?.option?.statement
            viewBinding.summaryMetricsText.isVisible = true
            viewBinding.summaryMetricsText.text = billSummary(state, statement, locale)
        } else {
            viewBinding.summaryMetricsText.isVisible = true
            viewBinding.summaryMetricsText.text = getString(R.string.card_detail_bank_moves_hint)
            viewBinding.bankMoneyInRow.bindValue(
                R.string.card_detail_bank_money_in_row,
                null,
                R.drawable.ic_arrow_down_left,
                MoneyFormats.formatAbsolute(state.bankMoneyInMinor, account.currencyCode)
            )
            viewBinding.bankMovedInRow.bindValue(
                R.string.card_detail_bank_moved_in_row,
                R.string.card_detail_bank_transfers_hint,
                R.drawable.ic_arrow_down_left,
                MoneyFormats.formatAbsolute(state.bankMovedInMinor, account.currencyCode)
            )
            viewBinding.bankSpentRow.bindValue(
                R.string.card_detail_bank_spent_row,
                null,
                R.drawable.ic_receipt,
                MoneyFormats.formatAbsolute(state.bankSpendMinor, account.currencyCode)
            )
            viewBinding.bankCardBillsRow.bindValue(
                R.string.card_detail_bank_card_bills_row,
                R.string.card_detail_bank_card_bills_hint,
                R.drawable.ic_wallet,
                MoneyFormats.formatAbsolute(state.bankCardBillsMinor, account.currencyCode)
            )
            viewBinding.bankTransfersRow.bindValue(
                R.string.card_detail_bank_transfers_row,
                R.string.card_detail_bank_transfers_hint,
                R.drawable.ic_arrow_left_right,
                MoneyFormats.formatAbsolute(state.bankOtherTransfersMinor, account.currencyCode)
            )
            viewBinding.activityTitle.text = getString(R.string.card_detail_activity_title_bank)
            viewBinding.activityEmptyText.text = getString(R.string.card_detail_activity_empty_bank)
        }
        if (isCard) {
            viewBinding.activityTitle.text = getString(
                if (state.selectedBill?.option?.isSinceLastBill == true) {
                    R.string.card_detail_activity_title_since
                } else {
                    R.string.card_detail_activity_title_bill
                }
            )
            viewBinding.activityEmptyText.text = getString(R.string.card_detail_activity_empty_bill)
        }
        viewBinding.activityEmptyText.isVisible = state.activity.isEmpty()
        renderActivityHeader(viewBinding, state, account, locale)
        viewBinding.activityList.isVisible = state.activity.isNotEmpty()
        activityAdapter.submitList(state.activity)
        viewBinding.activityMoreButton.isVisible = state.hasMoreActivity
        renderSinceLastBill(viewBinding, state, account)
        renderCategoryTotals(viewBinding, state, account)
        renderPayments(viewBinding, state, account)
        renderCardSettings(viewBinding, state, account, locale)
        renderRewards(viewBinding, state, account.currencyCode, locale)
        renderTab(state)
        if (isShowingPoints && state.rewards == null) {
            showPointsScreen(false)
        }
    }

    private fun ListRowView.bindValue(titleRes: Int, subtitleRes: Int?, iconRes: Int, value: String): Unit {
        bind(
            ListRowModel(
                title = getString(titleRes),
                subtitle = subtitleRes?.let { res: Int -> getString(res) },
                iconRes = iconRes,
                trailing = ListRowTrailing.VALUE,
                value = value
            )
        )
        isClickable = false
        isFocusable = true
    }

    private fun ListRowView.bindLink(title: String, subtitle: String?, iconRes: Int): Unit {
        bind(
            ListRowModel(
                title = title,
                subtitle = subtitle,
                iconRes = iconRes,
                trailing = ListRowTrailing.CHEVRON
            )
        )
    }

    private fun renderActivityHeader(
        viewBinding: FragmentCardDetailBinding,
        state: CardDetailUiState,
        account: AccountEntity,
        locale: Locale
    ): Unit {
        val selected: CardDetailBillSelection? = state.selectedBill.takeIf { account.kind == "CREDIT_CARD" }
        viewBinding.activityAmount.isVisible = selected != null
        viewBinding.activityMeta.isVisible = selected != null
        if (selected == null) {
            return
        }
        viewBinding.activityAmount.text = MoneyFormats.formatAbsolute(
            selected.option.statement?.totalDueMinor ?: selected.amountMinor,
            account.currencyCode
        )
        val range: String = SpendLabels.range(
            selected.option.period.startDate,
            selected.option.period.endDateExclusive.minusDays(1),
            SpendPeriod.istDate(System.currentTimeMillis()),
            locale
        )
        viewBinding.activityMeta.text = resources.getQuantityString(
            R.plurals.card_detail_activity_meta_bill,
            selected.activity.size,
            range,
            selected.activity.size
        )
    }

    private fun renderTab(state: CardDetailUiState): Unit {
        val viewBinding: FragmentCardDetailBinding = binding ?: return
        val isCard: Boolean = state.account?.kind == "CREDIT_CARD"
        if (!isCard && activeTabId == R.id.tabPayments) {
            viewBinding.bankInOutSummary.isVisible = true
            viewBinding.categoryTotalsScroll.isVisible = false
        } else {
            viewBinding.bankInOutSummary.isVisible = false
        }
        viewBinding.spendsContent.isVisible =
            activeTabId == R.id.tabSpends || (!isCard && activeTabId == R.id.tabPayments)
        viewBinding.paymentsContent.isVisible = isCard && activeTabId == R.id.tabPayments
        viewBinding.cardContent.isVisible = isCard && activeTabId == R.id.tabCard
        viewBinding.accountContent.isVisible = !isCard && activeTabId == R.id.tabCard
        if (isShowingPoints) {
            viewBinding.accountScroll.isVisible = false
            viewBinding.pointsScroll.isVisible = true
        } else {
            viewBinding.accountScroll.isVisible = true
            viewBinding.pointsScroll.isVisible = false
        }
    }

    private fun renderCategoryTotals(
        viewBinding: FragmentCardDetailBinding,
        state: CardDetailUiState,
        account: AccountEntity
    ): Unit {
        val totals: Map<String?, Long> = if (account.kind == "CREDIT_CARD") {
            state.selectedBill?.breakdown?.byCategory.orEmpty()
        } else {
            state.bankCategoryTotals
        }
        val group = viewBinding.categoryTotalsGroup
        group.removeAllViews()
        val categories = totals.entries
            .filter { entry -> entry.value > 0L }
            .sortedByDescending { entry -> entry.value }
            .take(MAX_CATEGORY_CHIPS)
        for (entry in categories) {
            val categoryId: String? = entry.key
            val categoryLabel: String = categoryId?.let { id ->
                state.categories.firstOrNull { category -> category.id == id }?.label
                    ?: LedgerCategories.label(id)
            } ?: getString(R.string.edit_category_uncategorized)
            val tile: ItemScreensCategoryTileBinding =
                ItemScreensCategoryTileBinding.inflate(layoutInflater, group, true)
            tile.categoryTileIcon.setImageResource(CategoryVisuals.forId(categoryId).iconRes)
            tile.categoryTileLabel.text = categoryLabel
            tile.categoryTileAmount.text = MoneyFormats.formatAbsolute(entry.value, account.currencyCode)
            ViewCompat.setScreenReaderFocusable(tile.root, true)
        }
        viewBinding.categoryTotalsScroll.isVisible = activeTabId == R.id.tabSpends && categories.isNotEmpty()
    }

    private fun renderSinceLastBill(
        viewBinding: FragmentCardDetailBinding,
        state: CardDetailUiState,
        account: AccountEntity
    ): Unit {
        val since: CardDetailBillSelection? = state.sinceLastBill
        val showSince: Boolean = account.kind == "CREDIT_CARD" &&
            state.selectedBill?.option?.isSinceLastBill != true &&
            since != null && (since.activity.isNotEmpty() || since.breakdown.netMinor > 0L)
        viewBinding.sinceLastBillCard.isVisible = showSince
        if (!showSince) {
            return
        }
        val sinceBill: CardDetailBillSelection = requireNotNull(since)
        viewBinding.sinceLastBillTitle.text = getString(R.string.card_detail_activity_title_since)
        viewBinding.sinceLastBillMeta.text = getString(
            R.string.card_detail_activity_meta_since,
            SpendLabels.range(
                sinceBill.option.period.startDate,
                sinceBill.option.period.startDate,
                SpendPeriod.istDate(System.currentTimeMillis()),
                resources.configuration.locales[0]
            )
        )
        viewBinding.sinceLastBillAmount.text = MoneyFormats.formatAbsolute(
            sinceBill.breakdown.netMinor,
            account.currencyCode
        )
        sinceBillAdapter.submitList(sinceBill.activity.take(SINCE_ACTIVITY_LIMIT))
    }

    private fun renderPayments(
        viewBinding: FragmentCardDetailBinding,
        state: CardDetailUiState,
        account: AccountEntity
    ): Unit {
        val selected: CardDetailBillSelection? = state.selectedBill
        val statement: CardStatementEntity? = selected?.option?.statement
        if (statement != null) {
            val paid: String = MoneyFormats.formatAbsolute(statement.paidMinor, account.currencyCode)
            val total: String = MoneyFormats.formatAbsolute(statement.totalDueMinor, account.currencyCode)
            viewBinding.paymentProgressText.text = getString(
                R.string.card_detail_paid_summary,
                paid,
                total
            )
            val progress: Int = if (statement.totalDueMinor <= 0L) {
                0
            } else {
                ((statement.paidMinor.coerceAtLeast(0L) * 100L) / statement.totalDueMinor)
                    .coerceIn(0L, 100L)
                    .toInt()
            }
            viewBinding.paymentProgress.setProgressCompat(progress, false)
        }
        val paymentHistory: List<TransactionEntity> = selected?.paymentHistory.orEmpty()
        paymentAdapter.submitList(paymentHistory)
        viewBinding.paymentHistoryList.isVisible = paymentHistory.isNotEmpty()
        viewBinding.paymentHistoryTitle.isVisible = paymentHistory.isNotEmpty()
        val isNothingPaid: Boolean = paymentHistory.isEmpty() && (statement == null || statement.paidMinor <= 0L)
        viewBinding.paymentEmptyCard.isVisible = isNothingPaid
        viewBinding.paymentProgressCard.isVisible = statement != null && !isNothingPaid
        if (isNothingPaid) {
            viewBinding.paymentEmptyTitle.setText(
                if (statement == null) R.string.card_detail_no_bill_to_pay_yet else R.string.card_detail_no_payment_yet
            )
            viewBinding.paymentHint.setText(
                if (statement == null) R.string.card_detail_payment_hint_no_bill else R.string.card_detail_payment_hint
            )
        }
        viewBinding.statementsEmptyText.isVisible = state.statements.isEmpty()
        viewBinding.statementsList.isVisible = state.statements.isNotEmpty()
        statementsAdapter.submitList(state.statements)
    }

    private fun renderCardSettings(
        viewBinding: FragmentCardDetailBinding,
        state: CardDetailUiState,
        account: AccountEntity,
        locale: Locale
    ): Unit {
        val isCard: Boolean = account.kind == "CREDIT_CARD"
        val metrics = state.metrics
        val limit: Long? = account.creditLimitMinor?.takeIf { value -> isCard && value > 0L }
        val available: Long? = metrics?.availableMinor
        viewBinding.cardLimitText.text = if (limit != null && available != null) {
            getString(
                R.string.card_detail_card_limit,
                MoneyFormats.formatAbsolute(available, account.currencyCode),
                MoneyFormats.formatAbsolute(limit, account.currencyCode)
            )
        } else {
            getString(R.string.card_detail_card_limit_unknown)
        }
        val usedPct: Int = metrics?.utilizationPct ?: 0
        viewBinding.cardUtilizationProgress.progress = usedPct.coerceIn(0, 100)
        viewBinding.cardUtilizationProgress.isVisible = limit != null
        viewBinding.cardLimitMetaText.isVisible = limit != null
        viewBinding.cardLimitMetaText.text = if (limit != null) {
            val threshold: Long = limit * account.utilizationTargetPercent / 100L
            getString(
                R.string.card_detail_card_limit_meta,
                usedPct,
                account.utilizationTargetPercent,
                MoneyFormats.formatAbsolute(threshold, account.currencyCode)
            )
        } else {
            getString(R.string.card_detail_card_limit_unknown)
        }
        viewBinding.utilizationTargetButton.isVisible = limit != null && account.isApproved
        viewBinding.utilizationTargetButton.text = if (account.utilizationTargetPercent > 0) {
            getString(R.string.utilization_target_row, account.utilizationTargetPercent)
        } else {
            getString(R.string.utilization_target_off)
        }
        viewBinding.utilizationTargetButton.contentDescription =
            getString(R.string.card_detail_target_content_description)
        val day: Int? = account.statementDay
            ?: AccountStatementDay.resolve(account, state.statements)
        viewBinding.billDayButton.bindLink(
            getString(R.string.card_detail_bill_day_row),
            day?.let { value: Int -> getString(R.string.card_detail_bill_day_row_value, value) }
                ?: getString(R.string.card_detail_bill_day_row_unknown),
            R.drawable.ic_v3_calendar
        )
        val identifiersHint: String = account.lastDigits?.takeIf { digits: String -> digits.isNotBlank() }
            ?.let { digits: String -> getString(R.string.card_detail_identifiers_hint, digits) }
            ?: getString(R.string.card_detail_identifiers_hint_none)
        viewBinding.accountIdentifiersButton.bindLink(
            getString(R.string.card_detail_identifiers_card_row),
            identifiersHint,
            R.drawable.ic_search
        )
        viewBinding.accountIdentifiersButtonBank.bindLink(
            getString(R.string.card_detail_identifiers_account_row),
            identifiersHint,
            R.drawable.ic_search
        )
        viewBinding.billDayButton.isVisible = isCard
        viewBinding.pointsSummaryButton.isVisible = isCard && state.rewards != null
        viewBinding.editAccountButton.isVisible = isCard
        viewBinding.accountIdentifiersButton.isVisible = isCard
        viewBinding.accountIdentifiersButtonBank.isVisible = !isCard
        viewBinding.editAccountButtonBank.isVisible = !isCard
        viewBinding.ownAccountRow.isVisible = !isCard
        viewBinding.ownAccountRow.bind(
            ListRowModel(
                title = getString(R.string.card_detail_own_account_title),
                subtitle = getString(R.string.card_detail_own_account_hint),
                iconRes = R.drawable.ic_check,
                trailing = ListRowTrailing.SWITCH,
                isChecked = account.isOwnAccount
            )
        )
        viewBinding.cardPrivacyHint.isVisible = isCard
        viewBinding.bankPrivacyHint.isVisible = !isCard
        val rewards: CardRewards? = state.rewards
        if (rewards == null) {
            return
        }
        val points: NumberFormat = NumberFormat.getIntegerInstance(locale)
        val pointValue: Long? = account.pointValueMilliRupees?.toLong()
        val pointsTitle: String = rewards.pointsBalance?.let { balance ->
            getString(R.string.card_detail_points_title, points.format(balance))
        } ?: getString(R.string.card_detail_points_row_none)
        val pointsHint: String = when {
            rewards.pointsBalance == null -> getString(R.string.rewards_no_points)
            rewards.balanceValueMinor != null && pointValue != null -> getString(
                R.string.card_detail_points_row_hint,
                MoneyFormats.formatAbsolute(rewards.balanceValueMinor, account.currencyCode),
                MoneyFormats.formatAbsolute(pointValue / 10L, account.currencyCode)
            )
            else -> getString(R.string.card_detail_points_row_no_value)
        }
        viewBinding.pointsSummaryButton.bindLink(pointsTitle, pointsHint, R.drawable.ic_sparkles)
    }

    private fun renderRewards(
        viewBinding: FragmentCardDetailBinding,
        state: CardDetailUiState,
        currency: String,
        locale: Locale
    ): Unit {
        val rewards: CardRewards? = state.rewards
        if (rewards == null) {
            return
        }
        val cycle: SpendPeriod.CardCycle? = state.rewardsCycle
        viewBinding.pointsToolbar.title = getString(R.string.card_detail_points_screen_title, state.account?.displayName.orEmpty())
        val rate: Int? = rewards.returnRateBps
        val rateText: String = if (rate == null) {
            getString(R.string.rewards_no_spend)
        } else {
            getString(
                R.string.rewards_rate_format,
                AccountCopy.returnRate(rate, locale),
                MoneyFormats.formatAbsolute(rewards.cashbackMinor, currency),
                MoneyFormats.formatAbsolute(rewards.earnedValueMinor ?: 0L, currency),
                MoneyFormats.formatAbsolute(rewards.eligibleSpendMinor, currency)
            )
        }
        val points: NumberFormat = NumberFormat.getIntegerInstance(locale)
        viewBinding.rewardsRateText.text = rewards.pointsBalance?.let { balance ->
            points.format(balance)
        } ?: getString(R.string.rewards_no_points)
        viewBinding.rewardsPointsText.text = if (rewards.balanceValueMinor != null) {
            getString(
                R.string.card_detail_point_value_summary,
                MoneyFormats.formatAbsolute(rewards.balanceValueMinor, currency)
            )
        } else {
            getString(R.string.card_detail_points_row_no_value)
        }
        viewBinding.rewardsBalanceText.text = getString(
            R.string.rewards_points_format,
            points.format(rewards.pointsEarned),
            points.format(rewards.pointsRedeemed),
            points.format(rewards.pointsExpired)
        )
        viewBinding.rewardsValueHint.isVisible = rate != null || rewards.pointsEarned > 0L && rewards.earnedValueMinor == null
        viewBinding.rewardsValueHint.text = if (rate != null) {
            rateText
        } else {
            getString(R.string.rewards_value_missing_hint)
        }
        val cycleTitle: String = if (cycle != null) {
            val today: LocalDate = SpendPeriod.istDate(System.currentTimeMillis())
            getString(
                R.string.rewards_title_cycle,
                SpendLabels.range(cycle.startDate, cycle.endDateExclusive.minusDays(1), today, locale)
            )
        } else {
            getString(R.string.rewards_title_month)
        }
        viewBinding.rewardHistoryTitle.text = getString(R.string.card_detail_reward_history)
        viewBinding.rewardsStatementGroup.isVisible = state.lastStatement != null && state.lastStatementCost != null
        if (!viewBinding.rewardsStatementGroup.isVisible) {
            viewBinding.rewardsStatementTitle.text = cycleTitle
        }
        renderLastStatement(viewBinding, state, currency, locale, points)
        val container: LinearLayout = viewBinding.rewardEntriesContainer
        container.removeAllViews()
        if (state.rewardEntries.isEmpty()) {
            val empty: TextView = TextView(requireContext()).apply {
                text = getString(R.string.card_detail_points_empty)
                setTextAppearance(R.style.TextAppearance_Ftracker_Body_M)
                setTextColor(requireContext().getColor(R.color.c_text_secondary))
            }
            container.addView(empty)
        } else {
            val dates: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
            for (entry: RewardEntryEntity in state.rewardEntries) {
                val row: ItemRewardEntryBinding = ItemRewardEntryBinding.inflate(layoutInflater, container, true)
                val label: String = getString(
                    R.string.rewards_entry_row_format,
                    dates.format(SpendPeriod.istDate(entry.occurredAtEpochMs)),
                    kindLabel(entry.kind),
                    points.format(entry.points)
                )
                row.rewardEntryText.text = entry.note?.let { note: String -> "$label\n$note" } ?: label
                row.rewardEntryDelete.contentDescription =
                    getString(R.string.rewards_entry_delete_content_description, label)
                row.rewardEntryDelete.setOnClickListener { button: View ->
                    HapticFeedbacks.performClick(button)
                    viewModel.onEvent(AccountsEvent.DeleteRewardEntry(entry.id))
                }
            }
        }
    }

    private fun renderLastStatement(
        viewBinding: FragmentCardDetailBinding,
        state: CardDetailUiState,
        currency: String,
        locale: Locale,
        points: NumberFormat
    ): Unit {
        val summary: StatementSummaryEntity? = state.lastStatement
        val cost: StatementCost? = state.lastStatementCost
        viewBinding.rewardsStatementGroup.isVisible = summary != null && cost != null
        if (summary == null || cost == null) {
            return
        }
        val notShown: String = getString(R.string.rewards_statement_not_shown)
        val money: (Long?) -> String = { minor: Long? ->
            minor?.let { value: Long -> MoneyFormats.formatAbsolute(value, currency) } ?: notShown
        }
        viewBinding.rewardsStatementTitle.text = getString(
            R.string.rewards_statement_title,
            SpendLabels.range(
                SpendPeriod.istDate(summary.periodStartEpochMs),
                SpendPeriod.istDate(summary.periodEndEpochMs),
                SpendPeriod.istDate(System.currentTimeMillis()),
                locale
            )
        )
        viewBinding.rewardsStatementCostText.text = getString(
            R.string.rewards_statement_cost_format,
            money(cost.costMinor),
            money(summary.interestMinor),
            money(summary.feesMinor),
            money(summary.gstMinor)
        )
        val earned: Long? = summary.pointsEarned
        val unit: String = summary.pointsLabel ?: getString(R.string.rewards_statement_points_word)
        val pointsText: String = when {
            earned == null -> getString(R.string.rewards_statement_points_not_shown)
            cost.hasUnvaluedPoints -> getString(
                R.string.rewards_statement_points_no_value_format,
                points.format(earned),
                unit
            )
            else -> getString(
                R.string.rewards_statement_points_value_format,
                points.format(earned),
                unit,
                MoneyFormats.formatAbsolute(
                    state.account?.pointValueMilliRupees?.let { value ->
                        RewardsSummary.pointsValueMinor(earned, value)
                    } ?: 0L,
                    currency
                )
            )
        }
        viewBinding.rewardsStatementBackText.text = getString(
            R.string.rewards_statement_back_format,
            money(cost.rewardsMinor),
            money(summary.cashbackMinor),
            pointsText
        )
    }

    private fun billPickerLabel(state: CardDetailUiState, locale: Locale): String {
        val selected: CardDetailBillSelection? = state.selectedBill
        val option: CardDetailBillOption? = selected?.option
        if (option == null) {
            return getString(R.string.card_detail_bill_picker_hint)
        }
        return billOptionTitle(option, locale)
    }

    private fun billOptionTitle(option: CardDetailBillOption, locale: Locale): String {
        if (option.isSinceLastBill) {
            return getString(R.string.card_detail_bill_since)
        }
        val statement: CardStatementEntity? = option.statement
        if (statement == null) {
            return getString(R.string.card_detail_bill_current_cycle)
        }
        val closeEpochMs: Long = statement.statementDateEpochMs ?: statement.createdAtEpochMs
        val month: String = DateTimeFormatter.ofPattern("MMMM", locale)
            .format(SpendPeriod.istDate(closeEpochMs))
        return getString(R.string.card_detail_bill_month_format, month)
    }

    private fun billSummary(
        state: CardDetailUiState,
        statement: CardStatementEntity?,
        locale: Locale
    ): String {
        if (statement == null) {
            return state.selectedBill?.let { selection ->
                val today: LocalDate = SpendPeriod.istDate(System.currentTimeMillis())
                SpendLabels.range(
                    selection.option.period.startDate,
                    selection.option.period.endDateExclusive.minusDays(1),
                    today,
                    locale
                )
            } ?: getString(R.string.card_detail_bill_picker_hint)
        }
        val dueDate: String = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
            .withLocale(locale)
            .format(SpendPeriod.istDate(statement.dueDateEpochMs))
        val daysLeft: Int = ChronoUnit.DAYS.between(
            SpendPeriod.istDate(System.currentTimeMillis()),
            SpendPeriod.istDate(statement.dueDateEpochMs)
        ).toInt().coerceAtLeast(0)
        val dueText: String = if (daysLeft > 0) {
            getString(
                R.string.card_detail_due_format,
                dueDate,
                resources.getQuantityString(R.plurals.card_detail_days_left, daysLeft, daysLeft)
            )
        } else {
            getString(R.string.card_detail_due_date_format, dueDate)
        }
        val minimum: String = statement.minimumDueMinor?.let { amount ->
            getString(R.string.card_detail_statement_minimum_format, MoneyFormats.formatAbsolute(amount, "INR"))
        } ?: getString(R.string.card_detail_statement_no_minimum)
        val paid: String = if (statement.paidMinor > 0L) {
            getString(
                R.string.card_detail_paid_summary,
                MoneyFormats.formatAbsolute(statement.paidMinor, "INR"),
                MoneyFormats.formatAbsolute(statement.totalDueMinor, "INR")
            )
        } else {
            getString(R.string.card_detail_statement_status_open)
        }
        return getString(R.string.card_detail_due_paid_summary, dueText, minimum, paid)
    }

    private fun showPointsScreen(show: Boolean): Unit {
        isShowingPoints = show
        renderTab(viewModel.uiState.value)
    }

    private fun showEditAccount(): Unit {
        val account: AccountEntity = viewModel.uiState.value.account ?: return
        AccountSheets.showEditDialog(
            fragment = this,
            account = account,
            onEvent = viewModel::onEvent,
            includeStatementDay = account.kind == "CREDIT_CARD"
        )
    }

    private fun openAccountIdentifiers(): Unit {
        val account: AccountEntity = viewModel.uiState.value.account ?: return
        findNavController().navigate(
            R.id.action_cardDetail_to_accountIdentifiers,
            bundleOf(AccountIdentifiersFragment.ARG_ACCOUNT_ID to account.id)
        )
    }

    private fun showBillPicker(): Unit {
        val state: CardDetailUiState = viewModel.uiState.value
        val account: AccountEntity = state.account ?: return
        if (state.billOptions.isEmpty()) {
            return
        }
        val (sheet: BottomSheetDialog, content: LinearLayout) = createBottomSheet(
            getString(R.string.card_detail_bill_picker_title, account.displayName)
        )
        for (option: CardDetailBillOption in state.billOptions) {
            val selection: CardDetailBillSelection? = state.selectedBill
                ?.takeIf { row -> row.option.key == option.key }
                ?: state.sinceLastBill?.takeIf { row -> row.option.key == option.key }
            val amount: Long = option.statement?.totalDueMinor
                ?: selection?.breakdown?.netMinor
                ?: 0L
            addBillOptionRow(
                content = content,
                option = option,
                title = billOptionTitle(option, resources.configuration.locales[0]),
                amountMinor = amount,
                currency = account.currencyCode,
                isSelected = state.selectedBill?.option?.key == option.key
            ) {
                sheet.dismiss()
                viewModel.selectBillOption(option.key)
            }
        }
        addSheetText(content, getString(R.string.card_detail_privacy_hint), clickable = false)
        sheet.show()
    }

    private fun showOptionsSheet(): Unit {
        val state: CardDetailUiState = viewModel.uiState.value
        val account: AccountEntity = state.account ?: return
        val (sheet: BottomSheetDialog, content: LinearLayout) = createBottomSheet(
            getString(R.string.card_detail_options_title, account.displayName)
        )
        addSheetText(content, getString(R.string.card_detail_option_edit)) {
            sheet.dismiss()
            showEditAccount()
        }
        addSheetText(content, getString(R.string.card_detail_option_identifiers)) {
            sheet.dismiss()
            openAccountIdentifiers()
        }
        if (account.kind == "CREDIT_CARD") {
            val latestStatement: CardStatementEntity? = state.statements.maxByOrNull { row ->
                row.statementDateEpochMs ?: row.createdAtEpochMs
            }
            if (latestStatement != null && latestStatement.status == "PAID") {
                addSheetText(
                    content,
                    getString(R.string.card_detail_option_reopen),
                    getString(R.string.card_detail_option_reopen_hint)
                ) {
                    sheet.dismiss()
                    viewModel.onEvent(AccountsEvent.ReopenStatement(latestStatement.id))
                    showAnchoredSnackbar(
                        messageResId = R.string.card_detail_option_reopened,
                        actionLabelRes = R.string.action_undo,
                        onAction = {
                            viewModel.onEvent(AccountsEvent.MarkStatementPaid(latestStatement.id))
                        }
                    )
                }
            }
            addSheetText(content, getString(R.string.card_detail_option_merge)) {
                sheet.dismiss()
                showMergePicker(account, state.accounts)
            }
        }
        sheet.show()
    }

    private fun showMergePicker(account: AccountEntity, accounts: List<AccountEntity>): Unit {
        val targets: List<AccountEntity> = accounts.filter { row ->
            row.id != account.id && row.kind == "CREDIT_CARD" && row.deletedAtEpochMs == null &&
                !row.isArchived && row.isApproved
        }
        if (targets.isEmpty()) {
            MaterialAlertDialogBuilder(requireContext())
                .setMessage(R.string.card_detail_merge_no_cards)
                .setPositiveButton(R.string.edit_save_account, null)
                .show()
            return
        }
        val label: (AccountEntity) -> String = { card ->
            getString(R.string.card_merge_label, card.displayName, card.bankCode, card.lastDigits)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.card_detail_merge_choose)
            .setItems(targets.map(label).toTypedArray()) { _, index ->
                val target: AccountEntity = targets[index]
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.card_merge_action)
                    .setMessage(getString(R.string.card_merge_confirm, label(account), label(target)))
                    .setNegativeButton(R.string.edit_cancel, null)
                    .setPositiveButton(R.string.card_merge_action) { _, _ ->
                        viewModel.onEvent(AccountsEvent.MergeCard(account.id, target.id))
                    }
                    .show()
            }
            .setNegativeButton(R.string.edit_cancel, null)
            .show()
    }

    private fun createBottomSheet(title: String): Pair<BottomSheetDialog, LinearLayout> {
        val sheet: BottomSheetDialog = BottomSheetDialog(
            requireContext(),
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        val content: LinearLayout = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                resources.getDimensionPixelSize(R.dimen.screen_padding),
                resources.getDimensionPixelSize(R.dimen.space_16),
                resources.getDimensionPixelSize(R.dimen.screen_padding),
                resources.getDimensionPixelSize(R.dimen.space_24)
            )
        }
        addSheetText(content, title, isHeading = true)
        addSheetText(content, getString(R.string.card_detail_choose_bill_close)) { sheet.dismiss() }
        sheet.setContentView(content)
        sheet.setOnShowListener {
            val frame: View? = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet)
            if (frame != null) {
                BottomSheetBehavior.from(frame).apply {
                    skipCollapsed = true
                    state = BottomSheetBehavior.STATE_EXPANDED
                }
            }
        }
        return sheet to content
    }

    private fun addBillOptionRow(
        content: LinearLayout,
        option: CardDetailBillOption,
        title: String,
        amountMinor: Long,
        currency: String,
        isSelected: Boolean,
        onClick: () -> Unit
    ): Unit {
        val row: LinearLayout = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setBackgroundResource(android.R.drawable.list_selector_background)
            setPadding(
                resources.getDimensionPixelSize(R.dimen.space_12),
                resources.getDimensionPixelSize(R.dimen.space_12),
                resources.getDimensionPixelSize(R.dimen.space_8),
                resources.getDimensionPixelSize(R.dimen.space_12)
            )
        }
        val details: LinearLayout = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
        }
        val range: String = getString(
            if (option.isSinceLastBill) R.string.card_detail_bill_range_today
            else R.string.card_detail_bill_range,
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .withLocale(resources.configuration.locales[0])
                .format(option.period.startDate),
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .withLocale(resources.configuration.locales[0])
                .format(option.period.endDateExclusive.minusDays(1))
        )
        val titleView: TextView = TextView(requireContext()).apply {
            text = title
            setTextAppearance(R.style.TextAppearance_Ftracker_Body_M)
        }
        val rangeView: TextView = TextView(requireContext()).apply {
            text = range
            setTextAppearance(R.style.TextAppearance_Ftracker_Body_S)
            setTextColor(requireContext().getColor(R.color.c_text_secondary))
        }
        details.addView(titleView)
        details.addView(rangeView)
        row.addView(
            details,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val amountView: TextView = TextView(requireContext()).apply {
            text = MoneyFormats.formatAbsolute(amountMinor, currency)
            setTextAppearance(R.style.TextAppearance_Ftracker_Label_M)
        }
        row.addView(amountView)
        val selectedView: TextView = TextView(requireContext()).apply {
            text = getString(if (isSelected) R.string.card_detail_selected_check else R.string.card_detail_unselected_check)
            contentDescription = if (isSelected) getString(R.string.card_detail_selected) else null
            setTextAppearance(R.style.TextAppearance_Ftracker_Body_M)
            setPadding(
                resources.getDimensionPixelSize(R.dimen.space_8),
                0,
                0,
                0
            )
        }
        row.addView(selectedView)
        row.contentDescription = getString(
            R.string.card_detail_bill_selected,
            title,
            MoneyFormats.formatAbsolute(amountMinor, currency)
        )
        row.setOnClickListener { onClick() }
        content.addView(row)
    }

    private fun addSheetText(
        content: LinearLayout,
        text: String,
        supportingText: String? = null,
        clickable: Boolean = true,
        isHeading: Boolean = false,
        onClick: () -> Unit = {}
    ): Unit {
        val item: LinearLayout = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setMinimumHeight(resources.getDimensionPixelSize(
                if (isHeading) R.dimen.space_48 else R.dimen.min_touch_target
            ))
            setPadding(
                resources.getDimensionPixelSize(R.dimen.space_8),
                resources.getDimensionPixelSize(R.dimen.space_8),
                resources.getDimensionPixelSize(R.dimen.space_8),
                resources.getDimensionPixelSize(R.dimen.space_8)
            )
            isClickable = clickable
            isFocusable = clickable
            if (clickable) {
                setBackgroundResource(android.R.drawable.list_selector_background)
                setOnClickListener { onClick() }
            }
        }
        val title: TextView = TextView(requireContext()).apply {
            this.text = text
            setTextAppearance(
                if (isHeading) R.style.TextAppearance_Ftracker_SectionTitle
                else R.style.TextAppearance_Ftracker_Body_M
            )
        }
        item.addView(title)
        if (supportingText != null) {
            val subtitle: TextView = TextView(requireContext()).apply {
                this.text = supportingText
                setTextAppearance(R.style.TextAppearance_Ftracker_Body_S)
                setTextColor(requireContext().getColor(R.color.c_text_secondary))
            }
            item.addView(subtitle)
        }
        content.addView(item)
    }

    private fun showUtilizationTargetDialog(account: AccountEntity): Unit {
        val dialogBinding: DialogUtilizationTargetBinding = DialogUtilizationTargetBinding.inflate(layoutInflater)
        dialogBinding.utilizationTargetInput.setText(
            account.utilizationTargetPercent.takeIf { percent -> percent > 0 }?.toString().orEmpty()
        )
        val sheet: BottomSheetDialog = openFormSheet(
            content = dialogBinding.root,
            header = dialogBinding.utilizationTargetSheetHeader,
            title = getString(R.string.utilization_target_title)
        )
        dialogBinding.utilizationTargetSaveButton.setOnClickListener { button ->
            val text: String = dialogBinding.utilizationTargetInput.text?.toString()?.trim().orEmpty()
            val percent: Int? = if (text.isBlank()) 0 else text.toIntOrNull()
            if (percent == null || !UtilizationTarget.isValid(percent)) {
                dialogBinding.utilizationTargetLayout.error = getString(R.string.utilization_target_error)
                return@setOnClickListener
            }
            viewModel.onEvent(AccountsEvent.SetUtilizationTarget(percent))
            HapticFeedbacks.performConfirm(button)
            sheet.dismiss()
        }
    }

    private fun showPointValueDialog(account: AccountEntity): Unit {
        val dialogBinding: DialogPointValueBinding = DialogPointValueBinding.inflate(layoutInflater)
        dialogBinding.pointValueInput.setText(
            account.pointValueMilliRupees?.let { milli: Int ->
                BigDecimal(milli).divide(BigDecimal("1000")).stripTrailingZeros().toPlainString()
            }.orEmpty()
        )
        val sheet: BottomSheetDialog = openFormSheet(
            content = dialogBinding.root,
            header = dialogBinding.pointValueSheetHeader,
            title = getString(R.string.card_detail_reward_value_title)
        )
        dialogBinding.pointValueSaveButton.setOnClickListener { button ->
            val text: String = dialogBinding.pointValueInput.text?.toString()?.trim().orEmpty()
            val milli: Int? = if (text.isBlank()) null else parsePointValueMilliRupees(text)
            if (text.isNotBlank() && milli == null) {
                dialogBinding.pointValueLayout.error = getString(R.string.rewards_value_error)
                return@setOnClickListener
            }
            viewModel.onEvent(AccountsEvent.SetPointValue(milli))
            HapticFeedbacks.performConfirm(button)
            sheet.dismiss()
        }
    }

    private fun showRewardEntryDialog(): Unit {
        val dialogBinding: DialogRewardEntryBinding = DialogRewardEntryBinding.inflate(layoutInflater)
        var date: LocalDate = SpendPeriod.istDate(System.currentTimeMillis())
        val dates: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(resources.configuration.locales[0])
        fun showDate(): Unit {
            dialogBinding.rewardDateButton.text = getString(R.string.rewards_entry_date_format, dates.format(date))
        }
        showDate()
        dialogBinding.rewardDateButton.setOnClickListener {
            val picker: MaterialDatePicker<Long> = MaterialDatePicker.Builder.datePicker()
                .setSelection(date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
                .setCalendarConstraints(
                    com.google.android.material.datepicker.CalendarConstraints.Builder()
                        .setValidator(com.google.android.material.datepicker.DateValidatorPointBackward.now())
                        .build()
                )
                .build()
            picker.addOnPositiveButtonClickListener { selection: Long ->
                date = Instant.ofEpochMilli(selection).atZone(ZoneOffset.UTC).toLocalDate()
                showDate()
            }
            picker.show(parentFragmentManager, "reward_entry_date")
        }
        val sheet: BottomSheetDialog = openFormSheet(
            content = dialogBinding.root,
            header = dialogBinding.rewardSheetHeader,
            title = getString(R.string.card_detail_reward_entry_add)
        )
        dialogBinding.rewardEntrySaveButton.setOnClickListener { button ->
            val kind: String = when (dialogBinding.rewardKindGroup.checkedChipId) {
                R.id.rewardKindRedeemed -> RewardsSummary.REDEEMED
                R.id.rewardKindExpired -> RewardsSummary.EXPIRED
                R.id.rewardKindBalance -> RewardsSummary.BALANCE
                else -> RewardsSummary.EARNED
            }
            val minPoints: Long = if (kind == RewardsSummary.BALANCE) 0L else 1L
            val points: Long? = dialogBinding.rewardPointsInput.text?.toString()?.trim()?.toLongOrNull()
                ?.takeIf { value: Long -> value in minPoints..MAX_REWARD_POINTS }
            if (points == null) {
                dialogBinding.rewardPointsLayout.error = getString(R.string.rewards_entry_points_error)
                return@setOnClickListener
            }
            val nowEpochMs: Long = System.currentTimeMillis()
            val today: LocalDate = SpendPeriod.istDate(nowEpochMs)
            if (date.isAfter(today)) {
                dialogBinding.rewardDateButton.text = getString(R.string.rewards_entry_future_error)
                return@setOnClickListener
            }
            val occurredAtEpochMs: Long = if (date == today) {
                nowEpochMs
            } else {
                date.atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
            }
            viewModel.onEvent(
                AccountsEvent.AddRewardEntry(
                    kind = kind,
                    points = points,
                    occurredAtEpochMs = occurredAtEpochMs,
                    note = dialogBinding.rewardNoteInput.text?.toString()?.trim()?.ifEmpty { null }
                )
            )
            HapticFeedbacks.performConfirm(button)
            sheet.dismiss()
        }
    }

    private fun openFormSheet(content: View, header: SheetHeaderView, title: String): BottomSheetDialog {
        val sheet: BottomSheetDialog = BottomSheetDialog(
            requireContext(),
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        header.bind(title)
        header.setOnCloseClick { sheet.dismiss() }
        sheet.setContentView(content)
        sheet.setOnShowListener {
            val frame: View? = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet)
            if (frame != null) {
                BottomSheetBehavior.from(frame).apply {
                    skipCollapsed = true
                    state = BottomSheetBehavior.STATE_EXPANDED
                }
            }
        }
        sheet.show()
        return sheet
    }

    private fun parsePointValueMilliRupees(text: String): Int? {
        val parsed: BigDecimal = text.toBigDecimalOrNull() ?: return null
        if (parsed <= BigDecimal.ZERO || parsed > BigDecimal("100") || parsed.stripTrailingZeros().scale() > 3) {
            return null
        }
        return parsed.multiply(BigDecimal("1000")).setScale(0, RoundingMode.UNNECESSARY).intValueExact()
    }

    private fun kindLabel(kind: String): String = getString(
        when (kind) {
            RewardsSummary.REDEEMED -> R.string.rewards_kind_redeemed
            RewardsSummary.EXPIRED -> R.string.rewards_kind_expired
            RewardsSummary.BALANCE -> R.string.rewards_kind_balance
            else -> R.string.rewards_kind_earned
        }
    )

    private fun showActivityEditDialog(row: TransactionEntity): Unit {
        val state: CardDetailUiState = viewModel.uiState.value
        val accounts: List<AccountEntity> = state.accounts.filter { account ->
            account.deletedAtEpochMs == null
        }
        EditTransactionDialog.show(
            fragment = this,
            item = LedgerItems.fromEntity(row, accounts),
            accounts = accounts,
            categories = state.categories,
            onDelete = { viewModel.onEvent(AccountsEvent.DeleteActivityTransaction(row.id)) },
            onSave = { update -> viewModel.onEvent(AccountsEvent.EditActivityTransaction(update)) }
        )
    }

    companion object {
        private const val MAX_REWARD_POINTS: Long = 100_000_000L
        private const val MAX_CATEGORY_CHIPS: Int = 8
        private const val SINCE_ACTIVITY_LIMIT: Int = 5
        private const val MENU_OPTIONS: Int = 100

        fun args(accountId: String): Bundle =
            bundleOf(CardDetailViewModel.ARG_ACCOUNT_ID to accountId)
    }
}
