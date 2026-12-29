package com.ftracker.mobile.feature.transactions.presentation

import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.content.Context
import android.view.MotionEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.Spinner
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.MoneyInSignals
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.core.ui.components.ListRowModel
import com.ftracker.mobile.databinding.DialogEditTransactionBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.budgets.domain.BudgetableCategories
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow
import com.ftracker.mobile.feature.insights.domain.MoneyKindTags
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.pickers.domain.PickerOption
import com.ftracker.mobile.feature.pickers.presentation.OptionPickerDialog
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.ApprovalPreview
import com.ftracker.mobile.feature.transactions.domain.LedgerCategories
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.ManualTransactionCreate
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.TransactionOccurrenceDate
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

object EditTransactionDialog {
    fun show(
        fragment: Fragment,
        item: TransactionInboxItem,
        accounts: List<AccountEntity>,
        categories: List<LedgerCategory> = emptyList(),
        onDelete: (() -> Unit)? = null,
        onSave: (TransactionCandidateUpdate) -> Unit
    ): Unit {
        val transactionId: String = item.transactionId ?: return
        showEditor(
            fragment = fragment,
            titleResId = if (item.isReviewed) {
                if (item.type == TransactionType.CREDIT) R.string.addedit_edit_received_title
                else R.string.addedit_edit_spend_title
            } else {
                R.string.addedit_edit_title
            },
            positiveResId = if (item.isReviewed) R.string.addedit_save_changes else R.string.addedit_save_approve,
            isCreate = false,
            item = item,
            accounts = accounts,
            categories = categories,
            onDelete = onDelete,
            onValidated = { update ->
                onSave(update.copy(transactionId = transactionId))
            }
        )
    }

    fun showCreate(
        fragment: Fragment,
        accounts: List<AccountEntity>,
        categories: List<LedgerCategory> = emptyList(),
        onSave: (ManualTransactionCreate) -> Unit
    ): Unit {
        showEditor(
            fragment = fragment,
            titleResId = R.string.add_spend_title,
            positiveResId = R.string.add_spend_save,
            isCreate = true,
            item = null,
            accounts = accounts,
            categories = categories,
            onValidated = { update ->
                onSave(
                    ManualTransactionCreate(
                        amountMinor = update.amountMinor,
                        merchantName = update.merchantName,
                        type = update.type,
                        channel = update.channel,
                        instrumentLastDigits = update.instrumentLastDigits,
                        accountId = update.accountId,
                        categoryId = update.categoryId,
                        note = update.note,
                        tags = update.tags
                    )
                )
            }
        )
    }

    private fun showEditor(
        fragment: Fragment,
        titleResId: Int,
        positiveResId: Int,
        isCreate: Boolean,
        item: TransactionInboxItem?,
        accounts: List<AccountEntity>,
        categories: List<LedgerCategory>,
        onDelete: (() -> Unit)? = null,
        onValidated: (TransactionCandidateUpdate) -> Unit
    ): Unit {
        val context: Context = fragment.requireContext()
        val dialogBinding: DialogEditTransactionBinding = DialogEditTransactionBinding.inflate(fragment.layoutInflater)
        val activeAccounts: List<AccountEntity> = accounts.filter { account ->
            account.deletedAtEpochMs == null && !account.isArchived
        }
        val typeLabels: List<String> = listOf(
            context.getString(R.string.type_debit),
            context.getString(R.string.type_credit),
            context.getString(R.string.type_transfer)
        )
        val channelLabels: List<String> = TransactionChannel.entries.map { channel -> channelLabel(context, channel) }
        dialogBinding.typeInput.setAdapter(ArrayAdapter(context, android.R.layout.simple_dropdown_item_1line, typeLabels))
        dialogBinding.channelInput.setAdapter(ArrayAdapter(context, android.R.layout.simple_dropdown_item_1line, channelLabels))
        dialogBinding.typeInput.threshold = 1
        dialogBinding.channelInput.threshold = 1
        val initialTags: List<String> = item?.tags.orEmpty()
        val wasOneOff: Boolean = MoneyKindTags.ONE_OFF in initialTags
        var selectedKind: EditTransactionKind = detectKind(item)
        var selectedOccurredAtEpochMs: Long? = null
        var rememberDigits: Boolean = false
        lateinit var sheet: BottomSheetDialog
        if (item == null || item.sourcePackage.isBlank()) {
            dialogBinding.notificationContentTitle.isVisible = false
            dialogBinding.notificationContentText.isVisible = false
            dialogBinding.bankMessageRow.isVisible = false
        } else {
            dialogBinding.notificationContentText.text = listOf(item.title, item.text)
                .filter { text -> text.isNotBlank() }
                .joinToString("\n")
        }
        if (isCreate) {
            dialogBinding.transferCounterpartyTitle.isVisible = false
            dialogBinding.transferCounterpartySpinner.isVisible = false
        }
        dialogBinding.screenTitle.setText(titleResId)
        dialogBinding.screenSubtitle.text = if (isCreate) {
            context.getString(R.string.addedit_add_subtitle)
        } else if (item?.isReviewed == true) {
            val month: String = Instant.ofEpochMilli(item.occurredAtEpochMs)
                .atZone(SpendPeriod.IST)
                .format(DateTimeFormatter.ofPattern("LLLL", Locale.getDefault()))
            context.getString(R.string.addedit_edit_subtitle_approved, month)
        } else {
            context.getString(R.string.addedit_edit_subtitle_pending)
        }
        dialogBinding.amountInput.setText(
            item?.amountMinor?.let { amount -> BigDecimal(amount).divide(MINOR_UNIT_MULTIPLIER).toPlainString() }.orEmpty()
        )
        dialogBinding.merchantInput.setText(item?.merchantName.orEmpty())
        dialogBinding.typeInput.setText(
            item?.type?.let { type -> formatTypeLabel(context, type) }
                ?: if (isCreate) formatTypeLabel(context, TransactionType.DEBIT) else "",
            false
        )
        dialogBinding.channelInput.setText(
            item?.channel?.let { channel -> channelLabel(context, channel) }
                ?: if (isCreate) channelLabel(context, TransactionChannel.UNKNOWN) else "",
            false
        )
        dialogBinding.instrumentInput.setText(item?.instrumentLastDigits.orEmpty())
        dialogBinding.noteInput.setText(item?.note.orEmpty())
        dialogBinding.tagsInput.setText(item?.tags.orEmpty().joinToString(", "))
        val catalogIds: List<String> = if (categories.isEmpty()) {
            LedgerCategories.IDS
        } else {
            categories.map { category -> category.id }
        }
        val labelsById: Map<String, String> = categories.associate { category -> category.id to category.displayLabel }
        val categoryIds: List<String> = LedgerCategories.spinnerIds(item?.categoryId, catalogIds)
            .filter { id -> !isCreate || BudgetableCategories.isBudgetable(id) || id == "income" || id == "transfer" }
        val categoryLabels: List<String> = listOf(context.getString(R.string.edit_category_uncategorized)) +
            categoryIds.map { id -> labelsById[id] ?: LedgerCategories.label(id) }
        dialogBinding.categorySpinner.adapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            categoryLabels
        )
        val selectedCategoryIndex: Int = item?.categoryId?.let { id ->
            categoryIds.indexOf(id).let { index -> if (index >= 0) index + 1 else 0 }
        } ?: 0
        dialogBinding.categorySpinner.setSelection(selectedCategoryIndex)
        bindCategoryChips(fragment, dialogBinding, categoryIds, labelsById, selectedCategoryIndex)
        val accountLabels: List<String> = listOf(context.getString(R.string.addedit_account_none)) +
            activeAccounts.map { account -> account.displayName }
        val accountAdapter: ArrayAdapter<String> = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            accountLabels
        )
        dialogBinding.accountSpinner.adapter = accountAdapter
        val selectedAccountIndex: Int = activeAccounts.indexOfFirst { account -> account.id == item?.accountId }
            .let { index -> if (index >= 0) index + 1 else 0 }
        dialogBinding.accountSpinner.setSelection(selectedAccountIndex)
        dialogBinding.accountSpinner.isFocusable = false
        val openAccountPicker: () -> Unit = {
            showAccountPicker(
                fragment,
                item,
                activeAccounts,
                selectedAccountIndex = dialogBinding.accountSpinner.selectedItemPosition,
                onUse = { accountId, shouldRemember ->
                    val index: Int = activeAccounts.indexOfFirst { account -> account.id == accountId }
                        .let { found -> if (found >= 0) found + 1 else 0 }
                    dialogBinding.accountSpinner.setSelection(index)
                    rememberDigits = shouldRemember
                    bindRows(
                        context,
                        dialogBinding,
                        item,
                        activeAccounts.getOrNull(index - 1),
                        selectedKind,
                        noteText = dialogBinding.noteInput.text?.toString().orEmpty(),
                        tags = parseTags(dialogBinding.tagsInput.text?.toString().orEmpty())
                    )
                }
            )
        }
        bindAccountPicker(dialogBinding.accountSpinner, openAccountPicker)
        dialogBinding.transferCounterpartySpinner.adapter = accountAdapter
        val selectedCounterpartyIndex: Int = activeAccounts.indexOfFirst { account ->
            account.id == item?.transferCounterpartyAccountId
        }.let { index -> if (index >= 0) index + 1 else 0 }
        dialogBinding.transferCounterpartySpinner.setSelection(selectedCounterpartyIndex)
        val initialAccount: AccountEntity? = activeAccounts.getOrNull(selectedAccountIndex - 1)
        bindRows(
            context,
            dialogBinding,
            item,
            initialAccount,
            selectedKind,
            noteText = item?.note.orEmpty(),
            tags = initialTags
        )
        dialogBinding.moreRow.bind(
            ListRowModel(
                title = context.getString(R.string.addedit_more),
                subtitle = null,
                iconRes = R.drawable.ic_layers,
                trailing = com.ftracker.mobile.core.ui.components.ListRowTrailing.CHEVRON
            )
        )
        dialogBinding.kindRow.setOnClickListener {
            if (item != null) {
                showKindPicker(fragment, item, selectedKind, wasOneOff, dialogBinding) { newKind ->
                    selectedKind = newKind
                    val mapped: TransactionMoneyKind = TransactionMoneyKindMapping.forEdit(
                        newKind,
                        parseTags(dialogBinding.tagsInput.text?.toString().orEmpty()),
                        wasOneOff
                    )
                    dialogBinding.typeInput.setText(formatTypeLabel(context, mapped.type), false)
                    dialogBinding.tagsInput.setText(mapped.tags.joinToString(", "))
                    bindRows(
                        context,
                        dialogBinding,
                        item,
                        activeAccounts.getOrNull(dialogBinding.accountSpinner.selectedItemPosition - 1),
                        selectedKind,
                        dialogBinding.noteInput.text?.toString().orEmpty(),
                        mapped.tags
                    )
                }
            }
        }
        dialogBinding.accountRow.setOnClickListener { openAccountPicker() }
        dialogBinding.dateRow.setOnClickListener {
            val dateItem: TransactionInboxItem = item ?: return@setOnClickListener
            val currentEpochMs: Long = selectedOccurredAtEpochMs ?: dateItem.occurredAtEpochMs
            val currentDate: LocalDate = Instant.ofEpochMilli(currentEpochMs)
                .atZone(SpendPeriod.IST)
                .toLocalDate()
            val nowEpochMs: Long = System.currentTimeMillis()
            val today: LocalDate = Instant.ofEpochMilli(nowEpochMs)
                .atZone(SpendPeriod.IST)
                .toLocalDate()
            val datePicker: DatePickerDialog = DatePickerDialog(
                context,
                { _, year, month, day ->
                    val pickedDate: LocalDate = LocalDate.of(year, month + 1, day)
                    val originalDate: LocalDate = Instant.ofEpochMilli(dateItem.occurredAtEpochMs)
                        .atZone(SpendPeriod.IST)
                        .toLocalDate()
                    val pickedEpochMs: Long = if (pickedDate == originalDate) {
                        dateItem.occurredAtEpochMs
                    } else {
                        TransactionOccurrenceDate.withDate(
                            occurredAtEpochMs = currentEpochMs,
                            selectedDate = pickedDate,
                            isTimeUnknown = dateItem.isTimeUnknown
                        )
                    }
                    if (TransactionOccurrenceDate.isAfterToday(pickedEpochMs, System.currentTimeMillis())) {
                        MaterialAlertDialogBuilder(context)
                            .setMessage(R.string.addedit_date_future_error)
                            .setPositiveButton(R.string.addedit_close, null)
                            .show()
                    } else {
                        selectedOccurredAtEpochMs = pickedEpochMs.takeIf { epochMs ->
                            epochMs != dateItem.occurredAtEpochMs
                        }
                        dialogBinding.dateRow.bind(
                            ListRowModel(
                                context.getString(R.string.addedit_row_date),
                                formatDate(pickedEpochMs, dateItem.isTimeUnknown),
                                R.drawable.ic_v3_calendar,
                                com.ftracker.mobile.core.ui.components.ListRowTrailing.CHEVRON
                            )
                        )
                    }
                },
                currentDate.year,
                currentDate.monthValue - 1,
                currentDate.dayOfMonth
            )
            datePicker.datePicker.maxDate = today.plusDays(1)
                .atStartOfDay(SpendPeriod.IST)
                .toInstant()
                .toEpochMilli() - 1L
            datePicker.show()
        }
        dialogBinding.noteRow.setOnClickListener {
            showTextEditor(
                fragment,
                R.string.addedit_note,
                R.string.addedit_note_hint,
                dialogBinding.noteInput.text?.toString().orEmpty(),
                multiline = true
            ) { value ->
                dialogBinding.noteInput.setText(value)
                bindRows(
                    context,
                    dialogBinding,
                    item,
                    activeAccounts.getOrNull(dialogBinding.accountSpinner.selectedItemPosition - 1),
                    selectedKind,
                    value,
                    parseTags(dialogBinding.tagsInput.text?.toString().orEmpty())
                )
            }
        }
        dialogBinding.tagsRow.setOnClickListener {
            showTextEditor(
                fragment,
                R.string.addedit_tags,
                R.string.addedit_tags_hint,
                dialogBinding.tagsInput.text?.toString().orEmpty(),
                multiline = false
            ) { value ->
                dialogBinding.tagsInput.setText(value)
                bindRows(
                    context,
                    dialogBinding,
                    item,
                    activeAccounts.getOrNull(dialogBinding.accountSpinner.selectedItemPosition - 1),
                    selectedKind,
                    dialogBinding.noteInput.text?.toString().orEmpty(),
                    parseTags(value)
                )
            }
        }
        dialogBinding.merchantPageRow.setOnClickListener {
            val counterpartyId: String? = item?.counterpartyId
            if (counterpartyId != null) {
                sheet.dismiss()
                fragment.findNavController().navigate(
                    R.id.action_global_counterpartyDetail,
                    bundleOf("counterpartyId" to counterpartyId)
                )
            } else {
                val merchantName: String = dialogBinding.merchantInput.text?.toString().orEmpty()
                    .ifBlank { context.getString(R.string.addedit_merchant_empty) }
                MaterialAlertDialogBuilder(context)
                    .setTitle(merchantName)
                    .setMessage(R.string.addedit_row_merchant_hint)
                    .setPositiveButton(R.string.addedit_close, null)
                    .show()
            }
        }
        dialogBinding.merchantPickerButton.setOnClickListener {
            fragment.viewLifecycleOwner.lifecycleScope.launch {
                val app: FtrackerApplication =
                    fragment.activity?.application as? FtrackerApplication ?: return@launch
                val options: List<PickerOption> = app.pickerOptionsRepository.merchants()
                OptionPickerDialog.show(
                    fragment,
                    context.getString(R.string.picker_merchant_title),
                    options,
                    allowCustom = true,
                    initialQuery = dialogBinding.merchantInput.text?.toString().orEmpty()
                ) { option, typed ->
                    dialogBinding.merchantInput.setText(option?.label ?: typed.orEmpty())
                }
            }
        }
        dialogBinding.bankMessageRow.setOnClickListener {
            dialogBinding.notificationContentTitle.isVisible = !dialogBinding.notificationContentText.isVisible
            dialogBinding.notificationContentText.isVisible = !dialogBinding.notificationContentText.isVisible
        }
        dialogBinding.editOverflow.setOnClickListener {
            dialogBinding.extrasGroup.isVisible = !dialogBinding.extrasGroup.isVisible
            if (dialogBinding.extrasGroup.isVisible) {
                dialogBinding.editorScroll.post {
                    dialogBinding.editorScroll.smoothScrollTo(0, dialogBinding.extrasGroup.bottom)
                }
            }
        }
        dialogBinding.moreRow.setOnClickListener { row ->
            HapticFeedbacks.performClick(row)
            dialogBinding.extrasGroup.isVisible = !dialogBinding.extrasGroup.isVisible
        }
        sheet = BottomSheetDialog(
            context,
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        sheet.setContentView(dialogBinding.root)
        dialogBinding.backButton.setOnClickListener { sheet.dismiss() }
        dialogBinding.cancelButton.setOnClickListener { sheet.dismiss() }
        dialogBinding.saveButton.setText(positiveResId)
        if (onDelete != null) {
            dialogBinding.cancelButton.isVisible = false
            dialogBinding.deleteTransactionButton.isVisible = true
            dialogBinding.deleteTransactionButton.setOnClickListener {
                sheet.dismiss()
                onDelete()
            }
        } else {
            dialogBinding.deleteTransactionButton.isVisible = false
            dialogBinding.cancelButton.isVisible = true
            dialogBinding.cancelButton.setText(R.string.addedit_close)
        }
        dialogBinding.saveButton.setOnClickListener { button ->
            val categoryPosition: Int = dialogBinding.categorySpinner.selectedItemPosition
            val categoryId: String? = if (categoryPosition <= 0) null else categoryIds.getOrNull(categoryPosition - 1)
            val accountPosition: Int = dialogBinding.accountSpinner.selectedItemPosition
            val accountId: String? = activeAccounts.getOrNull(accountPosition - 1)?.id
            val counterpartyPosition: Int = dialogBinding.transferCounterpartySpinner.selectedItemPosition
            val counterpartyId: String? = activeAccounts.getOrNull(counterpartyPosition - 1)?.id
            val update: TransactionCandidateUpdate? = validateEdit(
                context = context,
                transactionId = item?.transactionId.orEmpty(),
                amountText = dialogBinding.amountInput.text?.toString().orEmpty(),
                merchantText = dialogBinding.merchantInput.text?.toString().orEmpty(),
                typeText = dialogBinding.typeInput.text?.toString().orEmpty(),
                channelText = dialogBinding.channelInput.text?.toString().orEmpty(),
                instrumentText = dialogBinding.instrumentInput.text?.toString().orEmpty(),
                noteText = dialogBinding.noteInput.text?.toString().orEmpty(),
                tagsText = dialogBinding.tagsInput.text?.toString().orEmpty(),
                categoryId = categoryId,
                accountId = accountId,
                transferCounterpartyAccountId = if (isCreate) null else counterpartyId,
                occurredAtEpochMs = selectedOccurredAtEpochMs,
                dialogBinding = dialogBinding
            )
            if (update != null) {
                HapticFeedbacks.performConfirm(button)
                onValidated(update)
                val savedAccountId: String? = update.accountId
                val account: AccountEntity? = activeAccounts.firstOrNull { row -> row.id == savedAccountId }
                val bankCode: String? = item?.sourceBankCode ?: account?.bankCode
                val digits: String? = item?.instrumentLastDigits
                if (rememberDigits && savedAccountId != null && bankCode != null && !digits.isNullOrBlank()) {
                    val app: FtrackerApplication? = fragment.activity?.application as? FtrackerApplication
                    fragment.viewLifecycleOwner.lifecycleScope.launch {
                        app?.accountRepository?.addIssuerAlias(savedAccountId, bankCode, digits)
                    }
                }
                sheet.dismiss()
            } else {
                dialogBinding.extrasGroup.isVisible = true
            }
        }
        sheet.setOnShowListener {
            val frame: View? = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet)
            if (frame != null) {
                frame.layoutParams = frame.layoutParams.apply { height = ViewGroup.LayoutParams.MATCH_PARENT }
                BottomSheetBehavior.from(frame).apply {
                    skipCollapsed = true
                    state = BottomSheetBehavior.STATE_EXPANDED
                }
            }
        }
        sheet.show()
    }

    private fun bindRows(
        context: Context,
        binding: DialogEditTransactionBinding,
        item: TransactionInboxItem?,
        account: AccountEntity?,
        kind: EditTransactionKind,
        noteText: String,
        tags: List<String>
    ): Unit {
        val amount: String = item?.amountMinor?.let { minor -> MoneyFormats.formatAbsolute(minor, "INR") }.orEmpty()
        val merchant: String = item?.merchantName.orEmpty()
        val kindSummary: String = context.getString(kindLabelRes(kind))
        binding.kindRow.bind(
            ListRowModel(
                context.getString(R.string.addedit_kind_title),
                kindSummary,
                R.drawable.ic_layers,
                com.ftracker.mobile.core.ui.components.ListRowTrailing.CHEVRON
            )
        )
        val accountName: String = account?.let { row ->
            listOfNotNull(row.displayName, row.bankCode, row.lastDigits?.let { digits -> "•••• $digits" })
                .joinToString(", ")
        } ?: item?.accountDisplayName ?: context.getString(R.string.addedit_cash)
        binding.accountSummary.text = accountName
        binding.accountRow.bind(
            ListRowModel(
                context.getString(R.string.addedit_row_account),
                accountName,
                R.drawable.ic_v3_smartphone,
                com.ftracker.mobile.core.ui.components.ListRowTrailing.CHEVRON
            )
        )
        binding.dateRow.bind(
            ListRowModel(
                context.getString(R.string.addedit_row_date),
                item?.let { row -> formatDate(row.occurredAtEpochMs, row.isTimeUnknown) }
                    ?: context.getString(R.string.addedit_unknown),
                R.drawable.ic_v3_calendar,
                com.ftracker.mobile.core.ui.components.ListRowTrailing.CHEVRON
            )
        )
        binding.noteRow.bind(
            ListRowModel(
                context.getString(R.string.addedit_row_note),
                noteText.ifBlank { context.getString(R.string.addedit_row_note_empty) },
                R.drawable.ic_pencil,
                com.ftracker.mobile.core.ui.components.ListRowTrailing.CHEVRON
            )
        )
        binding.tagsRow.bind(
            ListRowModel(
                context.getString(R.string.addedit_tags),
                tags.joinToString(", ").ifBlank { context.getString(R.string.addedit_row_note_empty) },
                R.drawable.ic_tag,
                com.ftracker.mobile.core.ui.components.ListRowTrailing.CHEVRON
            )
        )
        binding.merchantPageRow.bind(
            ListRowModel(
                merchant.ifBlank { context.getString(R.string.addedit_row_merchant) },
                context.getString(R.string.addedit_row_merchant_hint),
                R.drawable.ic_shopping_bag,
                com.ftracker.mobile.core.ui.components.ListRowTrailing.CHEVRON
            )
        )
        binding.bankMessageRow.bind(
            ListRowModel(
                context.getString(R.string.addedit_row_message),
                context.getString(R.string.addedit_row_message_hint),
                R.drawable.ic_v3_message_square,
                    com.ftracker.mobile.core.ui.components.ListRowTrailing.CHEVRON
            )
        )
        binding.bankMessageRow.isVisible = item?.sourcePackage?.isNotBlank() == true
        binding.dateRow.isVisible = item != null
        binding.merchantPageRow.isVisible = item != null
        binding.kindRow.isVisible = item != null
    }

    private fun bindCategoryChips(
        fragment: Fragment,
        binding: DialogEditTransactionBinding,
        categoryIds: List<String>,
        labelsById: Map<String, String>,
        selectedIndex: Int
    ): Unit {
        binding.categoryChipGroup.removeAllViews()
        val shownIds: List<String> = categoryIds.filter { id -> BudgetableCategories.isBudgetable(id) }.take(3)
        val shownLabels: List<String> = shownIds.map { id -> labelsById[id] ?: LedgerCategories.label(id) }
        shownIds.forEachIndexed { index, id ->
            val chip: com.google.android.material.chip.Chip = fragment.layoutInflater.inflate(
                R.layout.view_filter_chip,
                binding.categoryChipGroup,
                false
            ) as com.google.android.material.chip.Chip
            chip.text = shownLabels[index]
            chip.isChecked = id == categoryIds.getOrNull(selectedIndex - 1)
            chip.setOnClickListener {
                val newIndex: Int = categoryIds.indexOf(id) + 1
                binding.categorySpinner.setSelection(newIndex)
                checkCategoryChip(binding, newIndex - 1)
            }
            binding.categoryChipGroup.addView(chip)
        }
        if (categoryIds.count { id -> BudgetableCategories.isBudgetable(id) } > shownIds.size) {
            val moreChip: com.google.android.material.chip.Chip = fragment.layoutInflater.inflate(
                R.layout.view_filter_chip,
                binding.categoryChipGroup,
                false
            ) as com.google.android.material.chip.Chip
            moreChip.text = fragment.getString(R.string.addedit_more)
            moreChip.isCheckable = false
            moreChip.setOnClickListener {
                val options: List<PickerOption> = categoryIds
                    .filter { id -> BudgetableCategories.isBudgetable(id) }
                    .map { id -> PickerOption(id, labelsById[id] ?: LedgerCategories.label(id), null, 0, null) }
                OptionPickerDialog.show(
                    fragment,
                    fragment.getString(R.string.addedit_category),
                    options,
                    allowCustom = false
                ) { option, _ ->
                    val newIndex: Int = categoryIds.indexOf(option?.id)
                    if (newIndex >= 0) {
                        binding.categorySpinner.setSelection(newIndex + 1)
                        checkCategoryChip(binding, shownIds.indexOf(option?.id))
                    }
                }
            }
            binding.categoryChipGroup.addView(moreChip)
        }
        binding.categorySpinner.setSelection(selectedIndex)
    }

    private fun checkCategoryChip(binding: DialogEditTransactionBinding, selectedIndex: Int): Unit {
        for (index: Int in 0 until binding.categoryChipGroup.childCount) {
            val view: View = binding.categoryChipGroup.getChildAt(index)
            if (view is com.google.android.material.chip.Chip) {
                view.isChecked = index == selectedIndex
            }
        }
    }

    private fun showAccountPicker(
        fragment: Fragment,
        item: TransactionInboxItem?,
        accounts: List<AccountEntity>,
        selectedAccountIndex: Int,
        onUse: (String?, Boolean) -> Unit
    ): Unit {
        val context: Context = fragment.requireContext()
        val sheet: BottomSheetDialog = BottomSheetDialog(context, R.style.ThemeOverlay_Ftracker_BottomSheetDialog)
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                resources.getDimensionPixelSize(R.dimen.screen_padding),
                resources.getDimensionPixelSize(R.dimen.space_16),
                resources.getDimensionPixelSize(R.dimen.screen_padding),
                resources.getDimensionPixelSize(R.dimen.space_16)
            )
        }
        val title = TextView(context).apply {
            text = context.getString(R.string.addedit_account_picker_title)
            setTextAppearance(R.style.TextAppearance_Ftracker_Title_M)
        }
        content.addView(title)
        val subtitle = TextView(context).apply {
            text = listOfNotNull(
                item?.merchantName,
                item?.amountMinor?.let { amount -> MoneyFormats.formatAbsolute(amount, "INR") }
            ).joinToString(", ")
            setTextAppearance(R.style.TextAppearance_Ftracker_Body_S)
            setTextColor(context.getColor(R.color.c_text_secondary))
        }
        content.addView(subtitle)
        val options: List<Pair<String?, String>> = listOf(null to context.getString(R.string.addedit_cash)) +
            accounts.map { account ->
                val masked: String = account.lastDigits?.let { digits -> "•••• $digits" }.orEmpty()
                account.id to listOfNotNull(account.displayName, account.bankCode, masked.ifBlank { null }).joinToString(", ")
            }
        var selectedId: String? = accounts.getOrNull(selectedAccountIndex - 1)?.id
        val radioButtons: MutableList<Pair<String?, RadioButton>> = mutableListOf()
        val accountOptions = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        options.forEach { (id, label) ->
            val rowLabel: String = if (id != null && id == item?.accountId) {
                "$label · ${context.getString(R.string.addedit_account_matches)}"
            } else {
                label
            }
            val radio = RadioButton(context).apply {
                text = rowLabel
                minHeight = context.resources.getDimensionPixelSize(R.dimen.size_touch_min)
                isChecked = id == selectedId
                setOnClickListener {
                    selectedId = id
                    radioButtons.forEach { (_, button) -> button.isChecked = button === this }
                }
            }
            radioButtons.add(id to radio)
            accountOptions.addView(radio)
        }
        val accountScroll = NestedScrollView(context).apply {
            addView(accountOptions)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                minOf(
                    options.size * context.resources.getDimensionPixelSize(R.dimen.size_touch_min),
                    context.resources.getDimensionPixelSize(R.dimen.picker_max_height)
                )
            )
        }
        content.addView(accountScroll)
        val remember = com.google.android.material.switchmaterial.SwitchMaterial(context).apply {
            text = context.getString(R.string.addedit_remember_digits)
            minHeight = context.resources.getDimensionPixelSize(R.dimen.size_touch_min)
            isVisible = selectedId != null && !item?.instrumentLastDigits.isNullOrBlank()
            isChecked = isVisible
        }
        content.addView(remember)
        val useButton = com.google.android.material.button.MaterialButton(
            context,
            null,
            com.google.android.material.R.attr.materialButtonStyle
        ).apply {
            minHeight = context.resources.getDimensionPixelSize(R.dimen.comp_button_height_l)
            text = context.getString(R.string.addedit_account_use, selectedLabel(options, selectedId))
            setOnClickListener {
                onUse(selectedId, remember.isChecked)
                sheet.dismiss()
            }
        }
        content.addView(useButton)
        radioButtons.forEach { (id, button) ->
            button.setOnClickListener {
                selectedId = id
                radioButtons.forEach { (_, radio) -> radio.isChecked = radio === button }
                remember.isVisible = id != null && !item?.instrumentLastDigits.isNullOrBlank()
                remember.isChecked = remember.isVisible
                useButton.text = context.getString(R.string.addedit_account_use, selectedLabel(options, id))
            }
        }
        sheet.setContentView(content)
        sheet.setOnShowListener {
            val frame: View? = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet)
            if (frame != null) {
                frame.layoutParams = frame.layoutParams.apply { height = ViewGroup.LayoutParams.MATCH_PARENT }
                BottomSheetBehavior.from(frame).apply {
                    skipCollapsed = true
                    state = BottomSheetBehavior.STATE_EXPANDED
                }
            }
        }
        sheet.show()
    }

    private fun showTextEditor(
        fragment: Fragment,
        titleResId: Int,
        hintResId: Int,
        initialValue: String,
        multiline: Boolean,
        onSave: (String) -> Unit
    ): Unit {
        val input = EditText(fragment.requireContext()).apply {
            hint = fragment.getString(hintResId)
            setText(initialValue)
            minHeight = resources.getDimensionPixelSize(R.dimen.size_touch_min)
            if (multiline) {
                maxLines = 4
            }
        }
        MaterialAlertDialogBuilder(fragment.requireContext())
            .setTitle(titleResId)
            .setView(input)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.edit_save) { _, _ -> onSave(input.text?.toString().orEmpty()) }
            .show()
    }

    private fun showKindPicker(
        fragment: Fragment,
        item: TransactionInboxItem,
        currentKind: EditTransactionKind,
        wasOneOff: Boolean,
        binding: DialogEditTransactionBinding,
        onSave: (EditTransactionKind) -> Unit
    ): Unit {
        val context: Context = fragment.requireContext()
        val kinds: List<EditTransactionKind> = if (item.type == TransactionType.CREDIT) {
            listOf(
                EditTransactionKind.REFUND,
                EditTransactionKind.CASHBACK,
                EditTransactionKind.FRIEND_PAYING_BACK,
                EditTransactionKind.CARD_PAYMENT_RECEIVED,
                EditTransactionKind.MOVED_FROM_OWN,
                EditTransactionKind.INCOME
            )
        } else {
            listOf(
                EditTransactionKind.EVERYDAY,
                EditTransactionKind.ONE_OFF,
                EditTransactionKind.MOVED_OWN,
                EditTransactionKind.INVESTMENT,
                EditTransactionKind.CARD_BILL_PAYMENT
            )
        }
        val sheet: BottomSheetDialog = BottomSheetDialog(context, R.style.ThemeOverlay_Ftracker_BottomSheetDialog)
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                resources.getDimensionPixelSize(R.dimen.screen_padding),
                resources.getDimensionPixelSize(R.dimen.space_16),
                resources.getDimensionPixelSize(R.dimen.screen_padding),
                resources.getDimensionPixelSize(R.dimen.space_16)
            )
        }
        val header = TextView(context).apply {
            text = context.getString(R.string.addedit_kind_title)
            setTextAppearance(R.style.TextAppearance_Ftracker_Title_M)
        }
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        headerRow.addView(
            header,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val close = TextView(context).apply {
            text = context.getString(R.string.addedit_close)
            gravity = android.view.Gravity.CENTER
            minWidth = context.resources.getDimensionPixelSize(R.dimen.size_touch_min)
            minHeight = context.resources.getDimensionPixelSize(R.dimen.size_touch_min)
            setTextAppearance(R.style.TextAppearance_Ftracker_Label_M)
            setOnClickListener { sheet.dismiss() }
        }
        headerRow.addView(close)
        content.addView(headerRow)
        val subtitle = TextView(context).apply {
            text = context.getString(
                R.string.addedit_kind_subtitle,
                item.merchantName ?: context.getString(R.string.addedit_merchant_empty),
                item.amountMinor?.let { amount -> MoneyFormats.formatAbsolute(amount, "INR") }.orEmpty()
            )
            setTextAppearance(R.style.TextAppearance_Ftracker_Body_S)
            setTextColor(context.getColor(R.color.c_text_secondary))
        }
        content.addView(subtitle)
        val rows = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                resources.getDimensionPixelSize(R.dimen.space_12),
                resources.getDimensionPixelSize(R.dimen.space_8),
                resources.getDimensionPixelSize(R.dimen.space_12),
                resources.getDimensionPixelSize(R.dimen.space_8)
            )
            setBackgroundResource(R.drawable.bg_component_sunken_sm)
        }
        var selected: EditTransactionKind = currentKind
        val radios: MutableList<Pair<EditTransactionKind, RadioButton>> = mutableListOf()
        kinds.forEach { kind ->
            val radio = RadioButton(context).apply {
                text = context.getString(kindLabelRes(kind)) + "\n" + context.getString(kindHintRes(kind))
                minHeight = context.resources.getDimensionPixelSize(R.dimen.size_touch_min)
                isChecked = kind == selected
            }
            radios.add(kind to radio)
            rows.addView(radio)
        }
        val kindScroll = NestedScrollView(context).apply {
            addView(rows)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                minOf(
                    kinds.size * context.resources.getDimensionPixelSize(R.dimen.space_64),
                    context.resources.getDimensionPixelSize(R.dimen.picker_max_height)
                )
            )
        }
        content.addView(kindScroll)
        val previewText = TextView(context).apply {
            setPadding(
                resources.getDimensionPixelSize(R.dimen.space_12),
                resources.getDimensionPixelSize(R.dimen.space_12),
                resources.getDimensionPixelSize(R.dimen.space_12),
                resources.getDimensionPixelSize(R.dimen.space_12)
            )
            setTextAppearance(R.style.TextAppearance_Ftracker_Body_M)
            setBackgroundResource(R.drawable.bg_component_sunken_sm)
        }
        content.addView(previewText)
        val saveButton = com.google.android.material.button.MaterialButton(
            context,
            null,
            com.google.android.material.R.attr.materialButtonStyle
        ).apply {
            minHeight = context.resources.getDimensionPixelSize(R.dimen.comp_button_height_l)
            text = context.getString(R.string.addedit_kind_save, context.getString(kindShortLabelRes(selected)))
            setOnClickListener {
                onSave(selected)
                sheet.dismiss()
            }
        }
        content.addView(saveButton)
        radios.forEach { (kind, radio) ->
            radio.setOnClickListener {
                selected = kind
                radios.forEach { (rowKind, button) -> button.isChecked = rowKind == selected }
                updateKindPreview(fragment, item, kind, wasOneOff, previewText)
                saveButton.text = context.getString(R.string.addedit_kind_save, context.getString(kindShortLabelRes(kind)))
            }
        }
        updateKindPreview(fragment, item, selected, wasOneOff, previewText)
        sheet.setContentView(content)
        sheet.setOnShowListener {
            val frame: View? = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet)
            if (frame != null) {
                frame.layoutParams = frame.layoutParams.apply { height = ViewGroup.LayoutParams.MATCH_PARENT }
                BottomSheetBehavior.from(frame).apply {
                    skipCollapsed = true
                    state = BottomSheetBehavior.STATE_EXPANDED
                }
            }
        }
        sheet.show()
    }

    private fun updateKindPreview(
        fragment: Fragment,
        item: TransactionInboxItem,
        kind: EditTransactionKind,
        wasOneOff: Boolean,
        target: TextView
    ): Unit {
        val app: FtrackerApplication? = fragment.activity?.application as? FtrackerApplication
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val transactionId: String = item.transactionId ?: return@launch
            val hostApp: FtrackerApplication = app ?: return@launch
            val rows: List<TransactionEntity> = hostApp.accountRepository.observeActiveTransactions().first()
            val existing: TransactionEntity = rows.firstOrNull { row -> row.id == transactionId } ?: return@launch
            val mapping: TransactionMoneyKind = TransactionMoneyKindMapping.forEdit(kind, item.tags, wasOneOff)
            val candidate: TransactionEntity = existing.copy(
                type = mapping.type.name,
                tagsJson = TransactionTags.encode(mapping.tags)
            )
            val budgets: List<CategoryBudgetRow> = hostApp.categoryBudgetStore.listBudgets()
            val preview: ApprovalPreview = ApprovalPreview.calculate(
                transactions = rows,
                candidate = candidate,
                categoryId = item.categoryId,
                categoryBudgets = budgets,
                nowEpochMs = System.currentTimeMillis()
            )
            val month: String = preview.month.month.getDisplayName(
                java.time.format.TextStyle.FULL,
                Locale.getDefault()
            )
            target.text = fragment.getString(
                R.string.addedit_kind_month_stays,
                month,
                MoneyFormats.formatAbsolute(preview.monthSpendAfterMinor, "INR")
            )
        }
    }

    private fun validateEdit(
        context: Context,
        transactionId: String,
        amountText: String,
        merchantText: String,
        typeText: String,
        channelText: String,
        instrumentText: String,
        noteText: String,
        tagsText: String,
        categoryId: String?,
        accountId: String?,
        transferCounterpartyAccountId: String?,
        occurredAtEpochMs: Long?,
        dialogBinding: DialogEditTransactionBinding
    ): TransactionCandidateUpdate? {
        dialogBinding.amountInput.error = null
        dialogBinding.typeInput.error = null
        dialogBinding.channelInput.error = null
        dialogBinding.instrumentInput.error = null
        dialogBinding.noteInput.error = null
        val amountMinor: Long? = parseAmountMinor(amountText)
        if (amountMinor == null) {
            dialogBinding.amountInput.error = context.getString(R.string.edit_amount_error)
            return null
        }
        val type: TransactionType? = parseTransactionType(typeText)
        if (type == null) {
            dialogBinding.typeInput.error = context.getString(R.string.edit_type_error)
            return null
        }
        val channel: TransactionChannel? = parseChannel(context, channelText)
        if (channel == null) {
            dialogBinding.channelInput.error = context.getString(R.string.edit_channel_error)
            return null
        }
        val instrumentDigits: String? = instrumentText.trim().ifBlank { null }
        if (instrumentDigits != null && !INSTRUMENT_DIGITS.matches(instrumentDigits)) {
            dialogBinding.instrumentInput.error = context.getString(R.string.edit_instrument_error)
            return null
        }
        val note: String? = noteText.trim().ifBlank { null }
        if (note != null && note.length > TransactionTags.MAX_NOTE_LENGTH) {
            dialogBinding.noteInput.error = context.getString(R.string.addedit_note_too_long)
            return null
        }
        val rawTags: List<String> = tagsText.split(',').map { tag -> tag.trim() }.filter { tag -> tag.isNotEmpty() }
        if (rawTags.size > TransactionTags.MAX_TAGS || rawTags.any { tag -> tag.length > TransactionTags.MAX_TAG_LENGTH }) {
            dialogBinding.tagsInput.error = context.getString(R.string.addedit_tags_invalid)
            return null
        }
        return TransactionCandidateUpdate(
            transactionId = transactionId,
            amountMinor = amountMinor,
            merchantName = merchantText.trim().ifBlank { null },
            type = type,
            channel = channel,
            instrumentLastDigits = instrumentDigits,
            accountId = accountId,
            transferCounterpartyAccountId = transferCounterpartyAccountId,
            note = note,
            tags = TransactionTags.normalize(rawTags),
            categoryId = categoryId,
            occurredAtEpochMs = occurredAtEpochMs
        )
    }

    private fun formatDate(epochMs: Long, isTimeUnknown: Boolean): String {
        val formatter: DateTimeFormatter = if (isTimeUnknown) {
            DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())
        } else {
            DateTimeFormatter.ofPattern("EEEE d MMMM, h:mm a", Locale.getDefault())
        }
        return Instant.ofEpochMilli(epochMs).atZone(SpendPeriod.IST).format(formatter)
    }

    private fun kindLabelRes(kind: EditTransactionKind): Int {
        return when (kind) {
            EditTransactionKind.EVERYDAY -> R.string.addedit_kind_everyday
            EditTransactionKind.ONE_OFF -> R.string.addedit_kind_one_off
            EditTransactionKind.MOVED_OWN -> R.string.addedit_kind_moved
            EditTransactionKind.INVESTMENT -> R.string.addedit_kind_investment
            EditTransactionKind.CARD_BILL_PAYMENT -> R.string.addedit_kind_bill_payment
            EditTransactionKind.REFUND -> R.string.addedit_kind_refund
            EditTransactionKind.CASHBACK -> R.string.addedit_kind_cashback
            EditTransactionKind.FRIEND_PAYING_BACK -> R.string.addedit_kind_friend
            EditTransactionKind.CARD_PAYMENT_RECEIVED -> R.string.addedit_kind_card_received
            EditTransactionKind.MOVED_FROM_OWN -> R.string.addedit_kind_moved_from
            EditTransactionKind.INCOME -> R.string.addedit_kind_income
        }
    }

    private fun kindHintRes(kind: EditTransactionKind): Int {
        return when (kind) {
            EditTransactionKind.EVERYDAY -> R.string.addedit_kind_everyday_hint
            EditTransactionKind.ONE_OFF -> R.string.addedit_kind_one_off_hint
            EditTransactionKind.MOVED_OWN -> R.string.addedit_kind_moved_hint
            EditTransactionKind.INVESTMENT -> R.string.addedit_kind_investment_hint
            EditTransactionKind.CARD_BILL_PAYMENT -> R.string.addedit_kind_bill_payment_hint
            EditTransactionKind.REFUND -> R.string.addedit_kind_refund_hint
            EditTransactionKind.CASHBACK -> R.string.addedit_kind_cashback_hint
            EditTransactionKind.FRIEND_PAYING_BACK -> R.string.addedit_kind_friend_hint
            EditTransactionKind.CARD_PAYMENT_RECEIVED -> R.string.addedit_kind_card_received_hint
            EditTransactionKind.MOVED_FROM_OWN -> R.string.addedit_kind_moved_from_hint
            EditTransactionKind.INCOME -> R.string.addedit_kind_income_hint
        }
    }

    private fun kindShortLabelRes(kind: EditTransactionKind): Int {
        return when (kind) {
            EditTransactionKind.EVERYDAY -> R.string.addedit_kind_everyday_short
            EditTransactionKind.ONE_OFF -> R.string.addedit_kind_one_off_short
            EditTransactionKind.MOVED_OWN -> R.string.addedit_kind_transfer_short
            EditTransactionKind.INVESTMENT -> R.string.addedit_kind_investment_short
            EditTransactionKind.CARD_BILL_PAYMENT -> R.string.addedit_kind_bill_short
            EditTransactionKind.REFUND -> R.string.addedit_kind_refund_short
            EditTransactionKind.CASHBACK -> R.string.addedit_kind_cashback_short
            EditTransactionKind.FRIEND_PAYING_BACK -> R.string.addedit_kind_friend_short
            EditTransactionKind.CARD_PAYMENT_RECEIVED -> R.string.addedit_kind_card_received_short
            EditTransactionKind.MOVED_FROM_OWN -> R.string.addedit_kind_move_in_short
            EditTransactionKind.INCOME -> R.string.addedit_kind_income_short
        }
    }

    private fun detectKind(item: TransactionInboxItem?): EditTransactionKind {
        if (item == null) {
            return EditTransactionKind.EVERYDAY
        }
        val tags: Set<String> = item.tags.toSet()
        return when {
            item.type == TransactionType.TRANSFER -> EditTransactionKind.MOVED_OWN
            MoneyInSignals.TAG_REFUND in tags -> EditTransactionKind.REFUND
            MoneyInSignals.TAG_CASHBACK in tags -> EditTransactionKind.CASHBACK
            MoneyInSignals.TAG_REPAYMENT in tags || MoneyInSignals.TAG_BILL_PAYMENT in tags ->
                if (item.type == TransactionType.CREDIT) {
                    EditTransactionKind.CARD_PAYMENT_RECEIVED
                } else {
                    EditTransactionKind.CARD_BILL_PAYMENT
                }
            MoneyKindTags.SPLIT_PAYBACK in tags -> EditTransactionKind.FRIEND_PAYING_BACK
            MoneyKindTags.OWN_TRANSFER in tags ->
                if (item.type == TransactionType.CREDIT) EditTransactionKind.MOVED_FROM_OWN
                else EditTransactionKind.MOVED_OWN
            MoneyKindTags.INVESTMENT in tags -> EditTransactionKind.INVESTMENT
            MoneyKindTags.ONE_OFF in tags -> EditTransactionKind.ONE_OFF
            item.type == TransactionType.CREDIT -> EditTransactionKind.INCOME
            else -> EditTransactionKind.EVERYDAY
        }
    }

    private fun channelLabel(context: Context, channel: TransactionChannel): String {
        return context.getString(
            when (channel) {
                TransactionChannel.UPI -> R.string.inbox_channel_upi
                TransactionChannel.IMPS -> R.string.inbox_channel_imps
                TransactionChannel.NEFT -> R.string.inbox_channel_neft
                TransactionChannel.RTGS -> R.string.inbox_channel_rtgs
                TransactionChannel.ATM -> R.string.inbox_channel_atm
                TransactionChannel.POS -> R.string.edit_channel_pos
                TransactionChannel.CARD -> R.string.inbox_channel_card
                TransactionChannel.ONLINE -> R.string.inbox_channel_online
                TransactionChannel.WALLET -> R.string.edit_channel_wallet
                TransactionChannel.UNKNOWN -> R.string.addedit_channel_unknown
            }
        )
    }

    private fun parseChannel(context: Context, value: String): TransactionChannel? {
        val trimmed: String = value.trim()
        TransactionChannel.entries.firstOrNull { channel -> channel.name.equals(trimmed, ignoreCase = true) }
            ?.let { channel -> return channel }
        return TransactionChannel.entries.firstOrNull { channel ->
            channelLabel(context, channel).equals(trimmed, ignoreCase = true)
        }
    }

    private fun parseTransactionType(value: String): TransactionType? {
        return when (value.trim().uppercase(Locale.ROOT)) {
            "DEBIT", "EXPENSE" -> TransactionType.DEBIT
            "CREDIT", "INCOME" -> TransactionType.CREDIT
            "TRANSFER" -> TransactionType.TRANSFER
            else -> null
        }
    }

    private fun formatTypeLabel(context: Context, type: TransactionType): String {
        return context.getString(
            when (type) {
                TransactionType.DEBIT -> R.string.type_debit
                TransactionType.CREDIT -> R.string.type_credit
                TransactionType.TRANSFER -> R.string.type_transfer
            }
        )
    }

    private fun parseAmountMinor(value: String): Long? {
        val parsed: BigDecimal = value.trim().toBigDecimalOrNull() ?: return null
        if (parsed <= BigDecimal.ZERO || parsed.scale() > 2) {
            return null
        }
        return runCatching {
            parsed.multiply(MINOR_UNIT_MULTIPLIER).setScale(0, RoundingMode.UNNECESSARY).longValueExact()
        }.getOrNull()
    }

    private fun parseTags(value: String): List<String> = TransactionTags.normalize(
        value.split(',').map { tag -> tag.trim() }
    )

    private fun selectedLabel(options: List<Pair<String?, String>>, selectedId: String?): String =
        options.firstOrNull { (id, _) -> id == selectedId }?.second.orEmpty()

    @SuppressLint("ClickableViewAccessibility")
    internal fun bindAccountPicker(spinner: Spinner, openPicker: () -> Unit): Unit {
        spinner.setOnTouchListener { view: View, event: MotionEvent ->
            if (event.action == MotionEvent.ACTION_UP) {
                view.playSoundEffect(SoundEffectConstants.CLICK)
                openPicker()
            }
            true
        }
    }

    private const val MINOR_UNIT_MULTIPLIER_STRING: String = "100"
    private val MINOR_UNIT_MULTIPLIER: BigDecimal = BigDecimal(MINOR_UNIT_MULTIPLIER_STRING)
    private val INSTRUMENT_DIGITS: Regex = Regex("^[0-9]{3,6}$")
}
