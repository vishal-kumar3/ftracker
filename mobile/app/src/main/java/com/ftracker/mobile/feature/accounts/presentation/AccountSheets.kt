package com.ftracker.mobile.feature.accounts.presentation

import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Spinner
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.databinding.DialogAddAccountBinding
import com.ftracker.mobile.databinding.DialogEditAccountBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.AccountApproval
import com.ftracker.mobile.feature.accounts.domain.AccountMatcher
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.math.BigDecimal
import java.math.RoundingMode

object AccountSheets {
    fun showAddDialog(fragment: Fragment, onEvent: (AccountsEvent) -> Unit): Unit {
        val dialogBinding: DialogAddAccountBinding = DialogAddAccountBinding.inflate(fragment.layoutInflater)
        val kinds: List<KindOption> = listOf(
            KindOption("CREDIT_CARD", fragment.getString(R.string.account_kind_credit_card)),
            KindOption("DEBIT_CARD", fragment.getString(R.string.account_kind_debit_card)),
            KindOption("BANK", fragment.getString(R.string.account_kind_bank))
        )
        dialogBinding.kindSpinner.adapter = ArrayAdapter(
            fragment.requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            kinds.map { option -> option.label }
        )
        dialogBinding.sheetHeader.bind(fragment.getString(R.string.add_account_title))
        bindKindChips(fragment, dialogBinding.kindChipGroup, dialogBinding.kindSpinner, kinds, 0) { kind: String ->
            dialogBinding.creditLimitLayout.isVisible = kind == "CREDIT_CARD"
        }
        dialogBinding.creditLimitLayout.isVisible = true
        val sheet: BottomSheetDialog = accountSheet(fragment, dialogBinding.root)
        dialogBinding.sheetHeader.setOnCloseClick { sheet.dismiss() }
        dialogBinding.cancelButton.setOnClickListener { sheet.dismiss() }
        dialogBinding.saveButton.setOnClickListener { button: View ->
            val displayName: String = dialogBinding.displayNameInput.text?.toString()?.trim().orEmpty()
            if (displayName.isBlank()) {
                dialogBinding.displayNameInput.error = fragment.getString(R.string.edit_account_name_error)
                return@setOnClickListener
            }
            val bankCode: String = dialogBinding.bankCodeInput.text?.toString()?.trim().orEmpty()
            if (bankCode.isBlank()) {
                dialogBinding.bankCodeInput.error = fragment.getString(R.string.add_account_bank_error)
                return@setOnClickListener
            }
            val lastDigits: String = dialogBinding.lastDigitsInput.text?.toString()?.trim().orEmpty()
            if (!lastDigits.matches(LAST_DIGITS_PATTERN)) {
                dialogBinding.lastDigitsInput.error = fragment.getString(R.string.add_account_digits_error)
                return@setOnClickListener
            }
            val kind: String = kinds[dialogBinding.kindSpinner.selectedItemPosition].code
            val creditLimitMinor: Long? = parseOptionalAmountMinor(
                dialogBinding.creditLimitInput.text?.toString().orEmpty()
            )
            if (!AccountApproval.canApprove(kind, creditLimitMinor)) {
                dialogBinding.creditLimitInput.error = fragment.getString(R.string.edit_credit_limit_required)
                return@setOnClickListener
            }
            val rewardBpsText: String = dialogBinding.rewardBpsInput.text?.toString()?.trim().orEmpty()
            val rewardBaseBps: Int? = if (rewardBpsText.isBlank()) {
                null
            } else {
                parseRewardPercentToBps(rewardBpsText)
            }
            if (rewardBpsText.isNotBlank() && rewardBaseBps == null) {
                dialogBinding.rewardBpsInput.error = fragment.getString(R.string.edit_reward_bps_error)
                return@setOnClickListener
            }
            onEvent(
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

    fun showApproveDialog(
        fragment: Fragment,
        account: AccountEntity,
        accounts: List<AccountEntity>,
        onEvent: (AccountsEvent) -> Unit
    ): Unit {
        val dialogBinding: DialogEditAccountBinding = DialogEditAccountBinding.inflate(fragment.layoutInflater)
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
            KindOption("BANK", fragment.getString(R.string.account_kind_bank)),
            KindOption("DEBIT_CARD", fragment.getString(R.string.account_kind_debit_card)),
            KindOption("CREDIT_CARD", fragment.getString(R.string.account_kind_credit_card))
        )
        val canPickKind: Boolean = account.kind == "BANK"
        dialogBinding.kindLabel.isVisible = canPickKind
        dialogBinding.kindSpinner.isVisible = canPickKind
        dialogBinding.creditLimitLayout.isVisible = account.kind == "CREDIT_CARD" || canPickKind
        if (canPickKind) {
            dialogBinding.kindSpinner.adapter = ArrayAdapter(
                fragment.requireContext(),
                android.R.layout.simple_spinner_dropdown_item,
                kinds.map { option -> option.label }
            )
        }
        dialogBinding.lastDigitsInput.setText(account.lastDigits.orEmpty())
        val targets: List<AccountEntity> = accounts.filter { target -> AccountMatcher.canMergeCard(account, target) }
        val dialog: AlertDialog = MaterialAlertDialogBuilder(fragment.requireContext())
            .setTitle(R.string.approve_account_title)
            .apply {
                if (targets.isNotEmpty()) setNeutralButton(R.string.card_merge_action) { _, _ ->
                    showMergeTargets(fragment, account, targets, onEvent)
                }
            }
            .setMessage(
                AccountCopy.kindAndDigits(
                    fragment.requireContext(),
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
                            fragment.requireContext(),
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
                    dialogBinding.displayNameInput.error = fragment.getString(R.string.edit_account_name_error)
                    return@setOnClickListener
                }
                val lastDigits: String =
                    dialogBinding.lastDigitsInput.text?.toString()?.trim().orEmpty()
                if (!lastDigits.matches(LAST_DIGITS_PATTERN)) {
                    dialogBinding.lastDigitsInput.error = fragment.getString(R.string.add_account_digits_error)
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
                    dialogBinding.creditLimitInput.error = fragment.getString(R.string.edit_credit_limit_required)
                    return@setOnClickListener
                }
                val rewardBpsText: String = dialogBinding.rewardBpsInput.text?.toString()?.trim().orEmpty()
                val rewardBaseBps: Int? = if (rewardBpsText.isBlank()) {
                    null
                } else {
                    parseRewardPercentToBps(rewardBpsText)
                }
                if (rewardBpsText.isNotBlank() && rewardBaseBps == null) {
                    dialogBinding.rewardBpsInput.error = fragment.getString(R.string.edit_reward_bps_error)
                    return@setOnClickListener
                }
                onEvent(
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

    fun showRejectDialog(fragment: Fragment, account: AccountEntity, onEvent: (AccountsEvent) -> Unit): Unit {
        MaterialAlertDialogBuilder(fragment.requireContext())
            .setTitle(R.string.reject_account_title)
            .setMessage(R.string.reject_account_message)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.reject_account_confirm) { dialogInterface, _ ->
                HapticFeedbacks.performConfirm(
                    (dialogInterface as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE)
                )
                onEvent(AccountsEvent.RejectAccount(accountId = account.id))
            }
            .show()
    }

    fun showEditDialog(
        fragment: Fragment,
        account: AccountEntity,
        onEvent: (AccountsEvent) -> Unit,
        includeStatementDay: Boolean = false,
        showDelete: Boolean = false
    ): Unit {
        val dialogBinding: DialogEditAccountBinding = DialogEditAccountBinding.inflate(fragment.layoutInflater)
        val kinds: List<KindOption> = listOf(
            KindOption("CREDIT_CARD", fragment.getString(R.string.account_kind_credit_card)),
            KindOption("DEBIT_CARD", fragment.getString(R.string.account_kind_debit_card)),
            KindOption("BANK", fragment.getString(R.string.account_kind_bank))
        )
        dialogBinding.kindSpinner.adapter = ArrayAdapter(
            fragment.requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            kinds.map { option -> option.label }
        )
        dialogBinding.displayNameInput.setText(account.displayName)
        dialogBinding.bankCodeInput.setText(account.bankCode.orEmpty())
        dialogBinding.lastDigitsInput.setText(account.lastDigits.orEmpty())
        val kindIndex: Int = kinds.indexOfFirst { option -> option.code == account.kind }
            .coerceAtLeast(0)
        dialogBinding.kindSpinner.setSelection(kindIndex)
        dialogBinding.sheetHeader.bind(fragment.getString(R.string.edit_account_title))
        dialogBinding.identityFacts.text = fragment.getString(
            R.string.edit_account_identity,
            account.bankCode.orEmpty(),
            AccountCopy.kindLabel(fragment.requireContext(), account.kind),
            account.lastDigits.orEmpty()
        )
        bindKindChips(fragment, dialogBinding.kindChipGroup, dialogBinding.kindSpinner, kinds, kindIndex) { kind: String ->
            dialogBinding.creditLimitLayout.isVisible = kind == "CREDIT_CARD"
            if (includeStatementDay) {
                dialogBinding.statementDayLayout.isVisible = kind == "CREDIT_CARD"
            }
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
        if (includeStatementDay) {
            dialogBinding.statementDayInput.setText(account.statementDay?.toString().orEmpty())
        }
        dialogBinding.sheetActions.isVisible = true
        dialogBinding.deleteAccountButton.isVisible = showDelete
        val sheet: BottomSheetDialog = accountSheet(fragment, dialogBinding.root)
        dialogBinding.sheetHeader.setOnCloseClick { sheet.dismiss() }
        dialogBinding.cancelButton.setOnClickListener { sheet.dismiss() }
        if (showDelete) {
            dialogBinding.deleteAccountButton.setOnClickListener {
                sheet.dismiss()
                showDeleteAccountDialog(fragment, account, onEvent)
            }
        }
        dialogBinding.saveButton.setOnClickListener { button: View ->
            val displayName: String = dialogBinding.displayNameInput.text?.toString()?.trim().orEmpty()
            if (displayName.isBlank()) {
                dialogBinding.displayNameInput.error = fragment.getString(R.string.edit_account_name_error)
                return@setOnClickListener
            }
            val bankCode: String = dialogBinding.bankCodeInput.text?.toString()?.trim().orEmpty()
            if (bankCode.isBlank()) {
                dialogBinding.bankCodeInput.error = fragment.getString(R.string.add_account_bank_error)
                return@setOnClickListener
            }
            val lastDigits: String = dialogBinding.lastDigitsInput.text?.toString()?.trim().orEmpty()
            if (!lastDigits.matches(LAST_DIGITS_PATTERN)) {
                dialogBinding.lastDigitsInput.error = fragment.getString(R.string.add_account_digits_error)
                return@setOnClickListener
            }
            val creditLimitMinor: Long? = parseOptionalAmountMinor(
                dialogBinding.creditLimitInput.text?.toString().orEmpty()
            )
            val kind: String = kinds[dialogBinding.kindSpinner.selectedItemPosition].code
            if (!AccountApproval.canApprove(kind, creditLimitMinor)) {
                dialogBinding.creditLimitInput.error = fragment.getString(R.string.edit_credit_limit_required)
                return@setOnClickListener
            }
            val rewardBpsText: String = dialogBinding.rewardBpsInput.text?.toString()?.trim().orEmpty()
            val rewardBaseBps: Int? = if (rewardBpsText.isBlank()) {
                null
            } else {
                parseRewardPercentToBps(rewardBpsText)
            }
            if (rewardBpsText.isNotBlank() && rewardBaseBps == null) {
                dialogBinding.rewardBpsInput.error = fragment.getString(R.string.edit_reward_bps_error)
                return@setOnClickListener
            }
            val statementDay: Int? = if (includeStatementDay) {
                val dayText: String = dialogBinding.statementDayInput.text?.toString()?.trim().orEmpty()
                val day: Int? = dayText.toIntOrNull()?.takeIf { value: Int -> value in AccountStatementDay.VALID }
                if (dayText.isNotBlank() && day == null) {
                    dialogBinding.statementDayLayout.error = fragment.getString(R.string.edit_statement_day_error)
                    return@setOnClickListener
                }
                day
            } else {
                AccountStatementDay.UNCHANGED
            }
            onEvent(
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

    fun showDeleteAccountDialog(fragment: Fragment, account: AccountEntity, onEvent: (AccountsEvent) -> Unit): Unit {
        MaterialAlertDialogBuilder(fragment.requireContext())
            .setTitle(R.string.delete_account_title)
            .setMessage(R.string.delete_account_message)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.delete_account_confirm) { dialogInterface, _ ->
                HapticFeedbacks.performConfirm(
                    (dialogInterface as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE)
                )
                onEvent(AccountsEvent.RejectAccount(accountId = account.id))
            }
            .show()
    }

    private fun showMergeTargets(
        fragment: Fragment,
        source: AccountEntity,
        targets: List<AccountEntity>,
        onEvent: (AccountsEvent) -> Unit
    ): Unit {
        fun label(card: AccountEntity): String =
            fragment.getString(R.string.card_merge_label, card.displayName, card.bankCode, card.lastDigits)
        MaterialAlertDialogBuilder(fragment.requireContext()).setTitle(R.string.card_merge_choose)
            .setItems(targets.map(::label).toTypedArray()) { _, index ->
                val target: AccountEntity = targets[index]
                MaterialAlertDialogBuilder(fragment.requireContext()).setTitle(R.string.card_merge_action)
                    .setMessage(fragment.getString(R.string.card_merge_confirm, label(source), label(target)))
                    .setNegativeButton(R.string.edit_cancel, null)
                    .setPositiveButton(R.string.card_merge_action) { _, _ ->
                        onEvent(AccountsEvent.MergeCard(source.id, target.id))
                    }.show()
            }.setNegativeButton(R.string.edit_cancel, null).show()
    }

    private fun accountSheet(fragment: Fragment, content: View): BottomSheetDialog {
        val sheet: BottomSheetDialog = BottomSheetDialog(
            fragment.requireContext(),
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
        fragment: Fragment,
        group: ChipGroup,
        spinner: Spinner,
        kinds: List<KindOption>,
        selectedIndex: Int,
        onKind: (String) -> Unit
    ): Unit {
        group.removeAllViews()
        spinner.setSelection(selectedIndex)
        kinds.forEachIndexed { index: Int, option: KindOption ->
            val chip: Chip = fragment.layoutInflater.inflate(R.layout.view_filter_chip, group, false) as Chip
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

    private val MINOR_UNIT_MULTIPLIER: BigDecimal = BigDecimal("100")
    private val LAST_DIGITS_PATTERN: Regex = Regex("^[0-9]{3,6}$")
}
