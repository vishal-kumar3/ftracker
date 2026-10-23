package com.ftracker.mobile.feature.home.presentation

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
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
            val context: android.content.Context = binding.root.context
            val category: String? = item.categoryId?.let { id: String -> categoryLabel(id) }
            val date: String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.postedAtEpochMs))
            binding.recentRow.bind(
                HomeUiModels.recentRow(
                    item = item,
                    categoryLabel = category,
                    dateLabel = date,
                    cardRepaymentTitle = context.getString(R.string.home_kind_card_repayment),
                    moneyInTitle = context.getString(R.string.inbox_meta_money_in),
                    spendTitle = context.getString(R.string.home_kind_spend),
                    unparsedAmountLabel = context.getString(R.string.home_unparsed_amount)
                )
            )
            binding.recentRow.setOnClickListener { onItemClick(item) }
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
