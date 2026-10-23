package com.ftracker.mobile.feature.accounts.presentation

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.databinding.ItemHomeRecentBinding
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.LedgerCategories
import java.text.DateFormat
import java.util.Date

class CardDetailActivityAdapter :
    ListAdapter<TransactionEntity, CardDetailActivityAdapter.Holder>(Diff) {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding: ItemHomeRecentBinding = ItemHomeRecentBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        binding.root.isClickable = false
        binding.root.isFocusable = false
        binding.root.foreground = null
        return Holder(binding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int): Unit {
        holder.bind(getItem(position))
    }

    class Holder(
        private val binding: ItemHomeRecentBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: TransactionEntity): Unit {
            binding.merchantText.text = row.merchantName
                ?: row.categoryId?.let { id -> LedgerCategories.label(id) }
                ?: binding.root.context.getString(com.ftracker.mobile.R.string.accounts_digits_unknown)
            val type: TransactionType? = runCatching { TransactionType.valueOf(row.type) }.getOrNull()
            binding.amountText.text = MoneyFormats.formatSignedAmount(
                amountMinor = row.amountMinor,
                currencyCode = row.currencyCode,
                type = type
            )
            binding.amountText.setTextColor(
                ContextCompat.getColor(
                    binding.root.context,
                    MoneyFormats.amountColorRes(type)
                )
            )
            val whenLabel: String = DateFormat.getDateInstance(DateFormat.MEDIUM)
                .format(Date(row.occurredAtEpochMs))
            binding.metaText.text = listOfNotNull(row.channel, whenLabel).joinToString(" · ")
        }
    }

    private object Diff : DiffUtil.ItemCallback<TransactionEntity>() {
        override fun areItemsTheSame(
            oldItem: TransactionEntity,
            newItem: TransactionEntity
        ): Boolean = oldItem.id == newItem.id

        override fun areContentsTheSame(
            oldItem: TransactionEntity,
            newItem: TransactionEntity
        ): Boolean = oldItem == newItem
    }
}
