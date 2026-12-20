package com.ftracker.mobile.feature.accounts.presentation

import com.ftracker.mobile.feature.transactions.presentation.LedgerItems
import com.ftracker.mobile.feature.transactions.presentation.EditTransactionDialog
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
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
import com.ftracker.mobile.databinding.DialogEditAccountBinding
import com.ftracker.mobile.databinding.DialogPointValueBinding
import com.ftracker.mobile.databinding.DialogUtilizationTargetBinding
import com.ftracker.mobile.feature.accounts.data.local.UtilizationTarget
import com.ftracker.mobile.databinding.DialogRewardEntryBinding
import com.ftracker.mobile.databinding.FragmentCardDetailBinding
import com.ftracker.mobile.databinding.ItemRewardEntryBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity
import com.ftracker.mobile.feature.accounts.domain.AccountApproval
import com.ftracker.mobile.feature.accounts.domain.CardRewards
import com.ftracker.mobile.feature.accounts.domain.RewardsSummary
import com.ftracker.mobile.feature.accounts.domain.StatementCost
import com.ftracker.mobile.feature.accounts.data.local.StatementSummaryEntity
import com.ftracker.mobile.feature.insights.domain.SpendLabels
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.widget.Spinner
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import android.widget.LinearLayout
import java.util.Locale
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DateFormat
import java.util.Date

class CardDetailFragment : Fragment() {
    private var binding: FragmentCardDetailBinding? = null
    private val viewModel: CardDetailViewModel by viewModels()
    private val activityAdapter: CardDetailActivityAdapter = CardDetailActivityAdapter { row ->
        showActivityEditDialog(row)
    }
    private val statementsAdapter: CardDetailStatementsAdapter = CardDetailStatementsAdapter()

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
        viewBinding.activityList.adapter = activityAdapter
        viewBinding.activityMoreButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            viewModel.onEvent(AccountsEvent.LoadMoreActivity)
        }
        viewBinding.statementsList.adapter = statementsAdapter
        viewBinding.editAccountButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            val account: AccountEntity = viewModel.uiState.value.account ?: return@setOnClickListener
            showEditDialog(account)
        }
        viewBinding.accountIdentifiersButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            val account: AccountEntity = viewModel.uiState.value.account ?: return@setOnClickListener
            findNavController().navigate(
                R.id.action_cardDetail_to_accountIdentifiers,
                bundleOf(AccountIdentifiersFragment.ARG_ACCOUNT_ID to account.id)
            )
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
            val statementId: String = viewModel.uiState.value.metrics?.openStatementId
                ?: return@setOnClickListener
            viewModel.onEvent(AccountsEvent.MarkStatementPaid(statementId))
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state -> render(state) }
                }
                launch {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            is AccountsEffect.MergeConflict -> Unit // Merges are handled on the Accounts screen.
                            is AccountsEffect.ShowMessage -> showAnchoredSnackbar(effect.messageResId)
                            is AccountsEffect.StatementMarkedPaid -> {
                                showAnchoredSnackbar(
                                    messageResId = R.string.card_detail_marked_paid,
                                    actionLabelRes = R.string.action_undo_paid,
                                    onAction = {
                                        viewModel.onEvent(
                                            AccountsEvent.ReopenStatement(effect.statementId)
                                        )
                                    }
                                )
                            }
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
        viewBinding.cardNameText.text = account.displayName
        viewBinding.cardDetailToolbar.title = account.displayName
        ViewCompat.setAccessibilityHeading(viewBinding.cardNameText, true)
        val metaParts: MutableList<String> = mutableListOf(
            AccountCopy.kindAndDigits(requireContext(), account.kind, account.lastDigits)
        )
        account.bankCode?.takeIf { value -> value.isNotBlank() }?.let { bank ->
            metaParts.add(bank)
        }
        viewBinding.cardMetaText.text = metaParts.joinToString(" · ")
        val metrics = state.metrics
        val outstanding: Long? = metrics?.outstandingMinor
        viewBinding.summaryOutstandingText.text = if (outstanding != null) {
            MoneyFormats.formatAbsolute(outstanding, account.currencyCode)
        } else {
            getString(R.string.card_detail_outstanding_none)
        }
        val parts: MutableList<String> = mutableListOf()
        metrics?.nextDueEpochMs?.let { dueAt ->
            val dueLabel: String = DateFormat.getDateInstance(DateFormat.MEDIUM)
                .format(Date(dueAt))
            parts.add(
                getString(
                    R.string.accounts_next_due_format,
                    dueLabel,
                    AccountCopy.statementStatusLabel(requireContext(), metrics.nextDueStatus.orEmpty())
                )
            )
        }
        metrics?.utilizationPct?.let { pct ->
            parts.add(getString(R.string.accounts_utilization_format, pct))
        }
        metrics?.availableMinor?.let { available ->
            parts.add(
                getString(
                    R.string.card_detail_available_format,
                    MoneyFormats.formatAbsolute(available, account.currencyCode)
                )
            )
        }
        if (state.estimatedRewardsMtdMinor > 0L) {
            parts.add(
                getString(
                    R.string.card_detail_rewards_mtd_format,
                    MoneyFormats.formatAbsolute(state.estimatedRewardsMtdMinor, account.currencyCode)
                )
            )
        }
        if (metrics?.isAboveUtilizationTarget == true) {
            metrics.utilizationTargetPercent?.let { target ->
                parts.add(getString(R.string.accounts_above_utilization_target, target))
            }
        }
        val hasLimit: Boolean = account.kind == "CREDIT_CARD" && (account.creditLimitMinor ?: 0L) > 0L
        viewBinding.utilizationTargetButton.isVisible = hasLimit && account.isApproved
        viewBinding.utilizationTargetButton.text = if (account.utilizationTargetPercent > 0) {
            getString(R.string.utilization_target_row, account.utilizationTargetPercent)
        } else {
            getString(R.string.utilization_target_off)
        }
        viewBinding.summaryMetricsText.isVisible = parts.isNotEmpty()
        viewBinding.summaryMetricsText.text = parts.joinToString(" · ")
        viewBinding.markPaidButton.isVisible =
            account.isApproved && metrics?.openStatementId != null
        viewBinding.markPaidButton.contentDescription =
            getString(R.string.action_mark_paid_content_description)
        viewBinding.activityEmptyText.isVisible = state.activity.isEmpty()
        viewBinding.activityList.isVisible = state.activity.isNotEmpty()
        activityAdapter.submitList(state.activity)
        viewBinding.activityMoreButton.isVisible = state.hasMoreActivity
        viewBinding.statementsEmptyText.isVisible = state.statements.isEmpty()
        viewBinding.statementsList.isVisible = state.statements.isNotEmpty()
        statementsAdapter.submitList(state.statements)
        renderRewards(viewBinding, state, account.currencyCode)
    }

    private fun renderRewards(viewBinding: FragmentCardDetailBinding, state: CardDetailUiState, currency: String): Unit {
        val rewards: CardRewards? = state.rewards
        viewBinding.rewardsSection.isVisible = rewards != null
        if (rewards == null) {
            return
        }
        val locale: Locale = resources.configuration.locales[0]
        val cycle: SpendPeriod.CardCycle? = state.rewardsCycle
        viewBinding.rewardsTitle.text = if (cycle != null) {
            val today: LocalDate = SpendPeriod.istDate(System.currentTimeMillis())
            getString(
                R.string.rewards_title_cycle,
                SpendLabels.range(cycle.startDate, cycle.endDateExclusive.minusDays(1), today, locale)
            )
        } else {
            getString(R.string.rewards_title_month)
        }
        val rate: Int? = rewards.returnRateBps
        viewBinding.rewardsRateText.text = if (rate == null) {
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
        viewBinding.rewardsPointsText.text = getString(
            R.string.rewards_points_format,
            points.format(rewards.pointsEarned),
            points.format(rewards.pointsRedeemed),
            points.format(rewards.pointsExpired)
        )
        val balance: Long? = rewards.pointsBalance
        val balanceValue: Long? = rewards.balanceValueMinor
        viewBinding.rewardsBalanceText.text = when {
            balance == null -> getString(R.string.rewards_no_points)
            balanceValue != null -> getString(
                R.string.rewards_balance_value_format,
                points.format(balance),
                MoneyFormats.formatAbsolute(balanceValue, currency)
            )
            else -> getString(R.string.rewards_balance_no_value_format, points.format(balance))
        }
        viewBinding.rewardsValueHint.isVisible = rewards.pointsEarned > 0L && rewards.earnedValueMinor == null
        renderLastStatement(viewBinding, state, currency, locale, points)
        val container: LinearLayout = viewBinding.rewardEntriesContainer
        container.removeAllViews()
        container.isVisible = state.rewardEntries.isNotEmpty()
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
            row.rewardEntryDelete.contentDescription = getString(R.string.rewards_entry_delete_content_description, label)
            row.rewardEntryDelete.setOnClickListener { button: View ->
                HapticFeedbacks.performClick(button)
                viewModel.onEvent(AccountsEvent.DeleteRewardEntry(entry.id))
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
                    state.account?.pointValueMilliRupees?.let { v: Int -> RewardsSummary.pointsValueMinor(earned, v) } ?: 0L,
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

    private fun kindLabel(kind: String): String = getString(
        when (kind) {
            RewardsSummary.REDEEMED -> R.string.rewards_kind_redeemed
            RewardsSummary.EXPIRED -> R.string.rewards_kind_expired
            RewardsSummary.BALANCE -> R.string.rewards_kind_balance
            else -> R.string.rewards_kind_earned
        }
    )

    private fun showUtilizationTargetDialog(account: AccountEntity): Unit {
        val dialogBinding: DialogUtilizationTargetBinding = DialogUtilizationTargetBinding.inflate(layoutInflater)
        dialogBinding.utilizationTargetInput.setText(
            account.utilizationTargetPercent.takeIf { percent -> percent > 0 }?.toString().orEmpty()
        )
        val dialog: AlertDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.utilization_target_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.edit_save_account, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val text: String = dialogBinding.utilizationTargetInput.text?.toString()?.trim().orEmpty()
                val percent: Int? = if (text.isBlank()) 0 else text.toIntOrNull()
                if (percent == null || !UtilizationTarget.isValid(percent)) {
                    dialogBinding.utilizationTargetLayout.error = getString(R.string.utilization_target_error)
                    return@setOnClickListener
                }
                viewModel.onEvent(AccountsEvent.SetUtilizationTarget(percent))
                HapticFeedbacks.performConfirm(dialog.getButton(AlertDialog.BUTTON_POSITIVE))
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showPointValueDialog(account: AccountEntity): Unit {
        val dialogBinding: DialogPointValueBinding = DialogPointValueBinding.inflate(layoutInflater)
        dialogBinding.pointValueInput.setText(
            account.pointValueMilliRupees?.let { milli: Int ->
                BigDecimal(milli).divide(BigDecimal("1000")).stripTrailingZeros().toPlainString()
            }.orEmpty()
        )
        val dialog: AlertDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.rewards_value_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.edit_save_account, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val text: String = dialogBinding.pointValueInput.text?.toString()?.trim().orEmpty()
                val milli: Int? = if (text.isBlank()) null else parsePointValueMilliRupees(text)
                if (text.isNotBlank() && milli == null) {
                    dialogBinding.pointValueLayout.error = getString(R.string.rewards_value_error)
                    return@setOnClickListener
                }
                viewModel.onEvent(AccountsEvent.SetPointValue(milli))
                HapticFeedbacks.performConfirm(dialog.getButton(AlertDialog.BUTTON_POSITIVE))
                dialog.dismiss()
            }
        }
        dialog.show()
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
                // The picker returns UTC midnight for the picked day.
                date = Instant.ofEpochMilli(selection).atZone(ZoneOffset.UTC).toLocalDate()
                showDate()
            }
            picker.show(parentFragmentManager, "reward_entry_date")
        }
        val dialog: AlertDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.rewards_entry_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.edit_save_account, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val kind: String = when (dialogBinding.rewardKindGroup.checkedChipId) {
                    R.id.rewardKindRedeemed -> RewardsSummary.REDEEMED
                    R.id.rewardKindExpired -> RewardsSummary.EXPIRED
                    R.id.rewardKindBalance -> RewardsSummary.BALANCE
                    else -> RewardsSummary.EARNED
                }
                // A statement balance may be 0; a movement must be at least 1 point.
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
                // Today keeps the current time so same-day entries stay in order; a past day is its IST start.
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
                HapticFeedbacks.performConfirm(dialog.getButton(AlertDialog.BUTTON_POSITIVE))
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun parsePointValueMilliRupees(text: String): Int? {
        val parsed: BigDecimal = text.toBigDecimalOrNull() ?: return null
        if (parsed <= BigDecimal.ZERO || parsed > BigDecimal("100") || parsed.stripTrailingZeros().scale() > 3) {
            return null
        }
        return parsed.multiply(BigDecimal("1000")).setScale(0, RoundingMode.UNNECESSARY).intValueExact()
    }

    private fun showEditDialog(account: AccountEntity): Unit {
        val kinds: List<KindOption> = listOf(
            KindOption("CREDIT_CARD", getString(R.string.account_kind_credit_card)),
            KindOption("DEBIT_CARD", getString(R.string.account_kind_debit_card)),
            KindOption("BANK", getString(R.string.account_kind_bank))
        )
        val dialogBinding: DialogEditAccountBinding =
            DialogEditAccountBinding.inflate(layoutInflater)
        dialogBinding.displayNameInput.setText(account.displayName)
        dialogBinding.bankCodeInput.setText(account.bankCode.orEmpty())
        dialogBinding.lastDigitsInput.setText(account.lastDigits.orEmpty())
        dialogBinding.kindSpinner.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            kinds.map { option -> option.label }
        )
        val kindIndex: Int = kinds.indexOfFirst { option -> option.code == account.kind }
            .coerceAtLeast(0)
        dialogBinding.kindSpinner.setSelection(kindIndex)
        dialogBinding.sheetHeader.bind(getString(R.string.edit_account_title))
        dialogBinding.identityFacts.text = getString(
            R.string.edit_account_identity,
            account.bankCode.orEmpty(),
            AccountCopy.kindLabel(requireContext(), account.kind),
            account.lastDigits.orEmpty()
        )
        bindKindChips(dialogBinding.kindChipGroup, dialogBinding.kindSpinner, kinds, kindIndex) { kind: String ->
            dialogBinding.creditLimitLayout.isVisible = kind == "CREDIT_CARD"
            dialogBinding.statementDayLayout.isVisible = kind == "CREDIT_CARD"
        }
        dialogBinding.creditLimitInput.setText(
            account.creditLimitMinor?.let { value ->
                BigDecimal(value).divide(MINOR_UNIT_MULTIPLIER).toPlainString()
            }.orEmpty()
        )
        dialogBinding.rewardBpsInput.setText(
            account.rewardBaseBps?.let { bps ->
                BigDecimal(bps).divide(BigDecimal("100")).toPlainString()
            }.orEmpty()
        )
        dialogBinding.archivedSwitch.isChecked = account.isArchived
        dialogBinding.statementDayInput.setText(account.statementDay?.toString().orEmpty())
        dialogBinding.sheetActions.isVisible = true
        val sheet: BottomSheetDialog = BottomSheetDialog(
            requireContext(),
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        sheet.setContentView(dialogBinding.root)
        sheet.setOnShowListener {
            val frame: View? = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet)
            if (frame != null) {
                BottomSheetBehavior.from(frame).apply {
                    skipCollapsed = true
                    state = BottomSheetBehavior.STATE_EXPANDED
                }
            }
        }
        dialogBinding.sheetHeader.setOnCloseClick { sheet.dismiss() }
        dialogBinding.cancelButton.setOnClickListener { sheet.dismiss() }
        dialogBinding.saveButton.setOnClickListener { button: View ->
            val displayName: String =
                dialogBinding.displayNameInput.text?.toString()?.trim().orEmpty()
            if (displayName.isBlank()) {
                dialogBinding.displayNameInput.error = getString(R.string.edit_account_name_error)
                return@setOnClickListener
            }
            val bankCode: String =
                dialogBinding.bankCodeInput.text?.toString()?.trim().orEmpty()
            if (bankCode.isBlank()) {
                dialogBinding.bankCodeInput.error = getString(R.string.add_account_bank_error)
                return@setOnClickListener
            }
            val lastDigits: String =
                dialogBinding.lastDigitsInput.text?.toString()?.trim().orEmpty()
            if (!lastDigits.matches(LAST_DIGITS_PATTERN)) {
                dialogBinding.lastDigitsInput.error = getString(R.string.add_account_digits_error)
                return@setOnClickListener
            }
            val creditLimitMinor: Long? = parseOptionalAmountMinor(
                dialogBinding.creditLimitInput.text?.toString().orEmpty()
            )
            val kind: String = kinds[dialogBinding.kindSpinner.selectedItemPosition].code
            if (!AccountApproval.canApprove(kind, creditLimitMinor)) {
                dialogBinding.creditLimitInput.error = getString(R.string.edit_credit_limit_required)
                return@setOnClickListener
            }
            val rewardBpsText: String =
                dialogBinding.rewardBpsInput.text?.toString()?.trim().orEmpty()
            val rewardBaseBps: Int? = if (rewardBpsText.isBlank()) {
                null
            } else {
                parseRewardPercentToBps(rewardBpsText)
            }
            if (rewardBpsText.isNotBlank() && rewardBaseBps == null) {
                dialogBinding.rewardBpsInput.error = getString(R.string.edit_reward_bps_error)
                return@setOnClickListener
            }
            val dayText: String = dialogBinding.statementDayInput.text?.toString()?.trim().orEmpty()
            val statementDay: Int? = dayText.toIntOrNull()?.takeIf { day: Int -> day in AccountStatementDay.VALID }
            if (dayText.isNotBlank() && statementDay == null) {
                dialogBinding.statementDayLayout.error = getString(R.string.edit_statement_day_error)
                return@setOnClickListener
            }
            viewModel.onEvent(
                AccountsEvent.SaveAccount(
                    accountId = account.id,
                    displayName = displayName,
                    kind = kind,
                    bankCode = bankCode,
                    lastDigits = lastDigits,
                    creditLimitMinor = creditLimitMinor,
                    rewardBaseBps = rewardBaseBps,
                    isArchived = dialogBinding.archivedSwitch.isChecked,
                    isApproved = account.isApproved,
                    statementDay = statementDay
                )
            )
            HapticFeedbacks.performConfirm(button)
            sheet.dismiss()
        }
        sheet.show()
    }

    private fun bindKindChips(
        group: ChipGroup,
        spinner: Spinner,
        kinds: List<KindOption>,
        selectedIndex: Int,
        onKind: (String) -> Unit
    ): Unit {
        group.removeAllViews()
        spinner.setSelection(selectedIndex)
        kinds.forEachIndexed { index: Int, option: KindOption ->
            val chip: Chip = layoutInflater.inflate(R.layout.view_filter_chip, group, false) as Chip
            chip.text = option.label
            chip.isCheckable = true
            chip.isChecked = index == selectedIndex
            chip.setOnClickListener {
                spinner.setSelection(index)
                for (childIndex: Int in 0 until group.childCount) {
                    (group.getChildAt(childIndex) as Chip).isChecked = childIndex == index
                }
                onKind(option.code)
            }
            group.addView(chip)
        }
        onKind(kinds[selectedIndex].code)
    }

    private fun parseOptionalAmountMinor(value: String): Long? {
        val trimmed: String = value.trim()
        if (trimmed.isBlank()) {
            return null
        }
        val parsed: BigDecimal = trimmed.toBigDecimalOrNull() ?: return null
        if (parsed < BigDecimal.ZERO || parsed.scale() > 2) {
            return null
        }
        return parsed.multiply(MINOR_UNIT_MULTIPLIER)
            .setScale(0, RoundingMode.UNNECESSARY)
            .longValueExact()
    }

    private fun parseRewardPercentToBps(text: String): Int? {
        val trimmed: String = text.trim()
        if (trimmed.isBlank()) {
            return null
        }
        val parsed: BigDecimal = trimmed.toBigDecimalOrNull() ?: return null
        if (parsed < BigDecimal.ZERO) {
            return null
        }
        return try {
            parsed.multiply(BigDecimal("100")).setScale(0, RoundingMode.HALF_UP).intValueExact()
        } catch (_: ArithmeticException) {
            null
        }
    }

    private data class KindOption(val code: String, val label: String)

    companion object {
        private val LAST_DIGITS_PATTERN: Regex = Regex("^[0-9]{3,6}$")
        private val MINOR_UNIT_MULTIPLIER: BigDecimal = BigDecimal("100")
        private const val MAX_REWARD_POINTS: Long = 100_000_000L

        fun args(accountId: String): Bundle {
            return bundleOf(CardDetailViewModel.ARG_ACCOUNT_ID to accountId)
        }
    }

    private fun showActivityEditDialog(row: TransactionEntity): Unit {
        val state: CardDetailUiState = viewModel.uiState.value
        val accounts: List<AccountEntity> = state.accounts.filter { account -> account.deletedAtEpochMs == null }
        EditTransactionDialog.show(
            fragment = this,
            item = LedgerItems.fromEntity(row, accounts),
            accounts = accounts,
            categories = state.categories,
            onDelete = { viewModel.onEvent(AccountsEvent.DeleteActivityTransaction(row.id)) },
            onSave = { update -> viewModel.onEvent(AccountsEvent.EditActivityTransaction(update)) }
        )
    }
}
