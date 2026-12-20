package com.ftracker.mobile.feature.accounts.presentation

import com.ftracker.mobile.feature.accounts.domain.StatementPaidSource
import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import com.ftracker.mobile.feature.accounts.domain.CombinedRewards
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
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
import com.ftracker.mobile.databinding.DialogAddAccountBinding
import com.ftracker.mobile.databinding.DialogEditAccountBinding
import com.ftracker.mobile.databinding.FragmentAccountsBinding
import com.ftracker.mobile.databinding.ItemDueStatementBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.AccountApproval
import com.ftracker.mobile.feature.accounts.domain.AccountMatcher
import com.ftracker.mobile.feature.transactions.domain.StatementLineMatcher
import com.ftracker.mobile.feature.accounts.domain.DueGroupId
import com.ftracker.mobile.feature.accounts.domain.DueTimelineGroup
import com.ftracker.mobile.feature.accounts.domain.DueTimelineItem
import com.ftracker.mobile.feature.accounts.reminders.ReminderPreferences
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.widget.Spinner
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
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
    private val adapter: AccountsAdapter = AccountsAdapter(
        onOpen = { item ->
            findNavController().navigate(
                R.id.action_accounts_to_cardDetail,
                CardDetailFragment.args(item.account.id)
            )
        },
        onEdit = { item -> showEditDialog(item.account) },
        onApprove = { item -> showApproveDialog(item.account) },
        onReject = { item -> showRejectDialog(item.account) },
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
        viewBinding.accountsList.adapter = adapter
        viewBinding.accountsList.addItemDecoration(
            com.google.android.material.divider.MaterialDividerItemDecoration(
                requireContext(),
                com.google.android.material.divider.MaterialDividerItemDecoration.VERTICAL
            ).apply {
                isLastItemDecorated = false
            }
        )
        viewBinding.emptyState.emptyStateTitle.setText(R.string.accounts_empty_title)
        viewBinding.emptyState.emptyStateBody.setText(R.string.accounts_empty)
        viewBinding.emptyState.emptyStateAction.setText(R.string.add_account_content_description)
        viewBinding.emptyState.emptyStateAction.isVisible = true
        viewBinding.emptyState.emptyStateAction.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            showAddDialog()
        }
        viewBinding.addAccountHeaderButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            showAddDialog()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state ->
                        adapter.submitList(state.accounts)
                        renderDueTimeline(state.dueGroups)
                        val isEmpty: Boolean = state.accounts.isEmpty()
                        binding?.emptyState?.root?.isVisible = isEmpty
                        binding?.accountsList?.isVisible = !isEmpty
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
                                            AccountsEvent.ReopenStatement(effect.statementId)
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
                showApproveDialog(account)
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

    private fun showAddDialog(): Unit {
        val dialogBinding: DialogAddAccountBinding = DialogAddAccountBinding.inflate(layoutInflater)
        val kinds: List<KindOption> = listOf(
            KindOption("CREDIT_CARD", getString(R.string.account_kind_credit_card)),
            KindOption("DEBIT_CARD", getString(R.string.account_kind_debit_card)),
            KindOption("BANK", getString(R.string.account_kind_bank))
        )
        dialogBinding.kindSpinner.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            kinds.map { option -> option.label }
        )
        dialogBinding.sheetHeader.bind(getString(R.string.add_account_title))
        bindKindChips(dialogBinding.kindChipGroup, dialogBinding.kindSpinner, kinds, 0) { kind: String ->
            dialogBinding.creditLimitLayout.isVisible = kind == "CREDIT_CARD"
        }
        dialogBinding.creditLimitLayout.isVisible = true
        val sheet: BottomSheetDialog = accountSheet(dialogBinding.root)
        dialogBinding.sheetHeader.setOnCloseClick { sheet.dismiss() }
        dialogBinding.cancelButton.setOnClickListener { sheet.dismiss() }
        dialogBinding.saveButton.setOnClickListener { button: View ->
            val displayName: String = dialogBinding.displayNameInput.text?.toString()?.trim().orEmpty()
            if (displayName.isBlank()) {
                dialogBinding.displayNameInput.error = getString(R.string.edit_account_name_error)
                return@setOnClickListener
            }
            val bankCode: String = dialogBinding.bankCodeInput.text?.toString()?.trim().orEmpty()
            if (bankCode.isBlank()) {
                dialogBinding.bankCodeInput.error = getString(R.string.add_account_bank_error)
                return@setOnClickListener
            }
            val lastDigits: String = dialogBinding.lastDigitsInput.text?.toString()?.trim().orEmpty()
            if (!lastDigits.matches(LAST_DIGITS_PATTERN)) {
                dialogBinding.lastDigitsInput.error = getString(R.string.add_account_digits_error)
                return@setOnClickListener
            }
            val kind: String = kinds[dialogBinding.kindSpinner.selectedItemPosition].code
            val creditLimitMinor: Long? = parseOptionalAmountMinor(
                dialogBinding.creditLimitInput.text?.toString().orEmpty()
            )
            if (!AccountApproval.canApprove(kind, creditLimitMinor)) {
                dialogBinding.creditLimitInput.error = getString(R.string.edit_credit_limit_required)
                return@setOnClickListener
            }
            val rewardBpsText: String = dialogBinding.rewardBpsInput.text?.toString()?.trim().orEmpty()
            val rewardBaseBps: Int? = if (rewardBpsText.isBlank()) {
                null
            } else {
                parseRewardPercentToBps(rewardBpsText)
            }
            if (rewardBpsText.isNotBlank() && rewardBaseBps == null) {
                dialogBinding.rewardBpsInput.error = getString(R.string.edit_reward_bps_error)
                return@setOnClickListener
            }
            viewModel.onEvent(
                AccountsEvent.CreateAccount(
                    displayName = displayName,
                    kind = kind,
                    bankCode = bankCode,
                    lastDigits = lastDigits,
                    creditLimitMinor = creditLimitMinor,
                    rewardBaseBps = rewardBaseBps
                )
            )
            HapticFeedbacks.performConfirm(button)
            sheet.dismiss()
        }
        sheet.show()
    }

    private fun showApproveDialog(account: AccountEntity): Unit {
        val dialogBinding: DialogEditAccountBinding = DialogEditAccountBinding.inflate(layoutInflater)
        dialogBinding.sheetHeader.isVisible = false
        dialogBinding.kindChipGroup.isVisible = false
        dialogBinding.identityFacts.isVisible = false
        dialogBinding.displayNameInput.setText(account.displayName)
        dialogBinding.creditLimitInput.setText(
            account.creditLimitMinor?.let { value ->
                BigDecimal(value).divide(MINOR_UNIT_MULTIPLIER).toPlainString()
            }.orEmpty()
        )
        dialogBinding.rewardBpsLayout.isVisible = false
        dialogBinding.archivedSwitch.isVisible = false
        dialogBinding.bankCodeLayout.isVisible = false
        // A vague "Card XX1234" alert is filed as a plain bank account (it could be a debit card). Let the user say
        // what it is here; a credit card then needs a limit like any other.
        val kinds: List<KindOption> = listOf(
            KindOption("BANK", getString(R.string.account_kind_bank)),
            KindOption("DEBIT_CARD", getString(R.string.account_kind_debit_card)),
            KindOption("CREDIT_CARD", getString(R.string.account_kind_credit_card))
        )
        val canPickKind: Boolean = account.kind == "BANK"
        dialogBinding.kindLabel.isVisible = canPickKind
        dialogBinding.kindSpinner.isVisible = canPickKind
        dialogBinding.creditLimitLayout.isVisible = account.kind == "CREDIT_CARD" || canPickKind
        if (canPickKind) {
            dialogBinding.kindSpinner.adapter = ArrayAdapter(
                requireContext(),
                android.R.layout.simple_spinner_dropdown_item,
                kinds.map { option -> option.label }
            )
        }
        dialogBinding.lastDigitsInput.setText(account.lastDigits.orEmpty())
        val targets: List<AccountEntity> = viewModel.uiState.value.accounts.map { it.account }
            .filter { AccountMatcher.canMergeCard(account, it) }
        val dialog: AlertDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.approve_account_title)
            .apply {
                if (targets.isNotEmpty()) setNeutralButton(R.string.card_merge_action) { _, _ ->
                    showMergeTargets(account, targets)
                }
            }
            .setMessage(
                AccountCopy.kindAndDigits(
                    requireContext(),
                    account.kind,
                    account.lastDigits
                )
            )
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.approve_account_save, null)
            .create()
        if (canPickKind) {
            dialogBinding.kindSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long): Unit {
                    val selectedKind: String = kinds.getOrNull(position)?.code ?: account.kind
                    dialogBinding.creditLimitLayout.isVisible = selectedKind == "CREDIT_CARD"
                    dialog.setMessage(
                        AccountCopy.kindAndDigits(
                            requireContext(),
                            selectedKind,
                            account.lastDigits
                        )
                    )
                }
                override fun onNothingSelected(parent: AdapterView<*>?): Unit = Unit
            }
        }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val displayName: String = dialogBinding.displayNameInput.text?.toString()?.trim().orEmpty()
                if (displayName.isBlank()) {
                    dialogBinding.displayNameInput.error = getString(R.string.edit_account_name_error)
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
                val pickedKind: String = if (canPickKind) {
                    kinds[dialogBinding.kindSpinner.selectedItemPosition].code
                } else {
                    account.kind
                }
                if (!AccountApproval.canApprove(pickedKind, creditLimitMinor)) {
                    dialogBinding.creditLimitInput.error = getString(R.string.edit_credit_limit_required)
                    return@setOnClickListener
                }
                val rewardBpsText: String = dialogBinding.rewardBpsInput.text?.toString()?.trim().orEmpty()
                val rewardBaseBps: Int? = if (rewardBpsText.isBlank()) {
                    null
                } else {
                    parseRewardPercentToBps(rewardBpsText)
                }
                if (rewardBpsText.isNotBlank() && rewardBaseBps == null) {
                    dialogBinding.rewardBpsInput.error = getString(R.string.edit_reward_bps_error)
                    return@setOnClickListener
                }
                viewModel.onEvent(
                    AccountsEvent.ApproveAccount(
                        accountId = account.id,
                        displayName = displayName,
                        lastDigits = lastDigits,
                        creditLimitMinor = creditLimitMinor,
                        rewardBaseBps = rewardBaseBps,
                        kind = pickedKind.takeIf { canPickKind && it != account.kind }
                    )
                )
                HapticFeedbacks.performConfirm(dialog.getButton(AlertDialog.BUTTON_POSITIVE))
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showMergeTargets(source: AccountEntity, targets: List<AccountEntity>): Unit {
        fun label(card: AccountEntity): String =
            getString(R.string.card_merge_label, card.displayName, card.bankCode, card.lastDigits)
        MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.card_merge_choose)
            .setItems(targets.map(::label).toTypedArray()) { _, index ->
                val target: AccountEntity = targets[index]
                MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.card_merge_action)
                    .setMessage(getString(R.string.card_merge_confirm, label(source), label(target)))
                    .setNegativeButton(R.string.edit_cancel, null)
                    .setPositiveButton(R.string.card_merge_action) { _, _ ->
                        viewModel.onEvent(AccountsEvent.MergeCard(source.id, target.id))
                    }.show()
            }.setNegativeButton(R.string.edit_cancel, null).show()
    }

    private fun showRejectDialog(account: AccountEntity): Unit {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.reject_account_title)
            .setMessage(R.string.reject_account_message)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.reject_account_confirm) { dialogInterface, _ ->
                HapticFeedbacks.performConfirm(
                    (dialogInterface as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE)
                )
                viewModel.onEvent(AccountsEvent.RejectAccount(accountId = account.id))
            }
            .show()
    }

    private fun showEditDialog(account: AccountEntity): Unit {
        val dialogBinding: DialogEditAccountBinding = DialogEditAccountBinding.inflate(layoutInflater)
        val kinds: List<KindOption> = listOf(
            KindOption("CREDIT_CARD", getString(R.string.account_kind_credit_card)),
            KindOption("DEBIT_CARD", getString(R.string.account_kind_debit_card)),
            KindOption("BANK", getString(R.string.account_kind_bank))
        )
        dialogBinding.kindSpinner.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            kinds.map { option -> option.label }
        )
        dialogBinding.displayNameInput.setText(account.displayName)
        dialogBinding.bankCodeInput.setText(account.bankCode.orEmpty())
        dialogBinding.lastDigitsInput.setText(account.lastDigits.orEmpty())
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
        }
        dialogBinding.creditLimitLayout.isVisible = account.kind == "CREDIT_CARD"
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
        dialogBinding.sheetActions.isVisible = true
        dialogBinding.deleteAccountButton.isVisible = true
        val sheet: BottomSheetDialog = accountSheet(dialogBinding.root)
        dialogBinding.sheetHeader.setOnCloseClick { sheet.dismiss() }
        dialogBinding.cancelButton.setOnClickListener { sheet.dismiss() }
        dialogBinding.deleteAccountButton.setOnClickListener {
            sheet.dismiss()
            showDeleteAccountDialog(account)
        }
        dialogBinding.saveButton.setOnClickListener { button: View ->
            val displayName: String = dialogBinding.displayNameInput.text?.toString()?.trim().orEmpty()
            if (displayName.isBlank()) {
                dialogBinding.displayNameInput.error = getString(R.string.edit_account_name_error)
                return@setOnClickListener
            }
            val bankCode: String = dialogBinding.bankCodeInput.text?.toString()?.trim().orEmpty()
            if (bankCode.isBlank()) {
                dialogBinding.bankCodeInput.error = getString(R.string.add_account_bank_error)
                return@setOnClickListener
            }
            val lastDigits: String = dialogBinding.lastDigitsInput.text?.toString()?.trim().orEmpty()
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
            val rewardBpsText: String = dialogBinding.rewardBpsInput.text?.toString()?.trim().orEmpty()
            val rewardBaseBps: Int? = if (rewardBpsText.isBlank()) {
                null
            } else {
                parseRewardPercentToBps(rewardBpsText)
            }
            if (rewardBpsText.isNotBlank() && rewardBaseBps == null) {
                dialogBinding.rewardBpsInput.error = getString(R.string.edit_reward_bps_error)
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
                    isApproved = account.isApproved
                )
            )
            HapticFeedbacks.performConfirm(button)
            sheet.dismiss()
        }
        sheet.show()
    }

    private fun showDeleteAccountDialog(account: AccountEntity): Unit {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.delete_account_title)
            .setMessage(R.string.delete_account_message)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.delete_account_confirm) { dialogInterface, _ ->
                HapticFeedbacks.performConfirm(
                    (dialogInterface as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE)
                )
                viewModel.onEvent(AccountsEvent.RejectAccount(accountId = account.id))
            }
            .show()
    }

    private fun accountSheet(content: View): BottomSheetDialog {
        val sheet: BottomSheetDialog = BottomSheetDialog(
            requireContext(),
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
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
        return sheet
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

    private companion object {
        private val MINOR_UNIT_MULTIPLIER: BigDecimal = BigDecimal("100")
        private val LAST_DIGITS_PATTERN: Regex = Regex("^[0-9]{3,6}$")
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
