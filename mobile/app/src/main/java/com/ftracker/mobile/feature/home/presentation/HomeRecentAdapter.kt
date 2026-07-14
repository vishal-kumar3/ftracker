package com.ftracker.mobile.feature.home.presentation

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.databinding.ItemHomeRecentBinding
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import java.text.DateFormat
import java.util.Date

class HomeRecentAdapter : ListAdapter<TransactionInboxItem, HomeRecentAdapter.RecentViewHolder>(
    DiffCallback
) {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecentViewHolder {
        val binding: ItemHomeRecentBinding = ItemHomeRecentBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return RecentViewHolder(binding)
    }

    override fun onBindViewHolder(holder: RecentViewHolder, position: Int): Unit {
        holder.bind(getItem(position))
    }

    class RecentViewHolder(
        private val binding: ItemHomeRecentBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: TransactionInboxItem): Unit {
            val merchant: String = item.merchantName?.takeIf { value -> value.isNotBlank() }
                ?: item.title.ifBlank { binding.root.context.getString(R.string.accounts_digits_unknown) }
            binding.merchantText.text = merchant
            val amountMinor: Long? = item.amountMinor
            if (amountMinor == null || !item.hasParsedTransaction) {
                binding.amountText.text = binding.root.context.getString(R.string.notification_unparsed)
                binding.amountText.setTextColor(
                    ContextCompat.getColor(binding.root.context, R.color.brand_on_surface_variant)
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
            val time: String = DateFormat.getDateTimeInstance(
                DateFormat.SHORT,
                DateFormat.SHORT
            ).format(Date(item.postedAtEpochMs))
            val status: String = when {
                !item.hasParsedTransaction ->
                    binding.root.context.getString(R.string.notification_unparsed)
                item.isReviewed ->
                    binding.root.context.getString(R.string.notification_approved)
                else ->
                    binding.root.context.getString(R.string.notification_pending_review)
            }
            binding.metaText.text = "$time · $status"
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
