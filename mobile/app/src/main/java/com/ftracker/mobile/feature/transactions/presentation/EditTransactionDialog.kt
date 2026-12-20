package com.ftracker.mobile.feature.transactions.presentation

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Spinner
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.ftracker.mobile.R
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.databinding.DialogEditTransactionBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.budgets.domain.BudgetableCategories
import com.ftracker.mobile.feature.transactions.domain.LedgerCategories
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.ManualTransactionCreate
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import java.math.BigDecimal
import java.math.RoundingMode
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.feature.pickers.presentation.OptionPickerDialog
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope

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
            titleResId = R.string.edit_transaction_title,
            positiveResId = R.string.edit_save,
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
        val dialogBinding: DialogEditTransactionBinding = DialogEditTransactionBinding.inflate(
            fragment.layoutInflater
        )
        val typeLabels: List<String> = listOf(
            context.getString(R.string.type_debit),
            context.getString(R.string.type_credit),
            context.getString(R.string.type_transfer)
        )
        val channelLabels: List<String> = TransactionChannel.entries.map { channel ->
            channelLabel(context, channel)
        }
        dialogBinding.typeInput.setAdapter(
            ArrayAdapter(context, android.R.layout.simple_dropdown_item_1line, typeLabels)
        )
        dialogBinding.channelInput.setAdapter(
            ArrayAdapter(context, android.R.layout.simple_dropdown_item_1line, channelLabels)
        )
        dialogBinding.typeInput.threshold = 1
        dialogBinding.channelInput.threshold = 1
        if (isCreate) {
            dialogBinding.notificationContentTitle.visibility = android.view.View.GONE
            dialogBinding.notificationContentText.visibility = android.view.View.GONE
            dialogBinding.transferCounterpartyTitle.visibility = android.view.View.GONE
            dialogBinding.transferCounterpartySpinner.visibility = android.view.View.GONE
            dialogBinding.typeInput.setText(context.getString(R.string.type_debit), false)
            dialogBinding.channelInput.setText(channelLabel(context, TransactionChannel.UNKNOWN), false)
        } else {
            val existing: TransactionInboxItem = item ?: return
            if (existing.sourcePackage.isBlank()) {
                dialogBinding.notificationContentTitle.visibility = android.view.View.GONE
                dialogBinding.notificationContentText.visibility = android.view.View.GONE
            } else {
                val title: String = existing.title.ifBlank {
                    context.getString(R.string.accounts_digits_unknown)
                }
                val body: String = existing.text.ifBlank {
                    context.getString(R.string.accounts_digits_unknown)
                }
                dialogBinding.notificationContentText.text = "$title\n$body"
            }
            dialogBinding.amountInput.setText(
                existing.amountMinor?.let { value ->
                    BigDecimal(value).divide(MINOR_UNIT_MULTIPLIER).toPlainString()
                }.orEmpty()
            )
            dialogBinding.merchantInput.setText(existing.merchantName.orEmpty())
            dialogBinding.typeInput.setText(formatTypeLabel(context, existing.type), false)
            dialogBinding.channelInput.setText(
                existing.channel?.let { channel -> channelLabel(context, channel) }.orEmpty(),
                false
            )
            dialogBinding.instrumentInput.setText(existing.instrumentLastDigits.orEmpty())
            // Prefill so Save keeps them: editAndApprove writes note and tags as given.
            dialogBinding.noteInput.setText(existing.note.orEmpty())
            dialogBinding.tagsInput.setText(existing.tags.joinToString(", "))
        }
        val catalogIds: List<String> = if (categories.isEmpty()) {
            LedgerCategories.IDS
        } else {
            categories.map { category -> category.id }
        }
        val labelsById: Map<String, String> = categories.associate { category ->
            category.id to category.displayLabel
        }
        val categoryIds: List<String> = LedgerCategories.spinnerIds(item?.categoryId, catalogIds)
            .filter { id: String ->
                !isCreate || BudgetableCategories.isBudgetable(id) || id == "income" || id == "transfer"
            }
        val categoryLabels: List<String> = listOf(
            context.getString(R.string.edit_category_uncategorized)
        ) + categoryIds.map { id -> labelsById[id] ?: LedgerCategories.label(id) }
        dialogBinding.categorySpinner.adapter = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            categoryLabels
        )
        val selectedCategoryIndex: Int = item?.categoryId?.let { id ->
            categoryIds.indexOf(id).let { index -> if (index >= 0) index + 1 else 0 }
        } ?: 0
        dialogBinding.categorySpinner.setSelection(selectedCategoryIndex)
        bindCategoryChips(fragment, dialogBinding, categoryLabels, selectedCategoryIndex)
        val accountLabels: List<String> = listOf("(none)") + accounts.map { account ->
            account.displayName
        }
        val accountAdapter: ArrayAdapter<String> = ArrayAdapter(
            context,
            android.R.layout.simple_spinner_dropdown_item,
            accountLabels
        )
        dialogBinding.accountSpinner.adapter = accountAdapter
        val selectedAccountIndex: Int = accounts.indexOfFirst { account ->
            account.id == item?.accountId
        }.let { index -> if (index >= 0) index + 1 else 0 }
        dialogBinding.accountSpinner.setSelection(selectedAccountIndex)
        dialogBinding.accountSpinner.isFocusable = false
        bindAccountPicker(dialogBinding.accountSpinner) {
            fragment.viewLifecycleOwner.lifecycleScope.launch {
                val app: FtrackerApplication =
                    fragment.activity?.application as? FtrackerApplication ?: return@launch
                val pickerOptions = app
                    .pickerOptionsRepository.accounts()
                val noneOption = com.ftracker.mobile.feature.pickers.domain.PickerOption(
                    null, "(none)", "Cash or no account", 0, null
                )
                val combined = listOf(noneOption) + pickerOptions
                OptionPickerDialog.show(
                    fragment, context.getString(R.string.picker_account_title),
                    combined, false
                ) { option, _ ->
                    val index = if (option?.id == null) 0
                    else accounts.indexOfFirst { it.id == option.id }.let { if (it >= 0) it + 1 else 0 }
                    dialogBinding.accountSpinner.setSelection(index)
                }
            }
        }
        dialogBinding.merchantInput.isFocusable = false
        dialogBinding.merchantInput.setOnClickListener {
            fragment.viewLifecycleOwner.lifecycleScope.launch {
                val app: FtrackerApplication =
                    fragment.activity?.application as? FtrackerApplication ?: return@launch
                val options = app
                    .pickerOptionsRepository.merchants()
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
        dialogBinding.transferCounterpartySpinner.adapter = accountAdapter
        val selectedCounterpartyIndex: Int = accounts.indexOfFirst { account ->
            account.id == item?.transferCounterpartyAccountId
        }.let { index -> if (index >= 0) index + 1 else 0 }
        dialogBinding.transferCounterpartySpinner.setSelection(selectedCounterpartyIndex)
        dialogBinding.sheetHeader.bind(context.getString(titleResId))
        dialogBinding.saveButton.setText(positiveResId)
        dialogBinding.moreRow.bind(
            com.ftracker.mobile.core.ui.components.ListRowModel(
                title = context.getString(if (isCreate) R.string.edit_more_create else R.string.edit_more_extras),
                subtitle = null,
                iconRes = R.drawable.ic_layers,
                trailing = com.ftracker.mobile.core.ui.components.ListRowTrailing.CHEVRON
            )
        )
        dialogBinding.moreRow.setOnClickListener { row: View ->
            HapticFeedbacks.performClick(row)
            dialogBinding.extrasGroup.isVisible = !dialogBinding.extrasGroup.isVisible
        }
        val sheet: BottomSheetDialog = BottomSheetDialog(
            context,
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        sheet.setContentView(dialogBinding.root)
        dialogBinding.sheetHeader.setOnCloseClick { sheet.dismiss() }
        dialogBinding.cancelButton.setOnClickListener { sheet.dismiss() }
        // In the form, not a third dialog button: three buttons stack and push Delete off small screens.
        if (onDelete != null) {
            dialogBinding.deleteTransactionButton.visibility = android.view.View.VISIBLE
            dialogBinding.deleteTransactionButton.setOnClickListener {
                sheet.dismiss()
                onDelete()
            }
        }
        dialogBinding.saveButton.setOnClickListener { button: View ->
            val categoryPosition: Int = dialogBinding.categorySpinner.selectedItemPosition
            val categoryId: String? = if (categoryPosition <= 0) {
                null
            } else {
                categoryIds.getOrNull(categoryPosition - 1)
            }
            val accountPosition: Int = dialogBinding.accountSpinner.selectedItemPosition
            val accountId: String? = if (accountPosition <= 0) {
                null
            } else {
                accounts.getOrNull(accountPosition - 1)?.id
            }
            val counterpartyPosition: Int =
                dialogBinding.transferCounterpartySpinner.selectedItemPosition
            val transferCounterpartyAccountId: String? = if (isCreate || counterpartyPosition <= 0) {
                null
            } else {
                accounts.getOrNull(counterpartyPosition - 1)?.id
            }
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
                transferCounterpartyAccountId = transferCounterpartyAccountId,
                dialogBinding = dialogBinding
            )
            if (update != null) {
                HapticFeedbacks.performConfirm(button)
                onValidated(update)
                sheet.dismiss()
            } else {
                dialogBinding.extrasGroup.isVisible = true
            }
        }
        sheet.setOnShowListener {
            val frame: View? = sheet.findViewById(com.google.android.material.R.id.design_bottom_sheet)
            if (frame != null) {
                frame.layoutParams = frame.layoutParams.apply {
                    height = ViewGroup.LayoutParams.MATCH_PARENT
                }
                BottomSheetBehavior.from(frame).apply {
                    skipCollapsed = true
                    state = BottomSheetBehavior.STATE_EXPANDED
                }
            }
        }
        sheet.show()
    }

    private fun bindCategoryChips(
        fragment: Fragment,
        dialogBinding: DialogEditTransactionBinding,
        categoryLabels: List<String>,
        selectedIndex: Int
    ): Unit {
        dialogBinding.categoryChipGroup.removeAllViews()
        categoryLabels.forEachIndexed { index: Int, label: String ->
            val chip: Chip = fragment.layoutInflater.inflate(
                R.layout.view_filter_chip,
                dialogBinding.categoryChipGroup,
                false
            ) as Chip
            chip.text = label
            chip.isCheckable = true
            chip.isChecked = index == selectedIndex
            chip.setOnClickListener {
                dialogBinding.categorySpinner.setSelection(index)
                for (childIndex: Int in 0 until dialogBinding.categoryChipGroup.childCount) {
                    (dialogBinding.categoryChipGroup.getChildAt(childIndex) as Chip).isChecked =
                        childIndex == index
                }
            }
            dialogBinding.categoryChipGroup.addView(chip)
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
            dialogBinding.noteInput.error = context.getString(R.string.edit_note_error)
            return null
        }
        val tags: List<String> = TransactionTags.normalize(
            tagsText.split(',').map { part -> part.trim() }
        )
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
            tags = tags,
            categoryId = categoryId
        )
    }

    private fun formatTypeLabel(
        context: Context,
        type: TransactionType?
    ): String {
        return when (type) {
            TransactionType.DEBIT -> context.getString(R.string.type_debit)
            TransactionType.CREDIT -> context.getString(R.string.type_credit)
            TransactionType.TRANSFER -> context.getString(R.string.type_transfer)
            null -> ""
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
                TransactionChannel.UNKNOWN -> R.string.edit_channel_unknown
            }
        )
    }

    private fun parseChannel(context: Context, value: String): TransactionChannel? {
        val trimmed: String = value.trim()
        TransactionChannel.entries.firstOrNull { channel: TransactionChannel ->
            channel.name.equals(trimmed, ignoreCase = true)
        }?.let { channel: TransactionChannel -> return channel }
        return TransactionChannel.entries.firstOrNull { channel: TransactionChannel ->
            channelLabel(context, channel).equals(trimmed, ignoreCase = true)
        }
    }

    private fun parseTransactionType(value: String): TransactionType? {
        val normalized: String = value.trim().uppercase()
        return when (normalized) {
            "DEBIT", "EXPENSE" -> TransactionType.DEBIT
            "CREDIT", "INCOME" -> TransactionType.CREDIT
            "TRANSFER" -> TransactionType.TRANSFER
            else -> null
        }
    }

    private fun parseAmountMinor(value: String): Long? {
        val parsed: BigDecimal = value.trim().toBigDecimalOrNull() ?: return null
        if (parsed <= BigDecimal.ZERO) {
            return null
        }
        if (parsed.scale() > 2) {
            return null
        }
        return parsed.multiply(MINOR_UNIT_MULTIPLIER)
            .setScale(0, RoundingMode.UNNECESSARY)
            .longValueExact()
    }

    // A Spinner is an AdapterView and throws on setOnClickListener; open the searchable picker on tap instead.
    // Accessibility clicks (TalkBack, D-pad) still reach performClick and open the native dropdown of the same accounts.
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

    private val MINOR_UNIT_MULTIPLIER: BigDecimal = BigDecimal("100")
    private val INSTRUMENT_DIGITS: Regex = Regex("^[0-9]{3,6}$")
}
