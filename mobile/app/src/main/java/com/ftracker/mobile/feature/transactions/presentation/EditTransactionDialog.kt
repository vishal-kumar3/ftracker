package com.ftracker.mobile.feature.transactions.presentation

import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.TextAppearanceSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.Spinner
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.MoneyInSignals
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.components.ListRowModel
import com.ftracker.mobile.core.ui.components.ListRowTrailing
import com.ftracker.mobile.databinding.DialogEditTransactionBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.ftracker.mobile.feature.budgets.domain.BudgetableCategories
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow
import com.ftracker.mobile.feature.insights.domain.MoneyKindTags
import com.ftracker.mobile.feature.insights.domain.SpendBridge
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.insights.domain.SpendScope
import com.ftracker.mobile.feature.pickers.domain.PickerOption
import com.ftracker.mobile.feature.pickers.presentation.OptionPickerDialog
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.ApprovalPreview
import com.ftracker.mobile.feature.transactions.domain.BankMessage
import com.ftracker.mobile.feature.transactions.domain.LedgerCategories
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.ManualTransactionCreate
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.TransactionOccurrenceDate
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import com.ftracker.mobile.feature.transactions.domain.categoryStreak
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDragHandleView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

object EditTransactionDialog {
    fun show(
        fragment: Fragment,
        item: TransactionInboxItem,
        accounts: List<AccountEntity>,
        categories: List<LedgerCategory> = emptyList(),
        onDelete: (() -> Unit)? = null,
        startKind: EditTransactionKind? = null,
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
            startKind = startKind,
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
        startKind: EditTransactionKind? = null,
        onValidated: (TransactionCandidateUpdate) -> Unit
    ): Unit {
        val context: Context = fragment.requireContext()
        val dialogBinding: DialogEditTransactionBinding = DialogEditTransactionBinding.inflate(fragment.layoutInflater)
        val activeAccounts: MutableList<AccountEntity> = accounts.filter { account ->
            account.deletedAtEpochMs == null && !account.isArchived
        }.toMutableList()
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
        val wasOneOff: Boolean = MoneyKindTags.ONE_OFF in item?.tags.orEmpty()
        val isProposal: Boolean = item != null && OwnTransfers.isProposal(item)
        val initialKind: EditTransactionKind = startKind ?: detectKind(item)
        // A proposed transfer, or a sheet opened for a chosen kind, starts from that kind's type and tags.
        val initialMapping: TransactionMoneyKind? = if (item != null && (startKind != null || isProposal)) {
            TransactionMoneyKindMapping.forEdit(initialKind, item.tags, MoneyKindTags.ONE_OFF in item.tags)
        } else {
            null
        }
        val initialTags: List<String> = initialMapping?.tags ?: item?.tags.orEmpty()
        var selectedKind: EditTransactionKind = initialKind
        var selectedOccurredAtEpochMs: Long? = null
        var rememberDigits: Boolean = false
        lateinit var sheet: BottomSheetDialog
        var merchantPageId: String? = item?.counterpartyId
        // Home, Spends and card detail pass ledger rows without the alert, so it is loaded below.
        var shownItem: TransactionInboxItem? = if (item?.sourcePackage == MANUAL_SOURCE_PACKAGE) {
            item.copy(sourcePackage = "")
        } else {
            item
        }
        val bindMessage: (String, String) -> Unit = { title, message ->
            dialogBinding.notificationContentText.text = listOf(title, message)
                .filter { text -> text.isNotBlank() }
                .joinToString("\n")
        }
        shownItem?.takeIf { row -> row.sourcePackage.isNotBlank() }?.let { row -> bindMessage(row.title, row.text) }
        if (isCreate) {
            dialogBinding.transferCounterpartyTitle.isVisible = false
            dialogBinding.transferCounterpartySpinner.isVisible = false
        }
        dialogBinding.screenTitle.setText(titleResId)
        if (item?.isReviewed == true) {
            dialogBinding.backButton.setImageResource(R.drawable.ic_v3_back)
        }
        dialogBinding.amountInput.setText(
            AddEditFormats.groupAmount(
                item?.amountMinor?.let { amount -> BigDecimal(amount).divide(MINOR_UNIT_MULTIPLIER).toPlainString() }.orEmpty()
            )
        )
        dialogBinding.amountInput.doAfterTextChanged { editable ->
            val current: String = editable?.toString().orEmpty()
            val grouped: String = AddEditFormats.groupAmount(current)
            if (editable != null && grouped != current) {
                val cursor: Int = dialogBinding.amountInput.selectionStart.coerceAtLeast(0)
                val charsBefore: Int = current.take(cursor).count { char -> char != ',' }
                editable.replace(0, editable.length, grouped)
                dialogBinding.amountInput.setSelection(AddEditFormats.cursorAfter(editable.toString(), charsBefore))
            }
        }
        wrapLongText(dialogBinding.merchantInput)
        dialogBinding.merchantInput.setText(item?.merchantName.orEmpty())
        dialogBinding.typeInput.setText(
            (initialMapping?.type ?: item?.type)?.let { type -> formatTypeLabel(context, type) }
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
        // Internal tags stay out of the field and are saved back with whatever the user typed.
        var internalTags: List<String> = initialTags.filter(TransactionTags::isInternal)
        dialogBinding.tagsInput.setText(initialTags.filterNot(TransactionTags::isInternal).joinToString(", "))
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
        bindCategoryChips(
            fragment,
            dialogBinding,
            categoryIds,
            categories.ifEmpty { LedgerCategories.IDS.map { id -> fallbackCategory(id) } }
        )
        val accountLabels: MutableList<String> = (listOf(context.getString(R.string.addedit_account_none)) +
            activeAccounts.map { account -> account.displayName }).toMutableList()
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
        val refresh: () -> Unit = {
            bindRows(
                context,
                dialogBinding,
                shownItem,
                activeAccounts.getOrNull(dialogBinding.accountSpinner.selectedItemPosition - 1),
                selectedKind,
                selectedOccurredAtEpochMs ?: item?.occurredAtEpochMs,
                merchantPageId
            )
        }
        lateinit var openAccountPicker: () -> Unit
        val addAccount: () -> Unit = {
            addAccountFromSheet(fragment) { account ->
                activeAccounts.add(account)
                accountAdapter.add(account.displayName)
                dialogBinding.accountSpinner.setSelection(activeAccounts.size)
                refresh()
                openAccountPicker()
            }
        }
        openAccountPicker = {
            showAccountPicker(
                fragment,
                shownItem,
                activeAccounts,
                selectedAccountIndex = dialogBinding.accountSpinner.selectedItemPosition,
                onAddNew = addAccount,
                onUse = { accountId, shouldRemember ->
                    val index: Int = activeAccounts.indexOfFirst { account -> account.id == accountId }
                        .let { found -> if (found >= 0) found + 1 else 0 }
                    dialogBinding.accountSpinner.setSelection(index)
                    rememberDigits = shouldRemember
                    refresh()
                }
            )
        }
        bindAccountPicker(dialogBinding.accountSpinner, openAccountPicker)
        dialogBinding.transferCounterpartySpinner.adapter = accountAdapter
        val selectedCounterpartyIndex: Int = activeAccounts.indexOfFirst { account ->
            account.id == item?.transferCounterpartyAccountId
        }.let { index -> if (index >= 0) index + 1 else 0 }
        dialogBinding.transferCounterpartySpinner.setSelection(selectedCounterpartyIndex)
        listOf(
            dialogBinding.kindRow,
            dialogBinding.accountRow,
            dialogBinding.dateRow,
            dialogBinding.noteRow,
            dialogBinding.tagsRow,
            dialogBinding.merchantPageRow,
            dialogBinding.bankMessageRow
        ).forEach { row -> row.findViewById<View>(R.id.listRowTile).background = null }
        refresh()
        dialogBinding.screenSubtitle.text = subtitle(context, item, selectedKind)
        dialogBinding.amountPrefix.setText(
            if (item?.type == TransactionType.CREDIT) R.string.addedit_rupee_prefix_in
            else R.string.addedit_rupee_prefix
        )
        dialogBinding.amountEditButton.setOnClickListener {
            dialogBinding.amountInput.requestFocus()
            dialogBinding.amountInput.setSelection(dialogBinding.amountInput.text?.length ?: 0)
            context.getSystemService(InputMethodManager::class.java)
                .showSoftInput(dialogBinding.amountInput, InputMethodManager.SHOW_IMPLICIT)
        }
        if (item != null && item.isReviewed) {
            fragment.viewLifecycleOwner.lifecycleScope.launch {
                val app: FtrackerApplication =
                    fragment.activity?.application as? FtrackerApplication ?: return@launch
                merchantPageId = merchantPageId
                    ?: item.transactionId?.let { id -> app.transactionInboxRepository.counterpartyIdForTransaction(id) }
                refresh()
            }
        }
        if (item != null && item.sourcePackage.isBlank()) {
            fragment.viewLifecycleOwner.lifecycleScope.launch {
                val app: FtrackerApplication =
                    fragment.activity?.application as? FtrackerApplication ?: return@launch
                val message: BankMessage =
                    app.transactionInboxRepository.bankMessage(item.alertId) ?: return@launch
                shownItem = item.copy(sourcePackage = message.sourcePackage, title = message.title, text = message.text)
                bindMessage(message.title, message.text)
                refresh()
            }
        }
        if (item != null && !item.isReviewed) {
            showStreakReason(fragment, dialogBinding, item, categories)
        }
        dialogBinding.kindRow.setOnClickListener {
            if (item != null) {
                showKindPicker(fragment, item, selectedKind, wasOneOff, dialogBinding) { newKind ->
                    selectedKind = newKind
                    val mapped: TransactionMoneyKind = TransactionMoneyKindMapping.forEdit(
                        newKind,
                        internalTags + parseTags(dialogBinding.tagsInput.text?.toString().orEmpty()),
                        wasOneOff
                    )
                    internalTags = mapped.tags.filter(TransactionTags::isInternal)
                    dialogBinding.typeInput.setText(formatTypeLabel(context, mapped.type), false)
                    dialogBinding.tagsInput.setText(mapped.tags.filterNot(TransactionTags::isInternal).joinToString(", "))
                    dialogBinding.screenSubtitle.text = subtitle(context, item, newKind)
                    refresh()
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
                        refresh()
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
        val noteField: TextField = TextField(R.string.addedit_note_hint, dialogBinding.noteInput, multiline = true)
        val tagsField: TextField = TextField(R.string.addedit_tags_hint, dialogBinding.tagsInput, multiline = false)
        dialogBinding.noteRow.setOnClickListener {
            val separate: Boolean = dialogBinding.tagsRow.isVisible
            showTextEditor(
                fragment,
                if (separate) R.string.addedit_note else R.string.addedit_row_note,
                if (separate) listOf(noteField) else listOf(noteField, tagsField),
                onSaved = refresh
            )
        }
        dialogBinding.tagsRow.setOnClickListener {
            showTextEditor(fragment, R.string.addedit_tags, listOf(tagsField), onSaved = refresh)
        }
        dialogBinding.merchantPageRow.setOnClickListener {
            val counterpartyId: String = merchantPageId ?: return@setOnClickListener
            sheet.dismiss()
            fragment.findNavController().navigate(
                R.id.action_global_counterpartyDetail,
                bundleOf("counterpartyId" to counterpartyId)
            )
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
        val messageChevron: View = dialogBinding.bankMessageRow.findViewById(R.id.listRowChevron)
        messageChevron.rotation = CHEVRON_DOWN
        dialogBinding.bankMessageRow.setOnClickListener {
            val expand: Boolean = !dialogBinding.notificationContentText.isVisible
            dialogBinding.notificationContentText.isVisible = expand
            messageChevron.rotation = if (expand) -CHEVRON_DOWN else CHEVRON_DOWN
        }
        dialogBinding.editOverflow.setOnClickListener {
            dialogBinding.extrasGroup.isVisible = !dialogBinding.extrasGroup.isVisible
            if (dialogBinding.extrasGroup.isVisible) {
                dialogBinding.editorScroll.post {
                    dialogBinding.editorScroll.smoothScrollTo(0, dialogBinding.extrasGroup.bottom)
                }
            }
        }
        sheet = BottomSheetDialog(
            context,
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        sheet.setContentView(dialogBinding.root)
        dialogBinding.backButton.setOnClickListener { sheet.dismiss() }
        dialogBinding.saveButton.setText(positiveResId)
        if (onDelete != null) {
            dialogBinding.deleteTransactionButton.isVisible = true
            dialogBinding.deleteTransactionButton.setOnClickListener {
                sheet.dismiss()
                onDelete()
            }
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
                internalTags = internalTags,
                categoryId = categoryId,
                accountId = accountId,
                transferCounterpartyAccountId = if (isCreate || !isTransferKind(selectedKind)) null else counterpartyId,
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

    private fun subtitle(context: Context, item: TransactionInboxItem?, kind: EditTransactionKind): String {
        if (item == null) {
            return context.getString(R.string.addedit_add_subtitle)
        }
        if (!item.isReviewed) {
            return context.getString(R.string.addedit_edit_subtitle_pending)
        }
        val month: String = Instant.ofEpochMilli(item.occurredAtEpochMs)
            .atZone(SpendPeriod.IST)
            .format(DateTimeFormatter.ofPattern("LLLL", Locale.getDefault()))
        val resId: Int = when (AddEditFormats.monthEffect(kind)) {
            MonthEffect.COUNTED -> R.string.addedit_edit_subtitle_approved
            MonthEffect.LOWERS -> R.string.addedit_edit_subtitle_lowers
            MonthEffect.NOT_COUNTED -> R.string.addedit_edit_subtitle_not_counted
        }
        return context.getString(resId, month)
    }

    private fun bindRows(
        context: Context,
        binding: DialogEditTransactionBinding,
        item: TransactionInboxItem?,
        account: AccountEntity?,
        kind: EditTransactionKind,
        occurredAtEpochMs: Long?,
        merchantPageId: String?
    ): Unit {
        val note: String = binding.noteInput.text?.toString().orEmpty().trim()
        val tags: String = parseTags(binding.tagsInput.text?.toString().orEmpty())
            .filterNot(TransactionTags::isInternal)
            .joinToString(", ")
        val none: String = context.getString(R.string.addedit_row_note_empty)
        val accountName: String = account?.displayName ?: context.getString(R.string.addedit_cash)
        val accountDetail: String = account?.let { row ->
            val name: String = row.displayName.filterNot(Char::isWhitespace)
            // Default names like "Account ••••1234" already carry the digits.
            listOf(row.displayName, maskedAccount(row).takeUnless { name.contains(it.filterNot(Char::isWhitespace)) }.orEmpty())
                .filter { part -> part.isNotBlank() }
                .joinToString(", ")
        } ?: accountName
        bindCard(context, binding, item, account, kind, occurredAtEpochMs)
        binding.kindRow.bind(
            ListRowModel(
                context.getString(R.string.addedit_kind_title),
                context.getString(kindLabelRes(kind)),
                R.drawable.ic_addedit_hand_coins,
                ListRowTrailing.CHEVRON
            )
        )
        binding.accountRow.bind(
            ListRowModel(
                context.getString(R.string.addedit_row_account_title),
                accountDetail,
                accountIconRes(account),
                ListRowTrailing.CHEVRON
            )
        )
        binding.dateRow.bind(
            ListRowModel(
                context.getString(R.string.addedit_row_date),
                occurredAtEpochMs?.let { epochMs -> formatDate(epochMs, item?.isTimeUnknown == true) }
                    ?: context.getString(R.string.addedit_unknown),
                R.drawable.ic_v3_calendar,
                ListRowTrailing.CHEVRON
            )
        )
        val separateTags: Boolean = item?.isReviewed == true && kindType(kind) == TransactionType.DEBIT
        val noteAndTags: String = listOf(note, tags).filter { part -> part.isNotBlank() }.joinToString(" · ")
        binding.noteRow.bind(
            ListRowModel(
                context.getString(if (separateTags) R.string.addedit_note else R.string.addedit_row_note),
                (if (separateTags) note else noteAndTags).ifBlank { none },
                R.drawable.ic_pencil,
                ListRowTrailing.CHEVRON
            )
        )
        binding.tagsRow.bind(
            ListRowModel(
                context.getString(R.string.addedit_tags),
                tags.ifBlank { none },
                R.drawable.ic_tag,
                ListRowTrailing.CHEVRON
            )
        )
        binding.tagsRow.isVisible = separateTags
        binding.merchantPageRow.bind(
            ListRowModel(
                item?.merchantName?.takeIf { name -> name.isNotBlank() }
                    ?: context.getString(R.string.addedit_row_merchant),
                context.getString(R.string.addedit_merchant_subtitle),
                R.drawable.ic_addedit_store,
                ListRowTrailing.CHEVRON
            )
        )
        binding.merchantPageRow.isVisible = item?.isReviewed == true && merchantPageId != null
        binding.bankMessageRow.bind(
            ListRowModel(
                context.getString(R.string.addedit_row_message),
                context.getString(R.string.addedit_row_message_hint),
                R.drawable.ic_v3_message_square,
                ListRowTrailing.CHEVRON
            )
        )
        binding.bankMessageRow.isVisible = item?.sourcePackage?.isNotBlank() == true
        binding.dateRow.isVisible = item != null
        binding.kindRow.isVisible = item != null
    }

    private fun bindCard(
        context: Context,
        binding: DialogEditTransactionBinding,
        item: TransactionInboxItem?,
        account: AccountEntity?,
        kind: EditTransactionKind,
        occurredAtEpochMs: Long?
    ): Unit {
        binding.accountSummary.text = account?.displayName ?: context.getString(R.string.addedit_cash)
        if (account?.kind == CARD_KIND) {
            binding.accountArt.imageTintList = null
            binding.accountArt.scaleType = ImageView.ScaleType.CENTER_CROP
            binding.accountArt.setImageResource(cardArtRes(account))
        } else {
            binding.accountArt.imageTintList = ColorStateList.valueOf(context.getColor(R.color.card_on_ink))
            binding.accountArt.scaleType = ImageView.ScaleType.CENTER_INSIDE
            binding.accountArt.setImageResource(accountIconRes(account))
        }
        if (occurredAtEpochMs == null) {
            binding.accountMeta.isVisible = false
            return
        }
        val zoned: ZonedDateTime = Instant.ofEpochMilli(occurredAtEpochMs).atZone(SpendPeriod.IST)
        val day: String = if (zoned.toLocalDate() == LocalDate.now(SpendPeriod.IST)) {
            context.getString(R.string.addedit_meta_today)
        } else {
            zoned.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
        }
        val whenLabel: String = if (item?.isTimeUnknown == true) {
            day
        } else {
            context.getString(R.string.addedit_date_value, day, formatTime(zoned))
        }
        val isCard: Boolean = account?.kind == CARD_KIND
        val how: Int = when (kindType(kind)) {
            TransactionType.TRANSFER -> R.string.addedit_meta_moved
            TransactionType.CREDIT -> when {
                isCard -> R.string.addedit_meta_back_card
                account == null -> R.string.addedit_meta_in_cash
                else -> R.string.addedit_meta_into_account
            }
            TransactionType.DEBIT -> when {
                item?.channel == TransactionChannel.UPI -> R.string.addedit_meta_spent_upi
                isCard || item?.channel == TransactionChannel.CARD -> R.string.addedit_meta_spent_card
                account == null && item?.sourcePackage.isNullOrBlank() -> R.string.addedit_meta_spent_cash
                else -> R.string.addedit_meta_spent_account
            }
        }
        binding.accountMeta.text = context.getString(R.string.addedit_meta, whenLabel, context.getString(how))
    }

    private fun kindType(kind: EditTransactionKind): TransactionType =
        TransactionMoneyKindMapping.forEdit(kind, emptyList(), wasOneOff = false).type

    private fun maskedAccount(account: AccountEntity): String =
        listOfNotNull(account.bankCode, account.lastDigits?.let { digits -> "•••• $digits" }).joinToString(" ")

    private fun accountIconRes(account: AccountEntity?): Int {
        return when (account?.kind) {
            null -> R.drawable.ic_addedit_cash
            CARD_KIND -> R.drawable.ic_addedit_card
            BANK_KIND -> R.drawable.ic_addedit_bank
            else -> R.drawable.ic_wallet
        }
    }

    private fun cardArtRes(account: AccountEntity): Int {
        return when (CardLook.of(account.colorHex, account.id)) {
            CardLook.INK -> R.drawable.art_card_ink
            CardLook.PLUM -> R.drawable.art_card_plum
            CardLook.EMBER -> R.drawable.art_card_ember
            CardLook.TEAL -> R.drawable.art_card_teal
        }
    }

    private fun fallbackCategory(id: String): LedgerCategory = LedgerCategory(
        id = id,
        label = LedgerCategories.label(id),
        position = LedgerCategories.IDS.indexOf(id),
        isBuiltIn = true,
        updatedAtEpochMs = 0L
    )

    private fun bindCategoryChips(
        fragment: Fragment,
        binding: DialogEditTransactionBinding,
        categoryIds: List<String>,
        categories: List<LedgerCategory>
    ): Unit {
        binding.categoryChipGroup.removeAllViews()
        val selectedId: String? = categoryIds.getOrNull(binding.categorySpinner.selectedItemPosition - 1)
        val budgetable: List<LedgerCategory> = categoryIds
            .filter { id -> BudgetableCategories.isBudgetable(id) }
            .map { id -> categories.firstOrNull { row -> row.id == id } ?: fallbackCategory(id) }
        val shownIds: List<String> = AddEditFormats.visibleCategoryIds(budgetable.map { row -> row.id }, selectedId)
        val select: (String?) -> Unit = { id ->
            val index: Int = categoryIds.indexOf(id)
            if (index >= 0) {
                binding.categorySpinner.setSelection(index + 1)
                bindCategoryChips(fragment, binding, categoryIds, categories)
            }
        }
        shownIds.mapNotNull { id -> budgetable.firstOrNull { row -> row.id == id } }.forEach { category ->
            binding.categoryChipGroup.addCategoryChip(category, category.id == selectedId) { select(category.id) }
        }
        if (budgetable.size > shownIds.size) {
            binding.categoryChipGroup.addPillChip(
                fragment.getString(R.string.addedit_more),
                iconRes = null,
                checked = false,
                checkable = false
            ) {
                OptionPickerDialog.show(
                    fragment,
                    fragment.getString(R.string.addedit_category),
                    budgetable.map { row -> PickerOption(row.id, row.displayLabel, null, 0, null) },
                    allowCustom = false
                ) { option, _ -> select(option?.id) }
            }
        }
    }

    private fun showStreakReason(
        fragment: Fragment,
        binding: DialogEditTransactionBinding,
        item: TransactionInboxItem,
        categories: List<LedgerCategory>
    ): Unit {
        val categoryId: String = item.categoryId ?: return
        val merchantName: String = item.merchantName?.takeIf { name -> name.isNotBlank() } ?: return
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val app: FtrackerApplication = fragment.activity?.application as? FtrackerApplication ?: return@launch
            val streak: Int = categoryStreak(
                app.accountRepository.observeActiveTransactions().first(),
                merchantName,
                categoryId
            )
            if (streak <= 0) {
                return@launch
            }
            val category: LedgerCategory = categories.firstOrNull { row -> row.id == categoryId }
                ?: fallbackCategory(categoryId)
            binding.categoryReason.text = fragment.resources.getQuantityString(
                R.plurals.addedit_category_streak,
                streak,
                category.displayLabel,
                merchantName.trim(),
                streak
            )
            binding.categoryReason.setCompoundDrawablesRelative(
                sizedIcon(fragment.requireContext(), R.drawable.ic_sparkles),
                null,
                null,
                null
            )
            binding.categoryReason.isVisible = true
        }
    }

    private fun sizedIcon(context: Context, iconRes: Int): Drawable? {
        val icon: Drawable? = ContextCompat.getDrawable(context, iconRes)?.mutate()
        val size: Int = context.resources.getDimensionPixelSize(R.dimen.comp_icon_md)
        icon?.setBounds(0, 0, size, size)
        return icon
    }

    private fun showAccountPicker(
        fragment: Fragment,
        item: TransactionInboxItem?,
        accounts: List<AccountEntity>,
        selectedAccountIndex: Int,
        onAddNew: () -> Unit,
        onUse: (String?, Boolean) -> Unit
    ): Unit {
        val context: Context = fragment.requireContext()
        val sheet: BottomSheetDialog = BottomSheetDialog(context, R.style.ThemeOverlay_Ftracker_BottomSheetDialog)
        val content: LinearLayout = sheetContent(context)
        content.addView(sheetTitle(context, R.string.addedit_account_picker_title, sheet))
        content.addView(
            sheetSubtitle(
                context,
                listOfNotNull(
                    item?.merchantName,
                    item?.amountMinor?.let { amount -> AddEditFormats.rupees(amount) }
                ).joinToString(", ")
            )
        )
        val options: List<AccountEntity?> = listOf<AccountEntity?>(null) + accounts
        var selected: AccountEntity? = accounts.getOrNull(selectedAccountIndex - 1)
        val rows: LinearLayout = groupLayout(context)
        val remember: SwitchMaterial = SwitchMaterial(context).apply {
            text = twoLines(
                context,
                context.getString(R.string.addedit_remember_digits),
                context.getString(R.string.addedit_remember_hint)
            )
            setTextColor(context.getColor(R.color.c_text_primary))
            minHeight = px(context, R.dimen.size_touch_min)
            setPadding(px(context, R.dimen.space_16), px(context, R.dimen.space_12), px(context, R.dimen.space_16), px(context, R.dimen.space_12))
        }
        val rememberGroup: LinearLayout = groupLayout(context).apply { addView(remember) }
        val useButton: MaterialButton = primaryButton(context)
        val updateSelection: (AccountEntity?) -> Unit = { account ->
            selected = account
            rememberGroup.isVisible = account != null && !item?.instrumentLastDigits.isNullOrBlank()
            remember.isChecked = rememberGroup.isVisible
            useButton.text = context.getString(
                R.string.addedit_account_use,
                account?.displayName ?: context.getString(R.string.addedit_cash)
            )
        }
        val radios: MutableList<RadioButton> = mutableListOf()
        options.forEach { account ->
            val matches: String? = context.getString(R.string.addedit_account_matches)
                .takeIf { account != null && account.id == item?.accountId }
            val digits: String? = account?.let { row -> maskedAccount(row) }?.takeUnless { masked ->
                account.displayName.filterNot(Char::isWhitespace).endsWith(masked.filterNot(Char::isWhitespace))
            }
            val hint: String = listOfNotNull(digits, matches)
                .filter { part -> part.isNotBlank() }
                .joinToString(", ")
            val start: Drawable? = if (account?.kind == CARD_KIND) {
                ContextCompat.getDrawable(context, cardArtRes(account))?.mutate()?.apply {
                    setBounds(0, 0, px(context, R.dimen.comp_tile_xl), px(context, R.dimen.comp_tile_xs))
                }
            } else {
                secondaryIcon(context, accountIconRes(account))
            }
            val radio: RadioButton = radioRow(
                context,
                account?.displayName ?: context.getString(R.string.addedit_cash),
                hint,
                start
            )
            radio.isChecked = account?.id == selected?.id
            radio.setOnClickListener {
                radios.forEach { button -> button.isChecked = button === radio }
                updateSelection(account)
            }
            radios.add(radio)
            rows.addView(radio)
        }
        rows.addView(
            TextView(context).apply {
                setText(R.string.addedit_add_account)
                setTextAppearance(R.style.TextAppearance_Ftracker_Title_S)
                setTextColor(context.getColor(R.color.c_text_primary))
                gravity = Gravity.CENTER_VERTICAL
                minHeight = px(context, R.dimen.comp_button_height_l)
                setCompoundDrawablesRelative(
                    secondaryIcon(context, R.drawable.ic_plus),
                    null,
                    secondaryIcon(context, R.drawable.ic_chevron_right),
                    null
                )
                compoundDrawablePadding = px(context, R.dimen.space_12)
                setPadding(px(context, R.dimen.space_16), px(context, R.dimen.space_12), px(context, R.dimen.space_16), px(context, R.dimen.space_12))
                setOnClickListener {
                    sheet.dismiss()
                    onAddNew()
                }
            }
        )
        content.addView(rows)
        content.addView(rememberGroup, spacedParams(context))
        updateSelection(selected)
        useButton.setOnClickListener {
            onUse(selected?.id, rememberGroup.isVisible && remember.isChecked)
            sheet.dismiss()
        }
        content.addView(useButton, spacedParams(context))
        showSheet(sheet, content)
    }

    /** A note or tags input, bound to the hidden field that validation reads. */
    private data class TextField(val hintResId: Int, val target: EditText, val multiline: Boolean)

    private fun showTextEditor(
        fragment: Fragment,
        titleResId: Int,
        fields: List<TextField>,
        onSaved: () -> Unit
    ): Unit {
        val context: Context = fragment.requireContext()
        val container: LinearLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(context, R.dimen.space_20), 0, px(context, R.dimen.space_20), 0)
        }
        val inputs: List<EditText> = fields.map { field ->
            EditText(context).apply {
                hint = context.getString(field.hintResId)
                setText(field.target.text)
                minHeight = px(context, R.dimen.size_touch_min)
                if (field.multiline) {
                    maxLines = 4
                }
                container.addView(this)
            }
        }
        MaterialAlertDialogBuilder(context)
            .setTitle(titleResId)
            .setView(container)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.edit_save) { _, _ ->
                fields.forEachIndexed { index, field -> field.target.setText(inputs[index].text?.toString().orEmpty()) }
                onSaved()
            }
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
        val isMoneyIn: Boolean = item.type == TransactionType.CREDIT
        val kinds: List<EditTransactionKind> = if (isMoneyIn) {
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
        val content: LinearLayout = sheetContent(context)
        content.addView(sheetTitle(context, R.string.addedit_kind_title, sheet))
        content.addView(
            sheetSubtitle(
                context,
                context.getString(
                    R.string.addedit_kind_subtitle,
                    binding.merchantInput.text?.toString().orEmpty()
                        .ifBlank { context.getString(R.string.addedit_merchant_empty) },
                    item.amountMinor?.let { amount -> AddEditFormats.rupees(amount) }.orEmpty()
                )
            )
        )
        val rows: LinearLayout = groupLayout(context)
        val previewTitle: TextView = TextView(context).apply {
            setTextAppearance(R.style.TextAppearance_Ftracker_Title_S)
            setTextColor(context.getColor(R.color.c_text_primary))
        }
        val previewDetail: TextView = sheetSubtitle(context, "")
        val previewGroup: LinearLayout = groupLayout(context).apply {
            setPadding(px(context, R.dimen.space_16), px(context, R.dimen.space_12), px(context, R.dimen.space_16), px(context, R.dimen.space_12))
            showDividers = LinearLayout.SHOW_DIVIDER_NONE
            addView(previewTitle)
            addView(previewDetail)
            isVisible = false
        }
        val saveButton: MaterialButton = primaryButton(context)
        var selected: EditTransactionKind = currentKind
        val showSelection: () -> Unit = {
            saveButton.text = context.getString(R.string.addedit_kind_save, context.getString(kindShortLabelRes(selected)))
            if (!isMoneyIn) {
                updateKindPreview(fragment, item, currentKind, selected, wasOneOff, previewGroup, previewTitle, previewDetail)
            }
        }
        val radios: MutableList<RadioButton> = mutableListOf()
        kinds.forEach { kind ->
            val radio: RadioButton = radioRow(
                context,
                context.getString(kindLabelRes(kind)),
                context.getString(kindHintRes(kind)),
                secondaryIcon(context, kindIconRes(kind))
            )
            radio.isChecked = kind == selected
            radio.setOnClickListener {
                selected = kind
                radios.forEach { button -> button.isChecked = button === radio }
                showSelection()
            }
            radios.add(radio)
            rows.addView(radio)
        }
        content.addView(rows)
        content.addView(previewGroup, spacedParams(context))
        saveButton.setOnClickListener {
            onSave(selected)
            sheet.dismiss()
        }
        content.addView(saveButton, spacedParams(context))
        showSelection()
        showSheet(sheet, content)
    }

    private fun updateKindPreview(
        fragment: Fragment,
        item: TransactionInboxItem,
        currentKind: EditTransactionKind,
        kind: EditTransactionKind,
        wasOneOff: Boolean,
        group: View,
        title: TextView,
        detail: TextView
    ): Unit {
        val app: FtrackerApplication? = fragment.activity?.application as? FtrackerApplication
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val transactionId: String = item.transactionId ?: return@launch
            val hostApp: FtrackerApplication = app ?: return@launch
            val rows: List<TransactionEntity> = hostApp.accountRepository.observeActiveTransactions().first()
            val existing: TransactionEntity = rows.firstOrNull { row -> row.id == transactionId } ?: return@launch
            val budgets: List<CategoryBudgetRow> = hostApp.categoryBudgetStore.listBudgets()
            val previewFor: (EditTransactionKind) -> Pair<ApprovalPreview, Long> = { rowKind ->
                val mapping: TransactionMoneyKind = TransactionMoneyKindMapping.forEdit(rowKind, item.tags, wasOneOff)
                val candidate: TransactionEntity = existing.copy(
                    type = mapping.type.name,
                    tagsJson = TransactionTags.encode(mapping.tags),
                    isReviewed = true,
                    possibleDuplicateOfId = null
                )
                val preview: ApprovalPreview = ApprovalPreview.calculate(
                    transactions = rows,
                    candidate = candidate,
                    categoryId = item.categoryId,
                    categoryBudgets = budgets,
                    nowEpochMs = System.currentTimeMillis()
                )
                val everyday: Long = SpendBridge.compute(
                    rows.filterNot { row -> row.id == transactionId } + candidate,
                    emptyList(),
                    SpendScope.Combined,
                    preview.month.atDay(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli(),
                    preview.month.plusMonths(1).atDay(1).atStartOfDay(SpendPeriod.IST).toInstant().toEpochMilli()
                ).everydayMinor
                preview to everyday
            }
            val (before: ApprovalPreview, everydayBefore: Long) = previewFor(currentKind)
            val (after: ApprovalPreview, everydayAfter: Long) = previewFor(kind)
            val month: String = after.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
            title.text = fragment.getString(
                if (before.monthSpendAfterMinor == after.monthSpendAfterMinor) R.string.addedit_kind_month_stays
                else R.string.addedit_kind_month_becomes,
                month,
                AddEditFormats.rupees(after.monthSpendAfterMinor)
            )
            detail.isVisible = everydayBefore != everydayAfter
            detail.text = fragment.getString(
                R.string.addedit_kind_everyday_change,
                AddEditFormats.rupees(everydayBefore),
                AddEditFormats.rupees(everydayAfter)
            )
            group.isVisible = true
        }
    }

    private fun sheetContent(context: Context): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                px(context, R.dimen.screen_padding),
                0,
                px(context, R.dimen.screen_padding),
                px(context, R.dimen.space_16)
            )
            addView(BottomSheetDragHandleView(context))
        }
    }

    private fun showSheet(sheet: BottomSheetDialog, content: View): Unit {
        sheet.setContentView(NestedScrollView(content.context).apply { addView(content) })
        sheet.behavior.skipCollapsed = true
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.show()
    }

    private fun sheetTitle(context: Context, titleResId: Int, sheet: BottomSheetDialog): View {
        val title: TextView = TextView(context).apply {
            setText(titleResId)
            setTextAppearance(R.style.TextAppearance_Ftracker_Title_M)
            setTextColor(context.getColor(R.color.c_text_primary))
        }
        val close: TextView = TextView(context).apply {
            setText(R.string.addedit_close)
            gravity = Gravity.CENTER
            minWidth = px(context, R.dimen.size_touch_min)
            minHeight = px(context, R.dimen.size_touch_min)
            setTextAppearance(R.style.TextAppearance_Ftracker_Label_M)
            setTextColor(context.getColor(R.color.c_text_primary))
            setOnClickListener { sheet.dismiss() }
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(close)
        }
    }

    private fun sheetSubtitle(context: Context, value: String): TextView {
        return TextView(context).apply {
            text = value
            setTextAppearance(R.style.TextAppearance_Ftracker_Body_S)
            setTextColor(context.getColor(R.color.c_text_secondary))
        }
    }

    private fun groupLayout(context: Context): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_addedit_group)
            dividerDrawable = ContextCompat.getDrawable(context, R.drawable.divider_addedit_row)
            showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
            layoutParams = spacedParams(context)
        }
    }

    private fun spacedParams(context: Context): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = px(context, R.dimen.space_12) }
    }

    private fun radioRow(context: Context, title: String, hint: String, start: Drawable?): RadioButton {
        return RadioButton(context).apply {
            text = twoLines(context, title, hint)
            setTextAppearance(R.style.TextAppearance_Ftracker_Title_S)
            setTextColor(context.getColor(R.color.c_text_primary))
            buttonDrawable = null
            minHeight = px(context, R.dimen.comp_button_height_l)
            val end: Drawable? = ContextCompat.getDrawable(context, R.drawable.sel_addedit_radio)
            end?.setBounds(0, 0, px(context, R.dimen.space_24), px(context, R.dimen.space_24))
            setCompoundDrawablesRelative(start, null, end, null)
            compoundDrawablePadding = px(context, R.dimen.space_12)
            setPadding(px(context, R.dimen.space_16), px(context, R.dimen.space_12), px(context, R.dimen.space_16), px(context, R.dimen.space_12))
        }
    }

    private fun twoLines(context: Context, title: String, hint: String): CharSequence {
        if (hint.isBlank()) {
            return title
        }
        val text: SpannableStringBuilder = SpannableStringBuilder(title).append("\n")
        val start: Int = text.length
        text.append(hint)
        text.setSpan(
            TextAppearanceSpan(context, R.style.TextAppearance_Ftracker_Body_S),
            start,
            text.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        text.setSpan(
            ForegroundColorSpan(context.getColor(R.color.c_text_secondary)),
            start,
            text.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return text
    }

    private fun secondaryIcon(context: Context, iconRes: Int): Drawable? =
        sizedIcon(context, iconRes)?.apply { setTint(context.getColor(R.color.c_text_secondary)) }

    private fun primaryButton(context: Context): MaterialButton {
        return MaterialButton(context, null, com.google.android.material.R.attr.materialButtonStyle).apply {
            minHeight = px(context, R.dimen.comp_button_height_l)
        }
    }

    private fun px(context: Context, dimenRes: Int): Int = context.resources.getDimensionPixelSize(dimenRes)

    private fun kindIconRes(kind: EditTransactionKind): Int {
        return when (kind) {
            EditTransactionKind.EVERYDAY -> R.drawable.ic_utensils
            EditTransactionKind.ONE_OFF -> R.drawable.ic_addedit_plane
            EditTransactionKind.MOVED_OWN,
            EditTransactionKind.MOVED_FROM_OWN -> R.drawable.ic_addedit_bank
            EditTransactionKind.INVESTMENT -> R.drawable.ic_addedit_trend
            EditTransactionKind.CARD_BILL_PAYMENT,
            EditTransactionKind.CARD_PAYMENT_RECEIVED -> R.drawable.ic_addedit_card
            EditTransactionKind.REFUND -> R.drawable.ic_rotate_ccw
            EditTransactionKind.CASHBACK -> R.drawable.ic_sparkles
            EditTransactionKind.FRIEND_PAYING_BACK -> R.drawable.ic_addedit_hand_coins
            EditTransactionKind.INCOME -> R.drawable.ic_addedit_cash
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
        internalTags: List<String>,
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
        if (internalTags.size + rawTags.size > TransactionTags.MAX_TAGS || rawTags.any { tag -> tag.length > TransactionTags.MAX_TAG_LENGTH }) {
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
            tags = TransactionTags.normalize(internalTags + rawTags),
            categoryId = categoryId,
            occurredAtEpochMs = occurredAtEpochMs
        )
    }

    private fun formatDate(epochMs: Long, isTimeUnknown: Boolean): String {
        val zoned: ZonedDateTime = Instant.ofEpochMilli(epochMs).atZone(SpendPeriod.IST)
        val date: String = zoned.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()))
        return if (isTimeUnknown) date else "$date, ${formatTime(zoned)}"
    }

    private fun formatTime(zoned: ZonedDateTime): String =
        zoned.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())).lowercase(Locale.getDefault())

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

    private fun isTransferKind(kind: EditTransactionKind): Boolean =
        kind == EditTransactionKind.MOVED_OWN || kind == EditTransactionKind.MOVED_FROM_OWN

    private fun detectKind(item: TransactionInboxItem?): EditTransactionKind {
        if (item == null) {
            return EditTransactionKind.EVERYDAY
        }
        val tags: Set<String> = item.tags.toSet()
        return when {
            item.type == TransactionType.TRANSFER || OwnTransfers.isProposal(item) -> EditTransactionKind.MOVED_OWN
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
        val parsed: BigDecimal = value.trim().replace(",", "").toBigDecimalOrNull() ?: return null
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

    private const val MANUAL_SOURCE_PACKAGE: String = "manual.entry"
    private const val CARD_KIND: String = "CREDIT_CARD"
    private const val BANK_KIND: String = "BANK"
    private const val CHEVRON_DOWN: Float = 90f
    private const val MINOR_UNIT_MULTIPLIER_STRING: String = "100"
    private val MINOR_UNIT_MULTIPLIER: BigDecimal = BigDecimal(MINOR_UNIT_MULTIPLIER_STRING)
    private val INSTRUMENT_DIGITS: Regex = Regex("^[0-9]{3,6}$")
}
