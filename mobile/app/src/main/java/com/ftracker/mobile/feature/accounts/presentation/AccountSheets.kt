package com.ftracker.mobile.feature.accounts.presentation

import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.LinearLayout
import android.widget.Spinner
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.databinding.DialogAddAccountBinding
import com.ftracker.mobile.databinding.DialogEditAccountBinding
import com.ftracker.mobile.databinding.ItemAccountCardLookBinding
import com.ftracker.mobile.databinding.SheetMergeCardsBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.AccountApproval
import com.ftracker.mobile.feature.accounts.domain.AccountMatcher
import com.ftracker.mobile.feature.accounts.domain.AccountStatementDay
import com.ftracker.mobile.feature.accounts.domain.BankCodes
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.math.BigDecimal

object AccountSheets {
    fun showAddDialog(
        fragment: Fragment,
        existingLooks: List<CardLook> = emptyList(),
        onEvent: (AccountsEvent) -> Unit
    ): Unit {
        val dialogBinding: DialogAddAccountBinding = DialogAddAccountBinding.inflate(fragment.layoutInflater)
        val kinds: List<KindOption> = listOf(
            KindOption("CREDIT_CARD", fragment.getString(R.string.accounts_type_credit_card)),
            KindOption("DEBIT_CARD", fragment.getString(R.string.accounts_type_debit_card)),
            KindOption("BANK", fragment.getString(R.string.accounts_type_bank)),
            KindOption("WALLET", fragment.getString(R.string.accounts_type_wallet))
        )
        dialogBinding.kindSpinner.adapter = ArrayAdapter(
            fragment.requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            kinds.map { option -> option.label }
        )
        bindBankSuggestions(fragment, dialogBinding.bankCodeInput)
        dialogBinding.sheetHeader.bind(fragment.getString(R.string.accounts_add_title))
        var selectedLook: CardLook = AccountsFormValidator.preferredCardLook(existingLooks)
        fun updatePreview(): Unit {
            val name: String = dialogBinding.displayNameInput.text?.toString()?.trim().orEmpty()
            val bank: String = dialogBinding.bankCodeInput.text?.toString()?.trim().orEmpty()
            val digits: String = dialogBinding.lastDigitsInput.text?.toString()?.trim().orEmpty()
            val fallbackName: String = kinds[dialogBinding.kindSpinner.selectedItemPosition.coerceAtLeast(0)].label
            dialogBinding.cardPreviewName.text = name.ifBlank { fallbackName }
            dialogBinding.cardPreviewDigits.text = digits.takeIf { value -> value.isNotBlank() }?.let { value ->
                fragment.getString(R.string.accounts_digits_masked, value.takeLast(4))
            } ?: fragment.getString(R.string.accounts_preview_digits_empty)
            dialogBinding.cardPreviewIssuer.text = bank.ifBlank { fragment.getString(R.string.accounts_preview_bank) }
            dialogBinding.cardPreview.setBackgroundResource(cardLookArt(selectedLook))
            dialogBinding.saveButton.text = fragment.getString(
                R.string.accounts_add_button,
                name.ifBlank { fallbackName }
            )
        }
        bindCardLookPicker(fragment, dialogBinding.cardLookOptions, selectedLook) { look: CardLook ->
            selectedLook = look
            updatePreview()
        }
        updatePreview()
        dialogBinding.displayNameInput.doAfterTextChanged {
            updatePreview()
            dialogBinding.displayNameLayout.error = null
        }
        dialogBinding.bankCodeInput.doAfterTextChanged {
            updatePreview()
            dialogBinding.bankCodeLayout.error = null
        }
        dialogBinding.lastDigitsInput.doAfterTextChanged {
            updatePreview()
            dialogBinding.lastDigitsLayout.error = null
        }
        dialogBinding.creditLimitInput.doAfterTextChanged { dialogBinding.creditLimitLayout.error = null }
        dialogBinding.rewardBpsInput.doAfterTextChanged { dialogBinding.rewardBpsLayout.error = null }
        dialogBinding.statementDayInput.doAfterTextChanged { dialogBinding.statementDayLayout.error = null }
        dialogBinding.usageMarkInput.doAfterTextChanged { dialogBinding.usageMarkLayout.error = null }
        dialogBinding.optionalFieldsToggle.setOnClickListener {
            dialogBinding.optionalFieldsGroup.isVisible = !dialogBinding.optionalFieldsGroup.isVisible
            val isCreditCard: Boolean = kinds[dialogBinding.kindSpinner.selectedItemPosition].code == "CREDIT_CARD"
            dialogBinding.statementDayLayout.isVisible = isCreditCard && dialogBinding.optionalFieldsGroup.isVisible
            dialogBinding.rewardBpsLayout.isVisible = isCreditCard && dialogBinding.optionalFieldsGroup.isVisible
            dialogBinding.usageMarkLayout.isVisible = isCreditCard && dialogBinding.optionalFieldsGroup.isVisible
        }
        bindKindChips(fragment, dialogBinding.kindChipGroup, dialogBinding.kindSpinner, kinds, 0) { kind: String ->
            val isCreditCard: Boolean = kind == "CREDIT_CARD"
            dialogBinding.optionalFieldsToggle.isVisible = isCreditCard
            dialogBinding.optionalFieldsGroup.isVisible = isCreditCard && dialogBinding.optionalFieldsGroup.isVisible
            dialogBinding.creditLimitLayout.isVisible = isCreditCard
            dialogBinding.statementDayLayout.isVisible = isCreditCard && dialogBinding.optionalFieldsGroup.isVisible
            dialogBinding.rewardBpsLayout.isVisible = isCreditCard
            dialogBinding.usageMarkLayout.isVisible = isCreditCard
            updatePreview()
        }
        dialogBinding.statementDayLayout.isVisible = false
        dialogBinding.creditLimitLayout.isVisible = true
        val sheet: BottomSheetDialog = accountSheet(fragment, dialogBinding.root)
        dialogBinding.sheetHeader.setOnCloseClick { sheet.dismiss() }
        dialogBinding.cancelButton.setOnClickListener { sheet.dismiss() }
        dialogBinding.saveButton.setOnClickListener { button: View ->
            val displayName: String = dialogBinding.displayNameInput.text?.toString()?.trim().orEmpty()
            if (displayName.isBlank()) {
                dialogBinding.displayNameLayout.error = fragment.getString(R.string.edit_account_name_error)
                return@setOnClickListener
            }
            val bankCode: String = dialogBinding.bankCodeInput.text?.toString()?.trim().orEmpty()
            if (bankCode.isBlank()) {
                dialogBinding.bankCodeLayout.error = fragment.getString(R.string.accounts_bank_error)
                return@setOnClickListener
            }
            val lastDigits: String = dialogBinding.lastDigitsInput.text?.toString()?.trim().orEmpty()
            if (!AccountsFormValidator.isValidLastDigits(lastDigits)) {
                dialogBinding.lastDigitsLayout.error = fragment.getString(R.string.accounts_digits_error)
                return@setOnClickListener
            }
            val kind: String = kinds[dialogBinding.kindSpinner.selectedItemPosition].code
            val creditLimitMinor: Long? = AccountsFormValidator.parseAmountMinor(
                dialogBinding.creditLimitInput.text?.toString().orEmpty()
            )
            if (!AccountApproval.canApprove(kind, creditLimitMinor)) {
                dialogBinding.creditLimitLayout.error = fragment.getString(R.string.accounts_credit_limit_error)
                return@setOnClickListener
            }
            val rewardBpsText: String = dialogBinding.rewardBpsInput.text?.toString()?.trim().orEmpty()
            val rewardBaseBps: Int? = AccountsFormValidator.parseRewardRateBps(rewardBpsText)
            if (rewardBpsText.isNotBlank() && rewardBaseBps == null) {
                dialogBinding.rewardBpsLayout.error = fragment.getString(R.string.accounts_reward_rate_error)
                return@setOnClickListener
            }
            val statementDayText: String = dialogBinding.statementDayInput.text?.toString()?.trim().orEmpty()
            val statementDay: Int? = AccountsFormValidator.parseStatementDay(statementDayText)
            if (statementDayText.isNotBlank() && statementDay == null) {
                dialogBinding.statementDayLayout.error = fragment.getString(R.string.accounts_statement_day_error)
                return@setOnClickListener
            }
            val usageMarkText: String = dialogBinding.usageMarkInput.text?.toString()?.trim().orEmpty()
            val usageMark: Int? = AccountsFormValidator.parseUsageMark(usageMarkText, blankMeansOff = false)
            if (usageMarkText.isNotBlank() && usageMark == null) {
                dialogBinding.usageMarkLayout.error = fragment.getString(R.string.accounts_usage_mark_error)
                return@setOnClickListener
            }
            onEvent(
                AccountsEvent.CreateAccount(
                    displayName = displayName,
                    kind = kind,
                    bankCode = bankCode,
                    lastDigits = lastDigits,
                    creditLimitMinor = creditLimitMinor,
                    rewardBaseBps = rewardBaseBps,
                    statementDay = statementDay,
                    colorHex = selectedLook.hex,
                    utilizationTargetPercent = usageMark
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
        dialogBinding.sheetHeader.bind(fragment.getString(R.string.accounts_found_title))
        dialogBinding.accountFormSubtitle.text = fragment.getString(R.string.accounts_found_waiting)
        dialogBinding.identityFacts.isVisible = false
        dialogBinding.displayNameInput.setText(account.displayName)
        dialogBinding.creditLimitInput.setText(
            account.creditLimitMinor?.let { value ->
                BigDecimal(value).divide(BigDecimal("100")).toPlainString()
            }.orEmpty()
        )
        dialogBinding.lastDigitsInput.setText(account.lastDigits.orEmpty())
        dialogBinding.rewardBpsLayout.isVisible = false
        dialogBinding.usageMarkLayout.isVisible = false
        dialogBinding.statementDayLayout.isVisible = false
        dialogBinding.archivedSwitch.isVisible = false
        dialogBinding.bankCodeLayout.isVisible = false
        val kinds: List<KindOption> = listOf(
            KindOption("CREDIT_CARD", fragment.getString(R.string.accounts_type_credit_card)),
            KindOption("DEBIT_CARD", fragment.getString(R.string.accounts_type_debit_card)),
            KindOption("BANK", fragment.getString(R.string.accounts_type_bank)),
            KindOption("WALLET", fragment.getString(R.string.accounts_type_wallet))
        )
        val canPickKind: Boolean = account.kind == "BANK"
        dialogBinding.kindLabel.isVisible = canPickKind
        dialogBinding.kindChipGroup.isVisible = canPickKind
        dialogBinding.kindSpinner.isVisible = canPickKind
        dialogBinding.creditLimitLayout.isVisible = account.kind == "CREDIT_CARD" || canPickKind
        val kindIndex: Int = kinds.indexOfFirst { option -> option.code == account.kind }.coerceAtLeast(2)
        dialogBinding.kindSpinner.adapter = ArrayAdapter(
            fragment.requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            kinds.map { option -> option.label }
        )
        dialogBinding.kindSpinner.setSelection(kindIndex)
        bindKindChips(fragment, dialogBinding.kindChipGroup, dialogBinding.kindSpinner, kinds, kindIndex) { kind ->
            dialogBinding.creditLimitLayout.isVisible = kind == "CREDIT_CARD"
        }
        dialogBinding.lastDigitsLayout.isVisible = false
        dialogBinding.cardLookOptions.isVisible = false
        dialogBinding.cardLookTitle.isVisible = false
        dialogBinding.optionalFieldsToggle.isVisible = false
        dialogBinding.optionalFieldsGroup.isVisible = false
        dialogBinding.sheetActions.isVisible = false
        dialogBinding.approveCardActions.isVisible = true
        dialogBinding.deleteAccountButton.isVisible = false
        dialogBinding.archivedSwitch.isVisible = false
        dialogBinding.cardPreviewName.text = account.displayName
        dialogBinding.cardPreviewDigits.text = account.lastDigits?.let { digits ->
            fragment.getString(R.string.accounts_digits_masked, digits)
        } ?: fragment.getString(R.string.accounts_preview_digits_empty)
        dialogBinding.cardPreviewIssuer.text = account.bankCode.orEmpty()
        val selectedLook: CardLook = CardLook.of(account.colorHex, account.id)
        dialogBinding.cardPreview.setBackgroundResource(cardLookArt(selectedLook))
        dialogBinding.displayNameInput.doAfterTextChanged {
            dialogBinding.cardPreviewName.text = it?.toString()?.trim().orEmpty()
                .ifBlank { fragment.getString(R.string.accounts_preview_new_card) }
            dialogBinding.displayNameLayout.error = null
        }
        dialogBinding.creditLimitInput.doAfterTextChanged { dialogBinding.creditLimitLayout.error = null }
        val targets: List<AccountEntity> = accounts.filter { target -> AccountMatcher.canMergeCard(account, target) }
        if (canPickKind) {
            dialogBinding.kindSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long): Unit {
                    val selectedKind: String = kinds.getOrNull(position)?.code ?: account.kind
                    dialogBinding.creditLimitLayout.isVisible = selectedKind == "CREDIT_CARD"
                }
                override fun onNothingSelected(parent: AdapterView<*>?): Unit = Unit
            }
        }
        val sheet: BottomSheetDialog = accountSheet(fragment, dialogBinding.root)
        dialogBinding.sheetHeader.setOnCloseClick { sheet.dismiss() }
        dialogBinding.addThisCardButton.setOnClickListener { button ->
            val displayName: String = dialogBinding.displayNameInput.text?.toString()?.trim().orEmpty()
            if (displayName.isBlank()) {
                dialogBinding.displayNameLayout.error = fragment.getString(R.string.edit_account_name_error)
                return@setOnClickListener
            }
            val creditLimitMinor: Long? = AccountsFormValidator.parseAmountMinor(
                dialogBinding.creditLimitInput.text?.toString().orEmpty()
            )
            val pickedKind: String = if (canPickKind) kinds[dialogBinding.kindSpinner.selectedItemPosition].code else account.kind
            if (!AccountApproval.canApprove(pickedKind, creditLimitMinor)) {
                dialogBinding.creditLimitLayout.error = fragment.getString(R.string.accounts_credit_limit_error)
                return@setOnClickListener
            }
            onEvent(
                AccountsEvent.ApproveAccount(
                    accountId = account.id,
                    displayName = displayName,
                    lastDigits = account.lastDigits.orEmpty(),
                    creditLimitMinor = creditLimitMinor,
                    rewardBaseBps = account.rewardBaseBps,
                    kind = pickedKind.takeIf { canPickKind && it != account.kind },
                    colorHex = selectedLook.hex
                )
            )
            HapticFeedbacks.performConfirm(button)
            sheet.dismiss()
        }
        dialogBinding.itsOneIHaveButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            if (targets.isEmpty()) {
                MaterialAlertDialogBuilder(fragment.requireContext())
                    .setMessage(R.string.card_merge_unavailable)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            } else {
                sheet.dismiss()
                showMergeTargets(fragment, account, targets, onEvent)
            }
        }
        dialogBinding.notMineButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            sheet.dismiss()
            showRejectDialog(fragment, account, onEvent)
        }
        sheet.show()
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
        includeStatementDay: Boolean = true,
        showDelete: Boolean = false
    ): Unit {
        val dialogBinding: DialogEditAccountBinding = DialogEditAccountBinding.inflate(fragment.layoutInflater)
        val standardKinds: List<KindOption> = listOf(
            KindOption("CREDIT_CARD", fragment.getString(R.string.accounts_type_credit_card)),
            KindOption("DEBIT_CARD", fragment.getString(R.string.accounts_type_debit_card)),
            KindOption("BANK", fragment.getString(R.string.accounts_type_bank)),
            KindOption("WALLET", fragment.getString(R.string.accounts_type_wallet))
        )
        val kinds: List<KindOption> = if (standardKinds.any { option -> option.code == account.kind }) {
            standardKinds
        } else {
            standardKinds + KindOption(account.kind, AccountCopy.kindLabel(fragment.requireContext(), account.kind))
        }
        dialogBinding.kindSpinner.adapter = ArrayAdapter(
            fragment.requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            kinds.map { option -> option.label }
        )
        dialogBinding.displayNameInput.setText(account.displayName)
        bindBankSuggestions(fragment, dialogBinding.bankCodeInput)
        dialogBinding.bankCodeInput.setText(account.bankCode.orEmpty())
        dialogBinding.lastDigitsInput.setText(account.lastDigits.orEmpty())
        val kindIndex: Int = kinds.indexOfFirst { option -> option.code == account.kind }
            .coerceAtLeast(0)
        dialogBinding.kindSpinner.setSelection(kindIndex)
        dialogBinding.sheetHeader.bind(account.displayName)
        dialogBinding.accountFormSubtitle.text = fragment.getString(R.string.accounts_edit_subtitle)
        dialogBinding.identityFacts.text = fragment.getString(
            R.string.edit_account_identity,
            account.bankCode.orEmpty(),
            AccountCopy.kindLabel(fragment.requireContext(), account.kind),
            account.lastDigits.orEmpty()
        )
        var selectedLook: CardLook = CardLook.of(account.colorHex, account.id)
        fun updatePreview(): Unit {
            val name: String = dialogBinding.displayNameInput.text?.toString()?.trim().orEmpty()
            val bank: String = dialogBinding.bankCodeInput.text?.toString()?.trim().orEmpty()
            val digits: String = dialogBinding.lastDigitsInput.text?.toString()?.trim().orEmpty()
            dialogBinding.cardPreviewName.text = name.ifBlank { fragment.getString(R.string.accounts_preview_new_card) }
            dialogBinding.cardPreviewDigits.text = digits.takeIf { value -> value.isNotBlank() }?.let { value ->
                fragment.getString(R.string.accounts_digits_masked, value.takeLast(4))
            } ?: fragment.getString(R.string.accounts_preview_digits_empty)
            dialogBinding.cardPreviewIssuer.text = bank.ifBlank { fragment.getString(R.string.accounts_preview_bank) }
            dialogBinding.cardPreview.setBackgroundResource(cardLookArt(selectedLook))
        }
        bindCardLookPicker(fragment, dialogBinding.cardLookOptions, selectedLook) { look: CardLook ->
            selectedLook = look
            updatePreview()
        }
        dialogBinding.displayNameInput.doAfterTextChanged {
            updatePreview()
            dialogBinding.displayNameLayout.error = null
        }
        dialogBinding.bankCodeInput.doAfterTextChanged {
            updatePreview()
            dialogBinding.bankCodeLayout.error = null
        }
        dialogBinding.lastDigitsInput.doAfterTextChanged {
            updatePreview()
            dialogBinding.lastDigitsLayout.error = null
        }
        dialogBinding.creditLimitInput.doAfterTextChanged { dialogBinding.creditLimitLayout.error = null }
        dialogBinding.rewardBpsInput.doAfterTextChanged { dialogBinding.rewardBpsLayout.error = null }
        dialogBinding.statementDayInput.doAfterTextChanged { dialogBinding.statementDayLayout.error = null }
        dialogBinding.usageMarkInput.doAfterTextChanged { dialogBinding.usageMarkLayout.error = null }
        dialogBinding.optionalFieldsToggle.setOnClickListener {
            dialogBinding.optionalFieldsGroup.isVisible = !dialogBinding.optionalFieldsGroup.isVisible
            val isCreditCard: Boolean = kinds[dialogBinding.kindSpinner.selectedItemPosition].code == "CREDIT_CARD"
            dialogBinding.statementDayLayout.isVisible =
                includeStatementDay && isCreditCard && dialogBinding.optionalFieldsGroup.isVisible
            dialogBinding.rewardBpsLayout.isVisible = isCreditCard && dialogBinding.optionalFieldsGroup.isVisible
            dialogBinding.usageMarkLayout.isVisible = isCreditCard && dialogBinding.optionalFieldsGroup.isVisible
        }
        bindKindChips(fragment, dialogBinding.kindChipGroup, dialogBinding.kindSpinner, kinds, kindIndex) { kind: String ->
            val isCreditCard: Boolean = kind == "CREDIT_CARD"
            dialogBinding.optionalFieldsToggle.isVisible = isCreditCard
            dialogBinding.optionalFieldsGroup.isVisible = isCreditCard && dialogBinding.optionalFieldsGroup.isVisible
            dialogBinding.creditLimitLayout.isVisible = isCreditCard
            if (includeStatementDay) {
                dialogBinding.statementDayLayout.isVisible =
                    isCreditCard && dialogBinding.optionalFieldsGroup.isVisible
            }
            dialogBinding.rewardBpsLayout.isVisible = isCreditCard
            dialogBinding.usageMarkLayout.isVisible = isCreditCard
        }
        dialogBinding.optionalFieldsToggle.isVisible = account.kind == "CREDIT_CARD"
        dialogBinding.creditLimitLayout.isVisible = account.kind == "CREDIT_CARD"
        dialogBinding.statementDayLayout.isVisible = includeStatementDay && account.kind == "CREDIT_CARD"
        dialogBinding.creditLimitInput.setText(
            account.creditLimitMinor?.let { value ->
                BigDecimal(value).divide(BigDecimal("100")).toPlainString()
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
        dialogBinding.usageMarkInput.setText(
            account.utilizationTargetPercent.takeIf { percent -> percent > 0 }?.toString().orEmpty()
        )
        updatePreview()
        dialogBinding.sheetActions.isVisible = true
        dialogBinding.saveButton.setText(R.string.accounts_save_changes_button)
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
                dialogBinding.displayNameLayout.error = fragment.getString(R.string.edit_account_name_error)
                return@setOnClickListener
            }
            val bankCode: String = dialogBinding.bankCodeInput.text?.toString()?.trim().orEmpty()
            if (bankCode.isBlank()) {
                dialogBinding.bankCodeLayout.error = fragment.getString(R.string.accounts_bank_error)
                return@setOnClickListener
            }
            val lastDigits: String = dialogBinding.lastDigitsInput.text?.toString()?.trim().orEmpty()
            if (!AccountsFormValidator.isValidLastDigits(lastDigits)) {
                dialogBinding.lastDigitsLayout.error = fragment.getString(R.string.accounts_digits_error)
                return@setOnClickListener
            }
            val creditLimitMinor: Long? = AccountsFormValidator.parseAmountMinor(
                dialogBinding.creditLimitInput.text?.toString().orEmpty()
            )
            val kind: String = kinds[dialogBinding.kindSpinner.selectedItemPosition].code
            if (!AccountApproval.canApprove(kind, creditLimitMinor)) {
                dialogBinding.creditLimitLayout.error = fragment.getString(R.string.accounts_credit_limit_error)
                return@setOnClickListener
            }
            val rewardBpsText: String = dialogBinding.rewardBpsInput.text?.toString()?.trim().orEmpty()
            val rewardBaseBps: Int? = AccountsFormValidator.parseRewardRateBps(rewardBpsText)
            if (rewardBpsText.isNotBlank() && rewardBaseBps == null) {
                dialogBinding.rewardBpsLayout.error = fragment.getString(R.string.accounts_reward_rate_error)
                return@setOnClickListener
            }
            val statementDay: Int? = if (includeStatementDay) {
                val dayText: String = dialogBinding.statementDayInput.text?.toString()?.trim().orEmpty()
                val day: Int? = AccountsFormValidator.parseStatementDay(dayText)
                if (dayText.isNotBlank() && day == null) {
                    dialogBinding.statementDayLayout.error = fragment.getString(R.string.accounts_statement_day_error)
                    return@setOnClickListener
                }
                day
            } else {
                AccountStatementDay.UNCHANGED
            }
            val usageMarkText: String = dialogBinding.usageMarkInput.text?.toString()?.trim().orEmpty()
            val usageMark: Int? = AccountsFormValidator.parseUsageMark(usageMarkText, blankMeansOff = true)
            if (usageMark == null) {
                dialogBinding.usageMarkLayout.error = fragment.getString(R.string.accounts_usage_mark_error)
                return@setOnClickListener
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
                    statementDay = statementDay,
                    colorHex = selectedLook.hex,
                    utilizationTargetPercent = usageMark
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
        if (targets.size == 1) {
            showMergeConfirmation(fragment, source, targets.first(), onEvent)
            return
        }
        MaterialAlertDialogBuilder(fragment.requireContext())
            .setTitle(R.string.card_merge_choose)
            .setItems(targets.map { card -> card.displayName }.toTypedArray()) { _, index ->
                showMergeConfirmation(fragment, source, targets[index], onEvent)
            }
            .setNegativeButton(R.string.edit_cancel, null)
            .show()
    }

    private fun showMergeConfirmation(
        fragment: Fragment,
        source: AccountEntity,
        target: AccountEntity,
        onEvent: (AccountsEvent) -> Unit
    ): Unit {
        val sheetBinding: SheetMergeCardsBinding = SheetMergeCardsBinding.inflate(fragment.layoutInflater)
        val sourceDigits: String = source.lastDigits.orEmpty().takeLast(4)
        val targetDigits: String = target.lastDigits.orEmpty().takeLast(4)
        sheetBinding.mergeSheetHeader.bind(fragment.getString(R.string.accounts_merge_title))
        sheetBinding.mergeSourceName.text = source.displayName
        sheetBinding.mergeSourceMeta.text = fragment.getString(
            R.string.accounts_meta_format,
            source.bankCode.orEmpty(),
            fragment.getString(R.string.accounts_digits_masked, sourceDigits)
        )
        sheetBinding.mergeTargetName.text = target.displayName
        sheetBinding.mergeTargetMeta.text = fragment.getString(
            R.string.accounts_meta_format,
            target.bankCode.orEmpty(),
            fragment.getString(R.string.accounts_digits_masked, targetDigits)
        ) + " · " + fragment.getString(R.string.accounts_merge_target_helper)
        sheetBinding.mergeWarning.text = fragment.getString(
            R.string.accounts_merge_warning,
            fragment.getString(R.string.accounts_digits_masked, sourceDigits),
            target.displayName
        )
        sheetBinding.mergeConfirmButton.text = fragment.getString(R.string.accounts_merge_button, target.displayName)
        val sheet: BottomSheetDialog = accountSheet(fragment, sheetBinding.root)
        sheetBinding.mergeSheetHeader.setOnCloseClick { sheet.dismiss() }
        sheetBinding.mergeConfirmButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            onEvent(AccountsEvent.MergeCard(source.id, target.id))
            sheet.dismiss()
        }
        sheet.show()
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

    private fun bindCardLookPicker(
        fragment: Fragment,
        container: LinearLayout,
        selected: CardLook,
        onSelected: (CardLook) -> Unit
    ): Unit {
        container.removeAllViews()
        CardLook.entries.forEach { look ->
            val option: ItemAccountCardLookBinding =
                ItemAccountCardLookBinding.inflate(fragment.layoutInflater, container, false)
            option.accountCardLookPreview.setBackgroundResource(cardLookArt(look))
            option.accountCardLookName.text = cardLookLabel(fragment, look)
            option.accountCardLookCard.tag = look
            option.accountCardLookCard.strokeColor = fragment.requireContext().getColor(
                if (look == selected) R.color.c_focus_ring else R.color.c_border_subtle
            )
            option.accountCardLookCard.strokeWidth = fragment.resources.getDimensionPixelSize(
                R.dimen.space_2
            )
            option.accountCardLookCard.contentDescription = fragment.getString(
                if (look == selected) R.string.accounts_card_look_selected else R.string.accounts_card_look_choice,
                cardLookLabel(fragment, look)
            )
            option.accountCardLookCard.isSelected = look == selected
            option.accountCardLookCard.setOnClickListener {
                for (index: Int in 0 until container.childCount) {
                    val child: ItemAccountCardLookBinding =
                        ItemAccountCardLookBinding.bind(container.getChildAt(index))
                    val childLook: CardLook = child.accountCardLookCard.tag as CardLook
                    val isSelected: Boolean = childLook == look
                    child.accountCardLookCard.isSelected = isSelected
                    child.accountCardLookCard.strokeColor = fragment.requireContext().getColor(
                        if (isSelected) R.color.c_focus_ring else R.color.c_border_subtle
                    )
                    child.accountCardLookCard.strokeWidth = fragment.resources.getDimensionPixelSize(
                        R.dimen.space_2
                    )
                    child.accountCardLookCard.contentDescription = fragment.getString(
                        if (isSelected) R.string.accounts_card_look_selected else R.string.accounts_card_look_choice,
                        cardLookLabel(fragment, childLook)
                    )
                }
                onSelected(look)
            }
            val params: LinearLayout.LayoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
            if (container.childCount > 0) {
                params.marginStart = fragment.resources.getDimensionPixelSize(R.dimen.space_4)
            }
            container.addView(option.root, params)
        }
    }

    private fun cardLookLabel(fragment: Fragment, look: CardLook): String {
        val stringRes: Int = when (look) {
            CardLook.INK -> R.string.accounts_card_look_ink
            CardLook.PLUM -> R.string.accounts_card_look_plum
            CardLook.EMBER -> R.string.accounts_card_look_ember
            CardLook.TEAL -> R.string.accounts_card_look_teal
        }
        return fragment.getString(stringRes)
    }

    private fun bindBankSuggestions(fragment: Fragment, input: AutoCompleteTextView): Unit {
        input.threshold = 1
        input.setAdapter(
            ArrayAdapter(
                fragment.requireContext(),
                android.R.layout.simple_dropdown_item_1line,
                BankCodes.codes.sorted()
            )
        )
    }

    private fun cardLookArt(look: CardLook): Int {
        return when (look) {
            CardLook.INK -> R.drawable.art_card_ink
            CardLook.PLUM -> R.drawable.art_card_plum
            CardLook.EMBER -> R.drawable.art_card_ember
            CardLook.TEAL -> R.drawable.art_card_teal
        }
    }

    private data class KindOption(val code: String, val label: String)

}
