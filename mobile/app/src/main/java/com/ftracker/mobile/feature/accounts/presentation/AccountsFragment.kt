package com.ftracker.mobile.feature.accounts.presentation

import com.ftracker.mobile.feature.accounts.domain.StatementPaidSource
import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.ftracker.mobile.feature.accounts.domain.CombinedRewards
import com.ftracker.mobile.feature.accounts.domain.AccountListItem
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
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
import com.ftracker.mobile.core.ui.PermissionPrompts
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.FragmentAccountsBinding
import com.ftracker.mobile.databinding.ItemDueStatementBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.transactions.domain.StatementLineMatcher
import com.ftracker.mobile.feature.accounts.domain.DueGroupId
import com.ftracker.mobile.feature.accounts.domain.DueTimelineGroup
import com.ftracker.mobile.feature.accounts.domain.DueTimelineItem
import com.ftracker.mobile.feature.accounts.reminders.ReminderPreferences
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

class AccountsFragment : Fragment() {
    private var binding: FragmentAccountsBinding? = null
    private val viewModel: AccountsViewModel by viewModels()
    private var hasPromptedReminderPermissions: Boolean = false
    private val notificationPermissionLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                maybePromptExactAlarmPermission()
            }
        }
    private val cardsAdapter: AccountsAdapter = createAccountsAdapter()
    private val bankAccountsAdapter: AccountsAdapter = createAccountsAdapter()

    private fun createAccountsAdapter(): AccountsAdapter = AccountsAdapter(
        onOpen = { item ->
            findNavController().navigate(
                R.id.action_accounts_to_cardDetail,
                CardDetailFragment.args(item.account.id)
            )
        },
        onEdit = { item ->
            AccountSheets.showEditDialog(
                fragment = this,
                account = item.account,
                onEvent = viewModel::onEvent,
                showDelete = true
            )
        },
        onApprove = { item ->
            AccountSheets.showApproveDialog(
                fragment = this,
                account = item.account,
                accounts = viewModel.uiState.value.accounts.map { account -> account.account },
                onEvent = viewModel::onEvent
            )
        },
        onReject = { item ->
            AccountSheets.showRejectDialog(
                fragment = this,
                account = item.account,
                onEvent = viewModel::onEvent
            )
        },
        onMarkPaid = { statementId ->
            viewModel.onEvent(AccountsEvent.MarkStatementPaid(statementId))
        }
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentAccountsBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentAccountsBinding = binding!!
        viewBinding.accountsList.adapter = cardsAdapter
        viewBinding.bankAccountsList.adapter = bankAccountsAdapter
        viewBinding.accountsBackButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            findNavController().navigateUp()
        }
        viewBinding.emptyState.emptyStateTitle.setText(R.string.accounts_empty_title)
        viewBinding.emptyState.emptyStateBody.setText(R.string.accounts_empty)
        viewBinding.emptyState.emptyStateAction.setText(R.string.add_account_content_description)
        viewBinding.emptyState.emptyStateAction.isVisible = true
        viewBinding.emptyState.emptyStateAction.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            showAddAccount()
        }
        viewBinding.addAccountHeaderButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            showAddAccount()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state ->
                        renderAccounts(state.accounts)
                        renderDueTimeline(state.dueGroups)
                        val isEmpty: Boolean = state.accounts.isEmpty()
                        binding?.emptyState?.root?.isVisible = isEmpty
                        binding?.addAccountHeaderButton?.isVisible = !isEmpty
                        renderCombinedRewards(state.combinedRewards)
                        maybePromptReminderPermissions(state.dueGroups)
                    }
                }
                launch {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            is AccountsEffect.MergeConflict -> {
                                val date: String = DateFormat.getDateInstance(DateFormat.MEDIUM).apply {
                                    timeZone = java.util.TimeZone.getTimeZone(StatementLineMatcher.IST)
                                }.format(Date(effect.periodEndEpochMs))
                                MaterialAlertDialogBuilder(requireContext()).setMessage(getString(R.string.card_merge_conflict, date))
                                    .setPositiveButton(android.R.string.ok, null).show()
                            }
                            is AccountsEffect.ShowMessage -> showAnchoredSnackbar(effect.messageResId)
                            is AccountsEffect.StatementMarkedPaid -> {
                                showAnchoredSnackbar(
                                    messageResId = R.string.card_detail_marked_paid,
                                    actionLabelRes = R.string.action_undo_paid,
                                    onAction = {
                                        viewModel.onEvent(
                                            AccountsEvent.UndoMarkPaid(effect.previous)
                                        )
                                    }
                                )
                            }
                            is AccountsEffect.RewardEntryDeleted -> Unit
                            is AccountsEffect.ActivityTransactionDeleted -> Unit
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

    private fun showAddAccount(): Unit {
        AccountSheets.showAddDialog(
            fragment = this,
            existingLooks = viewModel.uiState.value.accounts.map { item ->
                CardLook.of(item.account.colorHex, item.account.id)
            },
            onEvent = viewModel::onEvent
        )
    }

    private fun renderAccounts(accounts: List<AccountListItem>): Unit {
        val viewBinding: FragmentAccountsBinding = binding ?: return
        val cards: List<AccountListItem> = accounts.filter { item -> isCardKind(item.account.kind) }
        val bankAccounts: List<AccountListItem> = accounts.filter { item -> !isCardKind(item.account.kind) }
        cardsAdapter.submitList(cards)
        bankAccountsAdapter.submitList(bankAccounts)
        viewBinding.accountsList.isVisible = cards.isNotEmpty()
        viewBinding.noCardsText.isVisible = accounts.isNotEmpty() && cards.isEmpty()
        viewBinding.bankAccountsSectionTitle.isVisible = bankAccounts.isNotEmpty()
        viewBinding.bankAccountsList.isVisible = bankAccounts.isNotEmpty()
    }

    private fun isCardKind(kind: String): Boolean {
        return kind == "CREDIT_CARD" || kind == "DEBIT_CARD" || kind == "CARD"
    }

    private fun maybePromptReminderPermissions(groups: List<DueTimelineGroup>): Unit {
        if (hasPromptedReminderPermissions || !hasOpenDues(groups) || !isAdded) {
            return
        }
        if (!ReminderPreferences(requireContext()).areDueRemindersEnabled()) {
            return
        }
        if (PermissionPrompts.needsPostNotifications(requireContext())) {
            hasPromptedReminderPermissions = true
            PermissionPrompts.showRationale(
                fragment = this,
                titleResId = R.string.reminder_notification_permission_title,
                bodyResId = R.string.reminder_notification_permission_body,
                continueResId = R.string.reminder_notification_permission_continue,
                cancelResId = R.string.reminder_notification_permission_cancel,
                onContinue = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        maybePromptExactAlarmPermission()
                    }
                },
                onCancel = { maybePromptExactAlarmPermission() }
            )
            return
        }
        maybePromptExactAlarmPermission()
    }

    private fun maybePromptExactAlarmPermission(): Unit {
        if (!isAdded || !PermissionPrompts.needsExactAlarms(requireContext())) {
            return
        }
        hasPromptedReminderPermissions = true
        PermissionPrompts.showRationale(
            fragment = this,
            titleResId = R.string.exact_alarm_permission_title,
            bodyResId = R.string.exact_alarm_permission_body,
            continueResId = R.string.exact_alarm_permission_continue,
            cancelResId = R.string.exact_alarm_permission_cancel,
            onContinue = {
                startActivity(PermissionPrompts.createExactAlarmSettingsIntent(requireContext()))
            }
        )
    }

    private fun hasOpenDues(groups: List<DueTimelineGroup>): Boolean {
        return groups.any { group ->
            group.id != DueGroupId.PAID && group.items.isNotEmpty()
        }
    }

    private fun renderDueTimeline(groups: List<DueTimelineGroup>): Unit {
        val viewBinding: FragmentAccountsBinding = binding ?: return
        val hasDues: Boolean = groups.isNotEmpty()
        viewBinding.dueTimelineTitle.isVisible = hasDues
        viewBinding.dueTimelineHint.isVisible = hasDues
        viewBinding.dueTimelineContainer.isVisible = hasDues
        viewBinding.dueTimelineContainer.removeAllViews()
        if (!hasDues) {
            return
        }
        val inflater: LayoutInflater = layoutInflater
        for (group in groups) {
            val header: TextView = TextView(requireContext()).apply {
                text = groupLabel(group.id)
                setTextAppearance(R.style.TextAppearance_Ftracker_SectionTitle)
                setPadding(0, resources.getDimensionPixelSize(R.dimen.section_spacing), 0, 0)
            }
            viewBinding.dueTimelineContainer.addView(header)
            for (item in group.items) {
                val itemBinding: ItemDueStatementBinding =
                    ItemDueStatementBinding.inflate(inflater, viewBinding.dueTimelineContainer, false)
                bindDueItem(itemBinding, item)
                viewBinding.dueTimelineContainer.addView(itemBinding.root)
            }
        }
    }

    private fun bindDueItem(itemBinding: ItemDueStatementBinding, item: DueTimelineItem): Unit {
        val cardName: String = item.account?.displayName
            ?: getString(R.string.accounts_digits_unknown)
        itemBinding.dueCardNameText.text = cardName
        val dueDate: String = DateFormat.getDateInstance(DateFormat.MEDIUM)
            .format(Date(item.statement.dueDateEpochMs))
        val currencyCode: String = item.account?.currencyCode ?: "INR"
        itemBinding.dueAmountText.text = MoneyFormats.formatAbsolute(
            item.outstandingMinor,
            currencyCode
        )
        val parts: MutableList<String> = mutableListOf(
            getString(R.string.due_date_format, dueDate),
            AccountCopy.statementStatusLabel(requireContext(), item.statement.status)
        )
        item.statement.minimumDueMinor?.let { minimum ->
            parts.add(
                0,
                getString(
                    R.string.due_minimum_format,
                    MoneyFormats.formatAbsolute(minimum, currencyCode)
                )
            )
        }
        if (item.statement.paidMinor > 0L) {
            parts.add(
                getString(
                    R.string.due_paid_format,
                    MoneyFormats.formatAbsolute(item.statement.paidMinor, currencyCode)
                )
            )
        }
        itemBinding.dueMetaText.text = parts.joinToString(" · ")
        val isApproved: Boolean = item.account?.isApproved == true
        val isPaid: Boolean = item.group == DueGroupId.PAID
        if (!isApproved && !isPaid) {
            itemBinding.dueActionButton.setText(R.string.approve_account_save)
            itemBinding.dueActionButton.contentDescription = getString(
                R.string.accounts_approve_card_content_description,
                cardName
            )
            itemBinding.dueActionButton.setOnClickListener { button ->
                HapticFeedbacks.performConfirm(button)
                val account = item.account ?: return@setOnClickListener
                AccountSheets.showApproveDialog(
                    fragment = this@AccountsFragment,
                    account = account,
                    accounts = viewModel.uiState.value.accounts.map { current -> current.account },
                    onEvent = viewModel::onEvent
                )
            }
            return
        }
        // "Undo paid" only fits a bill you marked paid yourself. A statement a repayment paid is not something to
        // undo; reopening it is a deliberate override.
        val linkedMinor: Long = viewModel.uiState.value.linkedRepaymentMinorByStatement[item.statement.id] ?: 0L
        val paidByRepayment: Boolean =
            StatementPaidSource.isPaidByRepayment(isPaid, item.statement.paidMinor, linkedMinor)
        itemBinding.dueActionButton.setText(
            when {
                paidByRepayment -> R.string.action_mark_unpaid
                isPaid -> R.string.action_undo_paid
                else -> R.string.action_mark_paid
            }
        )
        itemBinding.dueActionButton.contentDescription = getString(
            when {
                paidByRepayment -> R.string.action_mark_unpaid_content_description
                isPaid -> R.string.action_undo_paid_content_description
                else -> R.string.action_mark_paid_content_description
            }
        )
        itemBinding.dueActionButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            if (isPaid) {
                viewModel.onEvent(AccountsEvent.ReopenStatement(item.statement.id))
            } else {
                viewModel.onEvent(AccountsEvent.MarkStatementPaid(item.statement.id))
            }
        }
    }

    private fun groupLabel(groupId: DueGroupId): String {
        return when (groupId) {
            DueGroupId.OVERDUE -> getString(R.string.due_group_overdue)
            DueGroupId.DUE_SOON -> getString(R.string.due_group_due_soon)
            DueGroupId.LATER -> getString(R.string.due_group_later)
            DueGroupId.PAID -> getString(R.string.due_group_paid)
        }
    }

    private fun renderCombinedRewards(combined: CombinedRewards?): Unit {
        val text: TextView = binding?.combinedRewardsText ?: return
        val rate: Int? = combined?.returnRateBps
        text.isVisible = rate != null
        if (combined == null || rate == null) {
            return
        }
        val line: String = getString(
            R.string.rewards_combined_format,
            AccountCopy.returnRate(rate, resources.configuration.locales[0])
        )
        text.text = if (combined.cardsWithoutValue > 0) {
            line + "\n" + resources.getQuantityString(
                R.plurals.rewards_combined_unvalued,
                combined.cardsWithoutValue,
                combined.cardsWithoutValue
            )
        } else {
            line
        }
    }
}
