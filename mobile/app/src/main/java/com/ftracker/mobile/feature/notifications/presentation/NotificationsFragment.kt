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
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.PermissionPrompts
import com.ftracker.mobile.databinding.FragmentNotificationsBinding
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.presentation.EditTransactionDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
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
        onDismiss = { alertId ->
            viewModel.onEvent(NotificationsEvent.Dismiss(alertId))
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
        viewBinding.emptyState.emptyStateAction.setText(R.string.home_enable_capture)
        viewBinding.emptyState.emptyStateAction.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            showListenerTrustDialog()
        }
        viewBinding.enableListenerButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            showListenerTrustDialog()
        }
        viewBinding.inboxToolbar.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.action_clear_inbox -> {
                    showClearInboxConfirmation()
                    true
                }
                R.id.action_export_csv -> {
                    showExportConfirmation()
                    true
                }
                else -> false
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
        if (isEmpty && !state.isListenerEnabled) {
            viewBinding.emptyState.emptyStateTitle.setText(
                R.string.notifications_empty_capture_off_title
            )
            viewBinding.emptyState.emptyStateBody.setText(
                R.string.notifications_empty_capture_off_body
            )
            viewBinding.emptyState.emptyStateAction.isVisible = true
        } else if (isEmpty) {
            viewBinding.emptyState.emptyStateTitle.setText(R.string.notifications_empty_title)
            viewBinding.emptyState.emptyStateBody.setText(R.string.notifications_empty_body)
            viewBinding.emptyState.emptyStateAction.isVisible = false
        }
        viewBinding.notificationsList.isVisible = !isEmpty
        viewBinding.inboxToolbar.menu.findItem(R.id.action_export_csv)?.isEnabled = !state.isExporting
        viewBinding.inboxToolbar.menu.findItem(R.id.action_clear_inbox)?.isEnabled =
            !state.isExporting && state.items.isNotEmpty()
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
            is NotificationsEffect.OfferUndo -> showUndoSnackbar(effect)
        }
    }

    private fun showListenerTrustDialog(): Unit {
        PermissionPrompts.showRationale(
            fragment = this,
            titleResId = R.string.listener_trust_title,
            bodyResId = R.string.listener_trust_body,
            continueResId = R.string.listener_trust_continue,
            cancelResId = R.string.listener_trust_cancel,
            onContinue = { viewModel.onEvent(NotificationsEvent.OpenListenerSettings) }
        )
    }

    private fun showClearInboxConfirmation(): Unit {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.clear_inbox_title)
            .setMessage(R.string.clear_inbox_message)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.clear_inbox_confirm) { dialogInterface, _ ->
                HapticFeedbacks.performConfirm(
                    (dialogInterface as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE)
                )
                viewModel.onEvent(NotificationsEvent.ClearInbox)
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

    private fun showUndoSnackbar(effect: NotificationsEffect.OfferUndo): Unit {
        val viewBinding: FragmentNotificationsBinding = binding ?: return
        Snackbar.make(viewBinding.root, effect.messageResId, Snackbar.LENGTH_LONG)
            .setAction(R.string.action_undo) {
                viewModel.onEvent(NotificationsEvent.Undo(effect.undo))
            }
            .show()
    }

    private fun createExportFileName(): String {
        val today: LocalDate = LocalDate.now(ZoneOffset.UTC)
        return "ftracker-ledger-$today.csv"
    }

    private fun showEditDialog(item: TransactionInboxItem): Unit {
        EditTransactionDialog.show(
            fragment = this,
            item = item,
            accounts = viewModel.uiState.value.accounts,
            onSave = { update ->
                viewModel.onEvent(NotificationsEvent.EditAndApprove(update))
            }
        )
    }
}
