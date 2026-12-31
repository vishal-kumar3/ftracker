package com.ftracker.mobile.feature.transactions.presentation

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.MainActivity
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.applySystemBarInsets
import com.ftracker.mobile.core.ui.components.ToastModel
import com.ftracker.mobile.core.ui.components.ToastType
import com.ftracker.mobile.feature.transactions.domain.DeleteSyncUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionOccurrenceDate
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.components.NumpadView
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.feature.transactions.domain.ApprovalPreview
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.ChipGroup
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import com.ftracker.mobile.databinding.FragmentAddTransactionBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.ftracker.mobile.feature.budgets.domain.BudgetableCategories
import com.ftracker.mobile.feature.pickers.domain.PickerOption
import com.ftracker.mobile.feature.pickers.presentation.OptionPickerDialog
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.domain.categoryStreak
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import java.time.format.TextStyle
import java.time.format.DateTimeFormatter
import java.util.Locale

class AddTransactionFragment : Fragment() {
    private val viewModel: AddTransactionViewModel by viewModels()
    private var viewBinding: FragmentAddTransactionBinding? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val binding: FragmentAddTransactionBinding = FragmentAddTransactionBinding.inflate(inflater, container, false)
        viewBinding = binding
        bindActions(binding)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        // The dock is hidden here, so this screen has to clear the gesture bar itself.
        view.applySystemBarInsets(applyTop = false)
        val rawType: String? = arguments?.getString("type")
        val initialSegment: AddTransactionSegment = when (rawType?.lowercase(Locale.ROOT)) {
            "received", "credit" -> AddTransactionSegment.RECEIVED
            "moved", "transfer" -> AddTransactionSegment.MOVED
            else -> AddTransactionSegment.SPENT
        }
        viewModel.onEvent(AddTransactionEvent.SetSegment(initialSegment))
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state -> render(state) }
                }
                launch {
                    viewModel.effects.collect { effect -> handleEffect(effect) }
                }
            }
        }
    }

    override fun onDestroyView(): Unit {
        viewBinding = null
        super.onDestroyView()
    }

    private fun bindActions(binding: FragmentAddTransactionBinding): Unit {
        styleNumpad(binding.addNumpad)
        binding.addCloseButton.setOnClickListener { findNavController().navigateUp() }
        binding.segmentSpent.setOnClickListener {
            viewModel.onEvent(AddTransactionEvent.SetSegment(AddTransactionSegment.SPENT))
        }
        binding.segmentReceived.setOnClickListener {
            viewModel.onEvent(AddTransactionEvent.SetSegment(AddTransactionSegment.RECEIVED))
        }
        binding.segmentMoved.setOnClickListener {
            viewModel.onEvent(AddTransactionEvent.SetSegment(AddTransactionSegment.MOVED))
        }
        binding.addNumpad.setOnAmountChangedListener { amountMinor ->
            viewModel.onEvent(AddTransactionEvent.SetAmount(amountMinor))
        }
        binding.merchantInput.doAfterTextChanged { text ->
            viewModel.onEvent(AddTransactionEvent.SetMerchant(text?.toString().orEmpty()))
        }
        wrapLongText(binding.merchantInput)
        binding.merchantPickerButton.setOnClickListener { openMerchantPicker(binding) }
        binding.addExtrasRow.setOnClickListener { showExtras(binding) }
        binding.addSaveButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            viewModel.onEvent(AddTransactionEvent.Save)
        }
    }

    private fun render(state: AddTransactionUiState): Unit {
        val binding: FragmentAddTransactionBinding = viewBinding ?: return
        binding.segmentSpent.isChecked = state.segment == AddTransactionSegment.SPENT
        binding.segmentReceived.isChecked = state.segment == AddTransactionSegment.RECEIVED
        binding.segmentMoved.isChecked = state.segment == AddTransactionSegment.MOVED
        binding.addTitle.setText(
            when (state.segment) {
                AddTransactionSegment.SPENT -> R.string.addedit_add_title
                AddTransactionSegment.RECEIVED -> R.string.addedit_received_title
                AddTransactionSegment.MOVED -> R.string.addedit_moved_title
            }
        )
        binding.addSubtitle.setText(
            when (state.segment) {
                AddTransactionSegment.SPENT -> R.string.addedit_add_subtitle
                AddTransactionSegment.RECEIVED -> R.string.addedit_received_subtitle
                AddTransactionSegment.MOVED -> R.string.addedit_moved_subtitle
            }
        )
        binding.merchantInput.setHint(
            if (state.segment == AddTransactionSegment.RECEIVED) {
                R.string.addedit_received_merchant_hint
            } else {
                R.string.addedit_merchant_hint
            }
        )
        binding.addMerchantRow.isVisible = state.segment != AddTransactionSegment.MOVED
        val amountText: String = if (state.amountMinor == 0L) {
            getString(R.string.addedit_amount_zero)
        } else {
            AddEditFormats.rupees(state.amountMinor)
        }
        binding.addAmountText.text = amountText
        if (binding.addNumpad.amountMinor != state.amountMinor) {
            binding.addNumpad.setAmountMinor(state.amountMinor)
        }
        if (binding.merchantInput.text?.toString() != state.merchantName) {
            binding.merchantInput.setText(state.merchantName)
            binding.merchantInput.setSelection(state.merchantName.length)
        }
        binding.categoryChipGroup.isVisible = state.segment == AddTransactionSegment.SPENT
        binding.receivedKindChipGroup.isVisible = state.segment == AddTransactionSegment.RECEIVED
        renderAccounts(binding, state)
        renderCategories(binding, state)
        renderReceivedKinds(binding, state)
        val preview: ApprovalPreview? = viewModel.approvalPreview(state)
        renderHint(binding, state, preview)
        val selectedDate: java.time.LocalDate = java.time.Instant.ofEpochMilli(state.occurredAtEpochMs)
            .atZone(com.ftracker.mobile.feature.insights.domain.SpendPeriod.IST)
            .toLocalDate()
        val currentDate: java.time.LocalDate = java.time.Instant.now()
            .atZone(com.ftracker.mobile.feature.insights.domain.SpendPeriod.IST)
            .toLocalDate()
        val dateLabel: String = selectedDate.format(
            DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault())
        )
        val extrasTitle: String = if (selectedDate == currentDate) {
            getString(R.string.addedit_extras_today)
        } else {
            getString(R.string.addedit_extras_other_date, dateLabel)
        }
        val extrasDetail: String = listOf(state.note.trim(), state.tagsText.trim())
            .filter { text -> text.isNotBlank() }
            .joinToString(" · ")
        binding.addExtrasRow.text = listOf(extrasTitle, extrasDetail).filter { text -> text.isNotBlank() }
            .joinToString("\n")
        binding.addSaveButton.isEnabled = state.amountMinor > 0L && !state.isSaving
        if (state.isSaving) {
            binding.addSaveButton.setText(R.string.addedit_saving)
        } else if (state.amountMinor <= 0L) {
            binding.addSaveButton.setText(R.string.addedit_amount_required)
        } else if (state.segment == AddTransactionSegment.RECEIVED) {
            binding.addSaveButton.text = getString(
                R.string.addedit_add_received_amount,
                AddEditFormats.rupees(state.amountMinor)
            )
        } else if (state.segment == AddTransactionSegment.MOVED) {
            binding.addSaveButton.text = getString(
                R.string.addedit_add_moved_amount,
                AddEditFormats.rupees(state.amountMinor)
            )
        } else if (preview != null) {
            binding.addSaveButton.text = getString(
                R.string.addedit_add_amount,
                AddEditFormats.rupees(state.amountMinor),
                monthName(preview),
                AddEditFormats.rupees(preview.monthSpendAfterMinor)
            )
        }
    }

    private fun monthName(preview: ApprovalPreview): String =
        preview.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())

    /** One line under the chips: why the category is picked, what the amount does to the month, or the cash note. */
    private fun renderHint(
        binding: FragmentAddTransactionBinding,
        state: AddTransactionUiState,
        preview: ApprovalPreview?
    ): Unit {
        val category: LedgerCategory? = state.categories.firstOrNull { row -> row.id == state.selectedCategoryId }
        val streak: Int = if (
            state.segment == AddTransactionSegment.SPENT && category != null && state.merchantName.isNotBlank()
        ) {
            categoryStreak(state.transactions, state.merchantName, category.id)
        } else {
            0
        }
        var iconRes: Int = R.drawable.ic_info
        val text: String? = if (streak > 0 && category != null) {
            iconRes = R.drawable.ic_sparkles
            resources.getQuantityString(
                R.plurals.addedit_category_streak,
                streak,
                category.displayLabel,
                state.merchantName.trim(),
                streak
            )
        } else if (state.segment != AddTransactionSegment.SPENT && preview != null) {
            val lowers: Boolean = state.segment == AddTransactionSegment.RECEIVED &&
                state.receivedKind != ReceivedTransactionKind.INCOME
            iconRes = if (lowers) R.drawable.ic_addedit_trend else R.drawable.ic_info
            getString(
                if (lowers) R.string.addedit_preview_received else R.string.addedit_preview_moved,
                monthName(preview),
                AddEditFormats.rupees(preview.monthSpendAfterMinor)
            )
        } else if (state.selectedAccountId == null && state.segment == AddTransactionSegment.SPENT) {
            getString(R.string.addedit_cash_hint)
        } else {
            null
        }
        binding.addHint.isVisible = text != null
        binding.addHint.text = text
        val icon: Drawable? = ContextCompat.getDrawable(requireContext(), iconRes)?.mutate()
        val size: Int = resources.getDimensionPixelSize(R.dimen.comp_icon_md)
        icon?.setBounds(0, 0, size, size)
        binding.addHint.setCompoundDrawablesRelative(icon, null, null, null)
    }

    private fun renderAccounts(binding: FragmentAddTransactionBinding, state: AddTransactionUiState): Unit {
        val isMove: Boolean = state.segment == AddTransactionSegment.MOVED
        binding.accountChipGroup.isVisible = !isMove
        binding.transferFromLabel.isVisible = isMove
        binding.transferFromChipGroup.isVisible = isMove
        binding.transferToLabel.isVisible = isMove
        binding.transferToChipGroup.isVisible = isMove
        if (isMove) {
            renderTransferChips(binding.transferFromChipGroup, state, state.selectedAccountId) { accountId ->
                viewModel.onEvent(AddTransactionEvent.SetAccount(accountId))
            }
            renderTransferChips(binding.transferToChipGroup, state, state.selectedTransferToAccountId) { accountId ->
                viewModel.onEvent(AddTransactionEvent.SetTransferToAccount(accountId))
            }
            return
        }
        binding.accountChipGroup.removeAllViews()
        val banks: List<AccountEntity> = state.accounts.filter { account -> account.kind != CARD_KIND }
        val cards: List<AccountEntity> = state.accounts.filter { account -> account.kind == CARD_KIND }
        val cash: AccountEntity? = null
        val ordered: List<AccountEntity?> = if (state.segment == AddTransactionSegment.RECEIVED) {
            banks + cash + cards
        } else {
            listOf(cash) + banks + cards
        }
        ordered.forEach { account ->
            binding.accountChipGroup.addPillChip(
                account?.displayName ?: getString(R.string.addedit_cash),
                accountIconRes(account),
                checked = account?.id == state.selectedAccountId
            ) {
                viewModel.onEvent(AddTransactionEvent.SetAccount(account?.id))
            }
        }
        binding.accountChipGroup.addPillChip(
            getString(R.string.addedit_add_account),
            R.drawable.ic_plus,
            checked = false,
            checkable = false
        ) {
            addAccountFromSheet(this, existingLooks(state)) { account ->
                viewModel.onEvent(AddTransactionEvent.SetAccount(account.id))
            }
        }
    }

    private fun renderTransferChips(
        group: ChipGroup,
        state: AddTransactionUiState,
        selectedAccountId: String?,
        onPick: (String) -> Unit
    ): Unit {
        group.removeAllViews()
        state.moveAccounts.forEach { account ->
            group.addPillChip(
                account.displayName,
                accountIconRes(account),
                checked = account.id == selectedAccountId
            ) {
                onPick(account.id)
            }
        }
        group.addPillChip(
            getString(R.string.addedit_add_account),
            R.drawable.ic_plus,
            checked = false,
            checkable = false
        ) {
            addAccountFromSheet(this, existingLooks(state)) { account -> onPick(account.id) }
        }
    }

    private fun accountIconRes(account: AccountEntity?): Int {
        return when (account?.kind) {
            null -> R.drawable.ic_addedit_cash
            CARD_KIND -> R.drawable.ic_addedit_card
            BANK_KIND -> R.drawable.ic_addedit_bank
            else -> R.drawable.ic_wallet
        }
    }

    private fun existingLooks(state: AddTransactionUiState): List<CardLook> {
        return state.accounts.map { account -> CardLook.of(account.colorHex, account.id) }
    }

    private fun renderCategories(binding: FragmentAddTransactionBinding, state: AddTransactionUiState): Unit {
        binding.categoryChipGroup.removeAllViews()
        val categories: List<LedgerCategory> = state.categories
            .filter { category -> BudgetableCategories.isBudgetable(category.id) }
            .sortedBy { category -> category.position }
        val shownIds: List<String> = AddEditFormats.visibleCategoryIds(
            categories.map { category -> category.id },
            state.selectedCategoryId
        )
        shownIds.mapNotNull { id -> categories.firstOrNull { row -> row.id == id } }.forEach { category ->
            binding.categoryChipGroup.addCategoryChip(category, category.id == state.selectedCategoryId) {
                viewModel.onEvent(
                    AddTransactionEvent.SetCategory(
                        if (state.selectedCategoryId == category.id) null else category.id
                    )
                )
            }
        }
        if (categories.size > shownIds.size) {
            binding.categoryChipGroup.addPillChip(
                getString(R.string.addedit_more),
                iconRes = null,
                checked = false,
                checkable = false
            ) { openCategoryPicker(state) }
        }
    }

    private fun renderReceivedKinds(binding: FragmentAddTransactionBinding, state: AddTransactionUiState): Unit {
        binding.receivedKindChipGroup.removeAllViews()
        listOf(
            Triple(ReceivedTransactionKind.FRIEND_PAID_BACK, R.string.addedit_received_friend, R.drawable.ic_addedit_hand_coins),
            Triple(ReceivedTransactionKind.REFUND, R.string.addedit_received_refund, R.drawable.ic_rotate_ccw),
            Triple(ReceivedTransactionKind.INCOME, R.string.addedit_received_income, null)
        ).forEach { (kind, labelResId, iconRes) ->
            binding.receivedKindChipGroup.addPillChip(getString(labelResId), iconRes, state.receivedKind == kind) {
                viewModel.onEvent(AddTransactionEvent.SetReceivedKind(kind))
            }
        }
    }

    /** The shared numpad draws every key filled; Figma leaves "." and delete bare with a centred icon. */
    private fun styleNumpad(numpad: NumpadView): Unit {
        val bare: ColorStateList = ColorStateList.valueOf(Color.TRANSPARENT)
        numpad.findViewById<MaterialButton>(R.id.numpadDecimal).backgroundTintList = bare
        numpad.findViewById<MaterialButton>(R.id.numpadBackspace).apply {
            backgroundTintList = bare
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            iconPadding = 0
        }
    }

    private companion object {
        const val CARD_KIND: String = "CREDIT_CARD"
        const val BANK_KIND: String = "BANK"
    }

    private fun openCategoryPicker(state: AddTransactionUiState): Unit {
        val options: List<PickerOption> = state.categories
            .filter { category -> BudgetableCategories.isBudgetable(category.id) }
            .sortedBy { category -> category.position }
            .map { category -> PickerOption(category.id, category.displayLabel, null, category.position, null) }
        OptionPickerDialog.show(
            this,
            getString(R.string.addedit_category),
            options,
            allowCustom = false
        ) { option, _ ->
            viewModel.onEvent(AddTransactionEvent.SetCategory(option?.id))
        }
    }

    private fun openMerchantPicker(binding: FragmentAddTransactionBinding): Unit {
        viewLifecycleOwner.lifecycleScope.launch {
            val app: FtrackerApplication = requireActivity().application as FtrackerApplication
            val options: List<PickerOption> = app.pickerOptionsRepository.merchants()
            OptionPickerDialog.show(
                this@AddTransactionFragment,
                getString(R.string.picker_merchant_title),
                options,
                allowCustom = true,
                initialQuery = binding.merchantInput.text?.toString().orEmpty()
            ) { option, typed ->
                binding.merchantInput.setText(option?.label ?: typed.orEmpty())
            }
        }
    }

    private fun showExtras(binding: FragmentAddTransactionBinding): Unit {
        val state = viewModel.uiState.value
        var selectedDateEpochMs: Long = state.occurredAtEpochMs
        val content = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                resources.getDimensionPixelSize(R.dimen.screen_padding),
                resources.getDimensionPixelSize(R.dimen.space_8),
                resources.getDimensionPixelSize(R.dimen.screen_padding),
                0
            )
        }
        val dateButton = TextView(requireContext()).apply {
            minHeight = resources.getDimensionPixelSize(R.dimen.size_touch_min)
            val date = java.time.Instant.ofEpochMilli(selectedDateEpochMs)
                .atZone(com.ftracker.mobile.feature.insights.domain.SpendPeriod.IST)
            text = getString(
                R.string.addedit_date_picker_value,
                getString(R.string.addedit_date),
                date.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.getDefault()))
            )
            setTextAppearance(R.style.TextAppearance_Ftracker_Label_M)
            setOnClickListener {
                val localDate = java.time.Instant.ofEpochMilli(selectedDateEpochMs)
                    .atZone(com.ftracker.mobile.feature.insights.domain.SpendPeriod.IST)
                    .toLocalDate()
                val picker = DatePickerDialog(requireContext(), { _, year, month, day ->
                    selectedDateEpochMs = TransactionOccurrenceDate.withDate(
                        selectedDateEpochMs,
                        java.time.LocalDate.of(year, month + 1, day),
                        isTimeUnknown = false
                    )
                    text = getString(
                        R.string.addedit_date_picker_value,
                        getString(R.string.addedit_date),
                        java.time.LocalDate.of(year, month + 1, day)
                            .format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.getDefault()))
                    )
                }, localDate.year, localDate.monthValue - 1, localDate.dayOfMonth)
                picker.datePicker.maxDate = System.currentTimeMillis()
                picker.show()
            }
        }
        val noteInput = EditText(requireContext()).apply {
            hint = getString(R.string.addedit_note_hint)
            setText(state.note)
            minHeight = resources.getDimensionPixelSize(R.dimen.size_touch_min)
            setTextAppearance(R.style.TextAppearance_Ftracker_Body_M)
        }
        val tagsInput = EditText(requireContext()).apply {
            hint = getString(R.string.addedit_tags_hint)
            setText(state.tagsText)
            minHeight = resources.getDimensionPixelSize(R.dimen.size_touch_min)
            setTextAppearance(R.style.TextAppearance_Ftracker_Body_M)
        }
        val channelButton = TextView(requireContext()).apply {
            minHeight = resources.getDimensionPixelSize(R.dimen.size_touch_min)
            text = getString(R.string.addedit_channel)
            setTextAppearance(R.style.TextAppearance_Ftracker_Label_M)
            setOnClickListener { showChannelPicker() }
        }
        content.addView(dateButton)
        content.addView(noteInput)
        content.addView(tagsInput)
        content.addView(channelButton)
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.addedit_extras_title)
            .setView(content)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.edit_save) { _, _ ->
                viewModel.onEvent(AddTransactionEvent.SetDate(selectedDateEpochMs))
                viewModel.onEvent(AddTransactionEvent.SetNote(noteInput.text?.toString().orEmpty()))
                viewModel.onEvent(AddTransactionEvent.SetTags(tagsInput.text?.toString().orEmpty()))
                render(viewModel.uiState.value)
            }
            .create()
        dialog.show()
    }

    private fun showChannelPicker(): Unit {
        val channels: List<TransactionChannel> = TransactionChannel.entries
        val labels: Array<String> = channels.map { channel -> channelLabel(channel) }.toTypedArray()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.addedit_channel)
            .setItems(labels) { _, which -> viewModel.onEvent(AddTransactionEvent.SetChannel(channels[which])) }
            .show()
    }

    private fun channelLabel(channel: TransactionChannel): String {
        return getString(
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

    private fun handleEffect(effect: AddTransactionEffect): Unit {
        when (effect) {
            is AddTransactionEffect.Saved -> {
                // Toast after the pop (navigation dismisses it), undo on the activity scope (this ViewModel is cleared).
                val host: MainActivity = requireActivity() as MainActivity
                val repository = (host.application as FtrackerApplication).transactionInboxRepository
                findNavController().navigateUp()
                host.window.decorView.post {
                    host.showFeedbackToast(
                        ToastModel(
                            ToastType.UNDO,
                            host.getString(R.string.addedit_added_to_ledger),
                            host.getString(R.string.addedit_undo)
                        )
                    ) {
                        host.lifecycleScope.launch {
                            repository.softDeleteIfNewer(
                                DeleteSyncUpdate(effect.transactionId, System.currentTimeMillis())
                            )
                        }
                    }
                }
            }
            is AddTransactionEffect.ValidationError -> showAnchoredSnackbar(effect.messageResId)
            AddTransactionEffect.SaveFailed -> showAnchoredSnackbar(R.string.addedit_save_failed)
        }
    }
}
