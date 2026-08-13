package com.ftracker.mobile.feature.notifications.presentation

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.databinding.ItemNotificationBinding
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

class NotificationsAdapter(
    private val onApprove: (String) -> Unit,
    private val onEdit: (TransactionInboxItem) -> Unit,
    private val onReject: (String) -> Unit,
    private val onDismiss: (String) -> Unit,
    private val onToggleSelection: (String) -> Unit,
    private val onActionHaptic: (View) -> Unit = { }
) : ListAdapter<TransactionInboxItem, NotificationsAdapter.NotificationViewHolder>(DiffCallback) {
    var isSelecting: Boolean = false
        private set
    var selectedAlertIds: Set<String> = emptySet()
        private set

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
        return NotificationViewHolder(
            binding,
            onApprove,
            onEdit,
            onReject,
            onDismiss,
            onToggleSelection,
            onActionHaptic
        )
    }

    override fun onBindViewHolder(holder: NotificationViewHolder, position: Int): Unit {
        holder.bind(getItem(position), isSelecting, selectedAlertIds)
    }

    class NotificationViewHolder(
        private val binding: ItemNotificationBinding,
        private val onApprove: (String) -> Unit,
        private val onEdit: (TransactionInboxItem) -> Unit,
        private val onReject: (String) -> Unit,
        private val onDismiss: (String) -> Unit,
        private val onToggleSelection: (String) -> Unit,
        private val onActionHaptic: (View) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(
            item: TransactionInboxItem,
            isSelecting: Boolean,
            selectedAlertIds: Set<String>
        ): Unit {
            val merchant: String = item.merchantName?.takeIf { value -> value.isNotBlank() }
                ?: item.title.ifBlank {
                    binding.root.context.getString(R.string.accounts_digits_unknown)
                }
            binding.merchantText.text = merchant
            val amountMinor: Long? = item.amountMinor
            if (amountMinor == null || !item.hasParsedTransaction) {
                binding.amountText.text =
                    binding.root.context.getString(R.string.notification_unparsed_amount)
                binding.amountText.setTextColor(
                    ContextCompat.getColor(
                        binding.root.context,
                        R.color.brand_on_surface_variant
                    )
                )
            } else {
                val currencyCode: String = item.currencyCode ?: "INR"
                binding.amountText.text = MoneyFormats.formatSignedAmount(
                    amountMinor = amountMinor,
                    currencyCode = currencyCode,
                    type = item.type
                )
                binding.amountText.setTextColor(
                    ContextCompat.getColor(
                        binding.root.context,
                        MoneyFormats.amountColorRes(item.type)
                    )
                )
            }
            binding.metaText.text = formatMeta(item)
            binding.accountGuessText.text = formatAccountGuess(item)
            binding.confidenceText.text = formatConfidence(item)
            binding.statusChip.text = formatStatus(item)
            binding.rawBodyText.text = formatRawAlert(item)
            binding.rawBodyText.isVisible = false
            binding.rawToggle.setText(R.string.show_alert_details)
            binding.rawToggle.setOnClickListener {
                val expanded: Boolean = !binding.rawBodyText.isVisible
                binding.rawBodyText.isVisible = expanded
                binding.rawToggle.setText(
                    if (expanded) {
                        R.string.hide_alert_details
                    } else {
                        R.string.show_alert_details
                    }
                )
            }
            binding.selectCheckBox.isVisible = isSelecting
            binding.selectCheckBox.isChecked = item.alertId in selectedAlertIds
            binding.actionsRow.isVisible = !isSelecting
            binding.rawToggle.isVisible = !isSelecting
            val canReview: Boolean = item.transactionId != null && !item.isReviewed
            binding.approveButton.isVisible = canReview
            binding.editButton.isVisible = canReview
            binding.rejectButton.isVisible = canReview
            binding.dismissButton.isVisible = true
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

        private fun formatMeta(item: TransactionInboxItem): String {
            val time: String = DateFormat.getDateTimeInstance(
                DateFormat.SHORT,
                DateFormat.SHORT
            ).format(Date(item.postedAtEpochMs))
            val channel: String = item.channel?.name ?: TransactionChannel.UNKNOWN.name
            val digits: String? = item.instrumentLastDigits
            return if (digits.isNullOrBlank()) {
                binding.root.context.getString(R.string.inbox_meta_no_account, time, channel)
            } else {
                binding.root.context.getString(
                    R.string.inbox_meta_format,
                    time,
                    binding.root.context.getString(R.string.accounts_digits_masked, digits),
                    channel
                )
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
                binding.root.context.getString(R.string.inbox_account_guess_format, accountLabel)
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

        private fun formatRawAlert(item: TransactionInboxItem): String {
            val title: String = item.title.ifBlank {
                binding.root.context.getString(R.string.accounts_digits_unknown)
            }
            val body: String = item.text.ifBlank {
                binding.root.context.getString(R.string.accounts_digits_unknown)
            }
            val detailPrefix: String = if (!item.hasParsedTransaction) {
                binding.root.context.getString(R.string.notification_unparsed_detail) + "\n"
            } else {
                ""
            }
            return "$detailPrefix${item.sourcePackage}\n$title\n$body"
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
