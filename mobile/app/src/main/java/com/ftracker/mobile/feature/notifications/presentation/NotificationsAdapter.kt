package com.ftracker.mobile.feature.notifications.presentation

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.core.notifications.CapturedNotification
import com.ftracker.mobile.core.transactions.ParsedTransaction
import com.ftracker.mobile.databinding.ItemNotificationBinding
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Date
import java.util.Locale

class NotificationsAdapter : ListAdapter<CapturedNotification, NotificationsAdapter.NotificationViewHolder>(
    DiffCallback
) {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NotificationViewHolder {
        val binding: ItemNotificationBinding = ItemNotificationBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return NotificationViewHolder(binding)
    }

    override fun onBindViewHolder(holder: NotificationViewHolder, position: Int): Unit {
        holder.bind(getItem(position))
    }

    class NotificationViewHolder(
        private val binding: ItemNotificationBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: CapturedNotification): Unit {
            binding.packageText.text = item.packageName
            binding.titleText.text = item.title.ifBlank { "—" }
            binding.bodyText.text = item.text.ifBlank { "—" }
            binding.parsedText.text = item.parsedTransaction?.let { transaction -> formatTransaction(transaction) }
                ?: binding.root.context.getString(R.string.notification_unparsed)
            binding.timeText.text = DateFormat.getDateTimeInstance(
                DateFormat.SHORT,
                DateFormat.MEDIUM
            ).format(Date(item.postedAtEpochMs))
        }

        private fun formatTransaction(transaction: ParsedTransaction): String {
            val amount: String = formatAmount(transaction)
            val merchant: String = transaction.merchantName?.let { value -> " • $value" }.orEmpty()
            val account: String = transaction.instrument.lastDigits?.let { value -> " • **$value" }.orEmpty()
            return "${transaction.type} $amount • ${transaction.channel}$merchant$account • ${transaction.confidence}"
        }

        private fun formatAmount(transaction: ParsedTransaction): String {
            val formatter: NumberFormat = NumberFormat.getCurrencyInstance(Locale("en", "IN"))
            formatter.currency = Currency.getInstance(transaction.currencyCode)
            return formatter.format(transaction.amountMinor.toDouble() / MINOR_UNIT_DIVISOR)
        }

        private companion object {
            private const val MINOR_UNIT_DIVISOR: Double = 100.0
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<CapturedNotification>() {
        override fun areItemsTheSame(
            oldItem: CapturedNotification,
            newItem: CapturedNotification
        ): Boolean {
            return oldItem.key == newItem.key && oldItem.postedAtEpochMs == newItem.postedAtEpochMs
        }

        override fun areContentsTheSame(
            oldItem: CapturedNotification,
            newItem: CapturedNotification
        ): Boolean {
            return oldItem == newItem
        }
    }
}
