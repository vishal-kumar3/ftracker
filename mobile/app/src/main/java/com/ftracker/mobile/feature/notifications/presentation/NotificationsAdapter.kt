package com.ftracker.mobile.feature.notifications.presentation

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.databinding.ItemNotificationBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.home.presentation.HomeMoney
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.transactions.presentation.OwnTransfers
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

internal const val INBOX_LARGE_FONT_SCALE: Float = 1.3f

class NotificationsAdapter(
    private val onApprove: (String) -> Unit,
    private val onEdit: (TransactionInboxItem) -> Unit,
    private val onReject: (String) -> Unit,
    private val onDismiss: (String) -> Unit,
    private val onTeach: (String) -> Unit,
    private val onToggleSelection: (String) -> Unit,
    private val onWhichAccount: (TransactionInboxItem) -> Unit,
    private val onPayee: (TransactionInboxItem) -> Unit = {},
    private val onNotDuplicate: (String) -> Unit = {},
    private val onSameAsDuplicate: (String) -> Unit = {},
    private val onActionHaptic: (View) -> Unit = { },
    private val onShowMessage: (TransactionInboxItem) -> Unit = {},
    private val onOwnTransfer: (TransactionInboxItem) -> Unit = {},
    private val onNotTransfer: (TransactionInboxItem) -> Unit = {}
) : ListAdapter<TransactionInboxItem, NotificationsAdapter.NotificationViewHolder>(DiffCallback) {
    var isSelecting: Boolean = false
        private set
    var selectedAlertIds: Set<String> = emptySet()
        private set

    private var categoryLabels: Map<String, String> = emptyMap()
    private var accounts: Map<String, AccountEntity> = emptyMap()

    fun setAccounts(accountsById: Map<String, AccountEntity>): Unit {
        if (accounts != accountsById) {
            accounts = accountsById
            notifyDataSetChanged()
        }
    }

    fun setCategoryLabels(labels: Map<String, String>): Unit {
        if (categoryLabels != labels) {
            categoryLabels = labels
            notifyDataSetChanged()
        }
    }

    fun setSelectionState(isSelecting: Boolean, selectedAlertIds: Set<String>): Unit {
        val changed: Boolean = this.isSelecting != isSelecting || this.selectedAlertIds != selectedAlertIds
        this.isSelecting = isSelecting
        this.selectedAlertIds = selectedAlertIds
        if (changed) {
            notifyDataSetChanged()
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NotificationViewHolder {
        val binding: ItemNotificationBinding = ItemNotificationBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        if (parent.resources.configuration.fontScale >= INBOX_LARGE_FONT_SCALE) {
            stackForLargeText(binding)
        }
        return NotificationViewHolder(
            binding,
            onApprove,
            onEdit,
            onReject,
            onDismiss,
            onTeach,
            onToggleSelection,
            onWhichAccount,
            onPayee,
            onNotDuplicate,
            onSameAsDuplicate,
            onActionHaptic,
            onShowMessage,
            onOwnTransfer,
            onNotTransfer
        )
    }

    /** At large text the amount sits under the name and the actions stack, so neither is cut off. */
    private fun stackForLargeText(binding: ItemNotificationBinding): Unit {
        val gap: Int = binding.root.resources.getDimensionPixelSize(R.dimen.space_8)
        val merchant = binding.merchantText.layoutParams as ConstraintLayout.LayoutParams
        merchant.endToStart = ConstraintLayout.LayoutParams.UNSET
        merchant.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
        val amount = binding.amountText.layoutParams as ConstraintLayout.LayoutParams
        amount.topToBottom = R.id.merchantText
        amount.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
        amount.endToEnd = ConstraintLayout.LayoutParams.UNSET
        amount.startToStart = R.id.merchantText
        amount.marginStart = 0
        (binding.metaText.layoutParams as ConstraintLayout.LayoutParams).topToBottom = R.id.amountText
        listOf(binding.actionsRow, binding.duplicateActionsRow).forEach { row: LinearLayout ->
            row.orientation = LinearLayout.VERTICAL
            listOf(binding.approveButton, binding.sameSpendButton)
                .filter { button: View -> button.parent === row }
                .forEach { button: View ->
                    row.removeView(button)
                    row.addView(button, 0)
                }
            for (index in 0 until row.childCount) {
                val params = row.getChildAt(index).layoutParams as LinearLayout.LayoutParams
                params.width = ViewGroup.LayoutParams.MATCH_PARENT
                params.weight = 0f
                params.marginStart = 0
                params.topMargin = if (index == 0) 0 else gap
            }
        }
    }

    override fun onBindViewHolder(holder: NotificationViewHolder, position: Int): Unit {
        val item: TransactionInboxItem = getItem(position)
        holder.bind(
            item,
            isSelecting,
            selectedAlertIds,
            categoryLabels[item.alertId],
            accounts[item.accountId],
            item.transferCounterpartyAccountId?.let { id -> accounts[id] }
        )
    }

    class NotificationViewHolder(
        private val binding: ItemNotificationBinding,
        private val onApprove: (String) -> Unit,
        private val onEdit: (TransactionInboxItem) -> Unit,
        private val onReject: (String) -> Unit,
        private val onDismiss: (String) -> Unit,
        private val onTeach: (String) -> Unit,
        private val onToggleSelection: (String) -> Unit,
        private val onWhichAccount: (TransactionInboxItem) -> Unit,
        private val onPayee: (TransactionInboxItem) -> Unit,
        private val onNotDuplicate: (String) -> Unit,
        private val onSameAsDuplicate: (String) -> Unit,
        private val onActionHaptic: (View) -> Unit,
        private val onShowMessage: (TransactionInboxItem) -> Unit,
        private val onOwnTransfer: (TransactionInboxItem) -> Unit,
        private val onNotTransfer: (TransactionInboxItem) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(
            item: TransactionInboxItem,
            isSelecting: Boolean,
            selectedAlertIds: Set<String>,
            categoryLabel: String?,
            account: AccountEntity?,
            counterparty: AccountEntity?
        ): Unit {
            val isTransfer: Boolean = OwnTransfers.isTransfer(item)
            val bankCode: String? = item.sourceBankCode?.takeIf { value -> value.isNotBlank() }
            val showsBankMark: Boolean = account == null && bankCode != null
            binding.cardArt.isVisible = !showsBankMark
            binding.bankMark.isVisible = showsBankMark
            if (showsBankMark) {
                binding.bankMark.bind(bankCode)
            } else {
                binding.cardArt.setImageResource(inboxCardArt(account, item.sourceBankCode ?: item.sourcePackage))
            }
            val merchant: String = if (isTransfer) {
                OwnTransfers.title(binding.root.context, item.accountDisplayName, counterparty?.displayName)
            } else {
                item.merchantName?.takeIf { value -> value.isNotBlank() }
                    ?: item.title.ifBlank {
                        binding.root.context.getString(R.string.accounts_digits_unknown)
                    }
            }
            binding.merchantText.text = merchant
            val amountMinor: Long? = item.amountMinor
            if (amountMinor == null || !item.hasParsedTransaction) {
                binding.amountText.text =
                    binding.root.context.getString(R.string.notification_unparsed_amount)
                binding.amountText.setTextColor(
                    ContextCompat.getColor(
                        binding.root.context,
                        R.color.c_text_secondary
                    )
                )
            } else {
                val currencyCode: String = item.currencyCode ?: "INR"
                val amount: String = HomeMoney.format(amountMinor, currencyCode)
                binding.amountText.text = if (item.type == TransactionType.CREDIT) "+$amount" else amount
                binding.amountText.setTextColor(
                    ContextCompat.getColor(
                        binding.root.context,
                        if (isTransfer) R.color.c_text_primary else MoneyFormats.amountColorRes(item.type)
                    )
                )
            }
            binding.metaText.text = formatMeta(item, categoryLabel)
            binding.accountGuessText.text = formatAccountGuess(item)
            val isLowConfidence: Boolean = (item.confidence ?: 1.0) < LOW_CONFIDENCE_THRESHOLD
            binding.confidenceText.isVisible = isLowConfidence
            if (isLowConfidence) {
                binding.confidenceText.text = formatConfidence(item)
            }
            binding.statusChip.text = formatStatus(item)
            binding.statusChip.isVisible = !item.hasParsedTransaction || item.isPossibleDuplicate ||
                item.isReviewed || isLowConfidence
            binding.rawToggle.setOnClickListener { button ->
                onActionHaptic(button)
                onShowMessage(item)
            }
            binding.selectCheckBox.isVisible = isSelecting
            binding.selectCheckBox.isChecked = item.alertId in selectedAlertIds
            binding.selectCheckBox.setOnClickListener {
                onToggleSelection(item.alertId)
            }
            binding.actionsRow.isVisible = !isSelecting && !item.isPossibleDuplicate
            binding.duplicateActionsRow.isVisible = !isSelecting && item.isPossibleDuplicate
            binding.rawToggle.isVisible = !isSelecting
            val canReview: Boolean = item.transactionId != null && !item.isReviewed
            binding.dismissButton.isVisible = !canReview
            binding.teachButton.isVisible = !canReview && !item.hasParsedTransaction
            binding.approveButton.isVisible = canReview && !item.isPossibleDuplicate
            binding.editButton.isVisible = canReview && !item.isPossibleDuplicate
            binding.rejectButton.isVisible = canReview && !item.isPossibleDuplicate
            binding.twoSpendsButton.setOnClickListener { button ->
                onActionHaptic(button)
                item.transactionId?.let(onNotDuplicate)
            }
            binding.sameSpendButton.setOnClickListener { button ->
                onActionHaptic(button)
                item.transactionId?.let(onSameAsDuplicate)
            }
            val needsAccount: Boolean =
                !isSelecting && canReview && item.accountId == null &&
                    item.instrumentType == "CARD" && !item.instrumentLastDigits.isNullOrBlank()
            binding.whichAccountButton.isVisible = needsAccount
            binding.whichAccountButton.setOnClickListener { button ->
                onActionHaptic(button)
                onWhichAccount(item)
            }
            val isProposal: Boolean = OwnTransfers.isProposal(item)
            binding.ownTransferButton.isVisible = canReview && !item.isPossibleDuplicate && item.hasParsedTransaction &&
                (isProposal || (item.type == TransactionType.DEBIT && !isTransfer))
            binding.ownTransferButton.setText(
                if (isProposal) R.string.transfer_not_a_transfer else R.string.transfer_own_title
            )
            binding.ownTransferButton.setOnClickListener { button ->
                onActionHaptic(button)
                if (isProposal) onNotTransfer(item) else onOwnTransfer(item)
            }
            binding.merchantText.minHeight = binding.root.resources.getDimensionPixelSize(R.dimen.min_touch_target)
            binding.merchantText.setOnClickListener { button ->
                onActionHaptic(button)
                if (isSelecting) {
                    onToggleSelection(item.alertId)
                } else {
                    onPayee(item)
                }
            }
            binding.statusChip.contentDescription = if (item.isPossibleDuplicate) {
                binding.root.context.getString(
                    if (item.isDuplicateOfReviewed) {
                        R.string.notification_possible_duplicate_hint
                    } else {
                        R.string.notification_possible_duplicate_pending_hint
                    }
                )
            } else {
                binding.statusChip.text
            }
            val transactionId: String? = item.transactionId
            binding.approveButton.setOnClickListener { button ->
                onActionHaptic(button)
                if (transactionId != null) {
                    onApprove(transactionId)
                }
            }
            binding.editButton.setOnClickListener { button ->
                onActionHaptic(button)
                onEdit(item)
            }
            binding.rejectButton.setOnClickListener { button ->
                onActionHaptic(button)
                if (transactionId != null) {
                    onReject(transactionId)
                }
            }
            binding.teachButton.setOnClickListener { button ->
                onActionHaptic(button)
                onTeach(item.alertId)
            }
            binding.dismissButton.setOnClickListener { button ->
                onActionHaptic(button)
                onDismiss(item.alertId)
            }
            binding.root.setOnLongClickListener {
                onToggleSelection(item.alertId)
                true
            }
            binding.root.setOnClickListener {
                if (isSelecting) {
                    onToggleSelection(item.alertId)
                }
            }
        }

        private fun formatMeta(item: TransactionInboxItem, categoryLabel: String?): String {
            val context = binding.root.context
            val time: String = if (item.isTimeUnknown) {
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.occurredAtEpochMs))
            } else {
                InboxUiModels.timeLabel(item.occurredAtEpochMs, System.currentTimeMillis()) { id, args ->
                    context.getString(id, *args)
                }
            }
            val category: String? = when {
                OwnTransfers.isTransfer(item) -> context.getString(R.string.transfer_kind_label)
                else -> categoryLabel
                    ?: context.getString(R.string.inbox_s8_no_category)
                        .takeIf { item.hasParsedTransaction && item.type == TransactionType.DEBIT }
            }
            return if (category == null) {
                time
            } else {
                context.getString(R.string.inbox_s8_list_meta, category, time.replaceFirstChar { it.lowercase() })
            }
        }

        private fun formatAccountGuess(item: TransactionInboxItem): String {
            val accountLabel: String? = item.accountDisplayName
                ?: item.instrumentLastDigits?.let { digits ->
                    binding.root.context.getString(R.string.accounts_digits_masked, digits)
                }
            return if (accountLabel.isNullOrBlank()) {
                binding.root.context.getString(R.string.inbox_account_unknown)
            } else {
                accountLabel
            }
        }

        private fun formatConfidence(item: TransactionInboxItem): String {
            val confidence: Double = item.confidence ?: return binding.root.context.getString(
                R.string.inbox_confidence_unknown
            )
            val percent: String = NumberFormat.getPercentInstance().format(confidence)
            return binding.root.context.getString(R.string.inbox_confidence_format, percent)
        }

        private fun formatStatus(item: TransactionInboxItem): String {
            if (!item.hasParsedTransaction) {
                return binding.root.context.getString(R.string.notification_unparsed)
            }
            if (item.isPossibleDuplicate) {
                return binding.root.context.getString(R.string.notification_possible_duplicate)
            }
            if (!item.isReviewed && (item.confidence ?: 1.0) < LOW_CONFIDENCE_THRESHOLD) {
                return binding.root.context.getString(R.string.notification_low_confidence)
            }
            return if (item.isReviewed) {
                binding.root.context.getString(R.string.notification_approved)
            } else {
                binding.root.context.getString(R.string.notification_pending_review)
            }
        }

        private companion object {
            private const val LOW_CONFIDENCE_THRESHOLD: Double = 0.70
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<TransactionInboxItem>() {
        override fun areItemsTheSame(
            oldItem: TransactionInboxItem,
            newItem: TransactionInboxItem
        ): Boolean {
            return oldItem.alertId == newItem.alertId
        }

        override fun areContentsTheSame(
            oldItem: TransactionInboxItem,
            newItem: TransactionInboxItem
        ): Boolean {
            return oldItem == newItem
        }
    }
}
