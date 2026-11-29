package com.ftracker.mobile.feature.accounts.presentation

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
import com.ftracker.mobile.databinding.FragmentCardDetailBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.AccountApproval
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DateFormat
import java.util.Date

class CardDetailFragment : Fragment() {
    private var binding: FragmentCardDetailBinding? = null
    private val viewModel: CardDetailViewModel by viewModels()
    private val activityAdapter: CardDetailActivityAdapter = CardDetailActivityAdapter()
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
        viewBinding.statementsList.adapter = statementsAdapter
        viewBinding.editAccountButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            val account: AccountEntity = viewModel.uiState.value.account ?: return@setOnClickListener
            showEditDialog(account)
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
        viewBinding.summaryMetricsText.isVisible = parts.isNotEmpty()
        viewBinding.summaryMetricsText.text = parts.joinToString(" · ")
        viewBinding.markPaidButton.isVisible =
            account.isApproved && metrics?.openStatementId != null
        viewBinding.markPaidButton.contentDescription =
            getString(R.string.action_mark_paid_content_description)
        viewBinding.activityEmptyText.isVisible = state.activity.isEmpty()
        viewBinding.activityList.isVisible = state.activity.isNotEmpty()
        activityAdapter.submitList(state.activity)
        viewBinding.statementsEmptyText.isVisible = state.statements.isEmpty()
        viewBinding.statementsList.isVisible = state.statements.isNotEmpty()
        statementsAdapter.submitList(state.statements)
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
        dialogBinding.statementDayLayout.isVisible = account.kind == "CREDIT_CARD"
        dialogBinding.statementDayInput.setText(account.statementDay?.toString().orEmpty())
        val dialog: AlertDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.edit_account_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.edit_save_account, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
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
                HapticFeedbacks.performConfirm(dialog.getButton(AlertDialog.BUTTON_POSITIVE))
                dialog.dismiss()
            }
        }
        dialog.show()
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

        fun args(accountId: String): Bundle {
            return bundleOf(CardDetailViewModel.ARG_ACCOUNT_ID to accountId)
        }
    }
}
