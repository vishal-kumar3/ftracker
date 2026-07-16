package com.ftracker.mobile.feature.notifications.presentation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ftracker.mobile.MainActivity
import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.databinding.DialogEditTransactionBinding
import com.ftracker.mobile.databinding.FragmentNotificationsBinding
import com.ftracker.mobile.feature.transactions.domain.TransactionCandidateUpdate
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneOffset

class NotificationsFragment : Fragment() {
    private var binding: FragmentNotificationsBinding? = null
    private val viewModel: NotificationsViewModel by viewModels()
    private var pendingExportIncludesUnmatchedAlerts: Boolean = false
    private val createCsvDocument: ActivityResultLauncher<String> = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            viewModel.onEvent(
                NotificationsEvent.ExportCsv(
                    uri = uri,
                    includeUnmatchedAlerts = pendingExportIncludesUnmatchedAlerts
                )
            )
        }
    }
    private val adapter: NotificationsAdapter = NotificationsAdapter(
        onApprove = { transactionId ->
            viewModel.onEvent(NotificationsEvent.Approve(transactionId))
        },
        onEdit = { item -> showEditDialog(item) },
        onReject = { transactionId ->
            viewModel.onEvent(NotificationsEvent.Reject(transactionId))
        },
        onActionHaptic = { view ->
            HapticFeedbacks.performConfirm(view)
        }
    )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentNotificationsBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentNotificationsBinding = binding!!
        viewBinding.notificationsList.adapter = adapter
        viewBinding.emptyState.emptyStateTitle.setText(R.string.notifications_empty_title)
        viewBinding.emptyState.emptyStateBody.setText(R.string.notifications_empty_body)
        viewBinding.emptyState.emptyStateAction.isVisible = false
        viewBinding.enableListenerButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            showListenerTrustDialog()
        }
        viewBinding.inboxToolbar.setOnMenuItemClickListener { menuItem ->
            if (menuItem.itemId == R.id.action_export_csv) {
                showExportConfirmation()
                true
            } else {
                false
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state ->
                        render(state)
                    }
                }
                launch {
                    viewModel.effects.collect { effect ->
                        handleEffect(effect)
                    }
                }
            }
        }
    }

    override fun onResume(): Unit {
        super.onResume()
        viewModel.onEvent(NotificationsEvent.RefreshListenerStatus)
    }

    override fun onDestroyView(): Unit {
        binding = null
        super.onDestroyView()
    }

    private fun render(state: NotificationsUiState): Unit {
        val viewBinding: FragmentNotificationsBinding = binding ?: return
        viewBinding.listenerStatusText.setText(
            if (state.isListenerEnabled) {
                R.string.listener_enabled
            } else {
                R.string.listener_disabled
            }
        )
        viewBinding.enableListenerButton.isVisible = !state.isListenerEnabled
        val isEmpty: Boolean = state.items.isEmpty()
        viewBinding.emptyState.root.isVisible = isEmpty
        viewBinding.emptyState.emptyStateAction.isVisible = false
        viewBinding.notificationsList.isVisible = !isEmpty
        viewBinding.inboxToolbar.menu.findItem(R.id.action_export_csv)?.isEnabled = !state.isExporting
        adapter.submitList(state.items)
        val pendingCount: Int = state.items.count { item ->
            item.hasParsedTransaction && !item.isReviewed
        }
        (activity as? MainActivity)?.updateInboxBadge(pendingCount)
    }

    private fun handleEffect(effect: NotificationsEffect): Unit {
        when (effect) {
            is NotificationsEffect.OpenIntent -> startActivity(effect.intent)
            is NotificationsEffect.ShowMessage -> showSnackbar(getString(effect.messageResId))
            is NotificationsEffect.ShowQuantityMessage -> showSnackbar(
                resources.getQuantityString(effect.messageResId, effect.quantity, effect.quantity)
            )
        }
    }

    private fun showListenerTrustDialog(): Unit {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.listener_trust_title)
            .setMessage(R.string.listener_trust_body)
            .setNegativeButton(R.string.listener_trust_cancel, null)
            .setPositiveButton(R.string.listener_trust_continue) { _, _ ->
                viewModel.onEvent(NotificationsEvent.OpenListenerSettings)
            }
            .show()
    }

    private fun showExportConfirmation(): Unit {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.export_csv_confirm_title)
            .setMessage(R.string.export_csv_confirm_reviewed_only)
            .setNegativeButton(R.string.export_csv_cancel, null)
            .setNeutralButton(R.string.export_csv_include_raw) { _, _ ->
                pendingExportIncludesUnmatchedAlerts = true
                createCsvDocument.launch(createExportFileName())
            }
            .setPositiveButton(R.string.export_csv_reviewed_only) { _, _ ->
                pendingExportIncludesUnmatchedAlerts = false
                createCsvDocument.launch(createExportFileName())
            }
            .show()
    }

    private fun showSnackbar(message: String): Unit {
        val viewBinding: FragmentNotificationsBinding = binding ?: return
        Snackbar.make(viewBinding.root, message, Snackbar.LENGTH_LONG).show()
    }

    private fun createExportFileName(): String {
        val today: LocalDate = LocalDate.now(ZoneOffset.UTC)
        return "ftracker-ledger-$today.csv"
    }

    private fun showEditDialog(item: TransactionInboxItem): Unit {
        val transactionId: String = item.transactionId ?: return
        val dialogBinding: DialogEditTransactionBinding = DialogEditTransactionBinding.inflate(
            layoutInflater
        )
        dialogBinding.amountInput.setText(
            item.amountMinor?.let { value ->
                BigDecimal(value).divide(MINOR_UNIT_MULTIPLIER).toPlainString()
            }.orEmpty()
        )
        dialogBinding.merchantInput.setText(item.merchantName.orEmpty())
        dialogBinding.typeInput.setText(formatTypeLabel(item.type))
        dialogBinding.channelInput.setText(item.channel?.name.orEmpty())
        dialogBinding.instrumentInput.setText(item.instrumentLastDigits.orEmpty())
        val accounts = viewModel.uiState.value.accounts
        val accountLabels: List<String> = listOf("(none)") + accounts.map { account ->
            account.displayName
        }
        val accountAdapter = android.widget.ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            accountLabels
        )
        dialogBinding.accountSpinner.adapter = accountAdapter
        val selectedAccountIndex: Int = accounts.indexOfFirst { account ->
            account.id == item.accountId
        }.let { index -> if (index >= 0) index + 1 else 0 }
        dialogBinding.accountSpinner.setSelection(selectedAccountIndex)
        dialogBinding.transferCounterpartySpinner.adapter = accountAdapter
        val selectedCounterpartyIndex: Int = accounts.indexOfFirst { account ->
            account.id == item.transferCounterpartyAccountId
        }.let { index -> if (index >= 0) index + 1 else 0 }
        dialogBinding.transferCounterpartySpinner.setSelection(selectedCounterpartyIndex)
        val dialog: AlertDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.edit_transaction_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.edit_save, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val accountPosition: Int = dialogBinding.accountSpinner.selectedItemPosition
                val accountId: String? = if (accountPosition <= 0) {
                    null
                } else {
                    accounts.getOrNull(accountPosition - 1)?.id
                }
                val counterpartyPosition: Int =
                    dialogBinding.transferCounterpartySpinner.selectedItemPosition
                val transferCounterpartyAccountId: String? = if (counterpartyPosition <= 0) {
                    null
                } else {
                    accounts.getOrNull(counterpartyPosition - 1)?.id
                }
                val update: TransactionCandidateUpdate? = validateEdit(
                    transactionId = transactionId,
                    amountText = dialogBinding.amountInput.text?.toString().orEmpty(),
                    merchantText = dialogBinding.merchantInput.text?.toString().orEmpty(),
                    typeText = dialogBinding.typeInput.text?.toString().orEmpty(),
                    channelText = dialogBinding.channelInput.text?.toString().orEmpty(),
                    instrumentText = dialogBinding.instrumentInput.text?.toString().orEmpty(),
                    accountId = accountId,
                    transferCounterpartyAccountId = transferCounterpartyAccountId,
                    dialogBinding = dialogBinding
                )
                if (update != null) {
                    HapticFeedbacks.performConfirm(dialog.getButton(AlertDialog.BUTTON_POSITIVE))
                    viewModel.onEvent(NotificationsEvent.EditAndApprove(update))
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun validateEdit(
        transactionId: String,
        amountText: String,
        merchantText: String,
        typeText: String,
        channelText: String,
        instrumentText: String,
        accountId: String?,
        transferCounterpartyAccountId: String?,
        dialogBinding: DialogEditTransactionBinding
    ): TransactionCandidateUpdate? {
        dialogBinding.amountInput.error = null
        dialogBinding.typeInput.error = null
        dialogBinding.channelInput.error = null
        dialogBinding.instrumentInput.error = null
        val amountMinor: Long? = parseAmountMinor(amountText)
        if (amountMinor == null) {
            dialogBinding.amountInput.error = getString(R.string.edit_amount_error)
            return null
        }
        val type: TransactionType? = parseTransactionType(typeText)
        if (type == null) {
            dialogBinding.typeInput.error = getString(R.string.edit_type_error)
            return null
        }
        val channel: TransactionChannel? = runCatching {
            TransactionChannel.valueOf(channelText.trim().uppercase())
        }.getOrNull()
        if (channel == null) {
            dialogBinding.channelInput.error = getString(R.string.edit_channel_error)
            return null
        }
        val instrumentDigits: String? = instrumentText.trim().ifBlank { null }
        if (instrumentDigits != null && !INSTRUMENT_DIGITS.matches(instrumentDigits)) {
            dialogBinding.instrumentInput.error = getString(R.string.edit_instrument_error)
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
            transferCounterpartyAccountId = transferCounterpartyAccountId
        )
    }

    private fun formatTypeLabel(type: TransactionType?): String {
        return when (type) {
            TransactionType.DEBIT -> getString(R.string.type_debit)
            TransactionType.CREDIT -> getString(R.string.type_credit)
            TransactionType.TRANSFER -> getString(R.string.type_transfer)
            null -> ""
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

    private companion object {
        private val MINOR_UNIT_MULTIPLIER: BigDecimal = BigDecimal("100")
        private val INSTRUMENT_DIGITS: Regex = Regex("^[0-9]{3,6}$")
    }
}
