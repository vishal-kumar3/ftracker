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
import com.ftracker.mobile.feature.transactions.domain.LedgerCategories
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import java.text.DateFormat
import java.util.Date

class HomeRecentAdapter(
    private val onItemClick: (TransactionInboxItem) -> Unit
) : ListAdapter<TransactionInboxItem, HomeRecentAdapter.RecentViewHolder>(
    DiffCallback
) {
    private var categoryLabels: Map<String, String> = emptyMap()

    fun submit(
        items: List<TransactionInboxItem>,
        labels: Map<String, String>
    ): Unit {
        val labelsChanged: Boolean = categoryLabels != labels
        categoryLabels = labels
        submitList(items) {
            if (labelsChanged) {
                notifyDataSetChanged()
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecentViewHolder {
        val binding: ItemHomeRecentBinding = ItemHomeRecentBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return RecentViewHolder(binding, onItemClick) { id ->
            categoryLabels[id] ?: LedgerCategories.label(id)
        }
    }

    override fun onBindViewHolder(holder: RecentViewHolder, position: Int): Unit {
        holder.bind(getItem(position))
    }

    class RecentViewHolder(
        private val binding: ItemHomeRecentBinding,
        private val onItemClick: (TransactionInboxItem) -> Unit,
        private val categoryLabel: (String) -> String
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: TransactionInboxItem): Unit {
            val merchant: String = item.merchantName?.takeIf { value -> value.isNotBlank() }
                ?: item.title.ifBlank { binding.root.context.getString(R.string.accounts_digits_unknown) }
            binding.merchantText.text = merchant
            val amountMinor: Long? = item.amountMinor
            val amountLabel: String
            if (amountMinor == null || !item.hasParsedTransaction) {
                amountLabel = binding.root.context.getString(R.string.notification_unparsed_amount)
                binding.amountText.text = amountLabel
                binding.amountText.setTextColor(
                    ContextCompat.getColor(binding.root.context, R.color.brand_on_surface_variant)
                )
            } else {
                val currencyCode: String = item.currencyCode ?: "INR"
                amountLabel = MoneyFormats.formatSignedAmount(
                    amountMinor = amountMinor,
                    currencyCode = currencyCode,
                    type = item.type
                )
                binding.amountText.text = amountLabel
                binding.amountText.setTextColor(
                    ContextCompat.getColor(
                        binding.root.context,
                        MoneyFormats.amountColorRes(item.type)
                    )
                )
            }
            val time: String = DateFormat.getDateInstance(DateFormat.MEDIUM)
                .format(Date(item.postedAtEpochMs))
            val category: String? = item.categoryId?.let { id -> categoryLabel(id) }
            binding.metaText.text = listOfNotNull(category, time).joinToString(" · ")
            binding.root.contentDescription = listOfNotNull(merchant, amountLabel, category).joinToString(", ")
            binding.root.setOnClickListener { onItemClick(item) }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<TransactionInboxItem>() {
        override fun areItemsTheSame(
            oldItem: TransactionInboxItem,
            newItem: TransactionInboxItem
        ): Boolean {
            return oldItem.transactionId == newItem.transactionId
        }

        override fun areContentsTheSame(
            oldItem: TransactionInboxItem,
            newItem: TransactionInboxItem
        ): Boolean {
            return oldItem == newItem
        }
    }
}
