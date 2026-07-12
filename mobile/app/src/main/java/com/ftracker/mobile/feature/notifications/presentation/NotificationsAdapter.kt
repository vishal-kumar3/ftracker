package com.ftracker.mobile.feature.notifications.presentation

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionChannel
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.databinding.ItemNotificationBinding
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Date
import java.util.Locale

class NotificationsAdapter(
    private val onApprove: (String) -> Unit,
    private val onEdit: (TransactionInboxItem) -> Unit,
    private val onReject: (String) -> Unit
) : ListAdapter<TransactionInboxItem, NotificationsAdapter.NotificationViewHolder>(DiffCallback) {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NotificationViewHolder {
        val binding: ItemNotificationBinding = ItemNotificationBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return NotificationViewHolder(binding, onApprove, onEdit, onReject)
    }

    override fun onBindViewHolder(holder: NotificationViewHolder, position: Int): Unit {
        holder.bind(getItem(position))
    }

    class NotificationViewHolder(
        private val binding: ItemNotificationBinding,
        private val onApprove: (String) -> Unit,
        private val onEdit: (TransactionInboxItem) -> Unit,
        private val onReject: (String) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: TransactionInboxItem): Unit {
            binding.packageText.text = item.sourcePackage
            binding.titleText.text = item.title.ifBlank { "—" }
            binding.bodyText.text = item.text.ifBlank { "—" }
            binding.parsedText.text = formatParsedSummary(item)
            binding.statusText.text = formatStatus(item)
            binding.timeText.text = DateFormat.getDateTimeInstance(
                DateFormat.SHORT,
                DateFormat.MEDIUM
            ).format(Date(item.postedAtEpochMs))
            val canReview: Boolean = item.transactionId != null && !item.isReviewed
            binding.actionsRow.isVisible = canReview
            val transactionId: String? = item.transactionId
            binding.approveButton.setOnClickListener {
                if (transactionId != null) {
                    onApprove(transactionId)
                }
            }
            binding.editButton.setOnClickListener {
                onEdit(item)
            }
            binding.rejectButton.setOnClickListener {
                if (transactionId != null) {
                    onReject(transactionId)
                }
            }
        }

        private fun formatParsedSummary(item: TransactionInboxItem): String {
            val amountMinor: Long = item.amountMinor ?: return binding.root.context.getString(
                R.string.notification_unparsed
            )
            val type: TransactionType = item.type ?: return binding.root.context.getString(
                R.string.notification_unparsed
            )
            val channel: TransactionChannel = item.channel ?: TransactionChannel.UNKNOWN
            val currencyCode: String = item.currencyCode ?: "INR"
            val amount: String = formatAmount(amountMinor, currencyCode)
            val merchant: String = item.merchantName?.let { value -> " • $value" }.orEmpty()
            val account: String = item.instrumentLastDigits?.let { value -> " • **$value" }.orEmpty()
            val confidence: String = item.confidence?.let { value -> " • $value" }.orEmpty()
            return "$type $amount • $channel$merchant$account$confidence"
        }

        private fun formatStatus(item: TransactionInboxItem): String {
            if (!item.hasParsedTransaction) {
                return binding.root.context.getString(R.string.notification_unparsed)
            }
            val parts: MutableList<String> = mutableListOf()
            if (item.isReviewed) {
                parts.add(binding.root.context.getString(R.string.notification_approved))
            } else {
                parts.add(binding.root.context.getString(R.string.notification_pending_review))
            }
            if (item.isPossibleDuplicate) {
                parts.add(binding.root.context.getString(R.string.notification_possible_duplicate))
            }
            return parts.joinToString(separator = " • ")
        }

        private fun formatAmount(amountMinor: Long, currencyCode: String): String {
            val formatter: NumberFormat = NumberFormat.getCurrencyInstance(Locale("en", "IN"))
            formatter.currency = Currency.getInstance(currencyCode)
            return formatter.format(amountMinor.toDouble() / MINOR_UNIT_DIVISOR)
        }

        private companion object {
            private const val MINOR_UNIT_DIVISOR: Double = 100.0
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
