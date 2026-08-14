package com.ftracker.mobile.feature.accounts.presentation

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.databinding.ItemCardStatementBinding
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import java.text.DateFormat
import java.util.Date

class CardDetailStatementsAdapter :
    ListAdapter<CardStatementEntity, CardDetailStatementsAdapter.Holder>(Diff) {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        return Holder(
            ItemCardStatementBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )
    }

    override fun onBindViewHolder(holder: Holder, position: Int): Unit {
        holder.bind(getItem(position))
    }

    class Holder(
        private val binding: ItemCardStatementBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: CardStatementEntity): Unit {
            val outstanding: Long = (row.totalDueMinor - row.paidMinor).coerceAtLeast(0L)
            binding.statementAmountText.text = MoneyFormats.formatAbsolute(outstanding, "INR")
            val dateEpochMs: Long = row.statementDateEpochMs ?: row.dueDateEpochMs
            val dateLabel: String = DateFormat.getDateInstance(DateFormat.MEDIUM)
                .format(Date(dateEpochMs))
            val minLabel: String = row.minimumDueMinor?.let { minDue ->
                MoneyFormats.formatAbsolute(minDue, "INR")
            } ?: binding.root.context.getString(R.string.accounts_digits_unknown)
            binding.statementMetaText.text = binding.root.context.getString(
                R.string.card_detail_statement_meta,
                dateLabel,
                MoneyFormats.formatAbsolute(row.totalDueMinor, "INR"),
                minLabel,
                MoneyFormats.formatAbsolute(row.paidMinor, "INR")
            )
        }
    }

    private object Diff : DiffUtil.ItemCallback<CardStatementEntity>() {
        override fun areItemsTheSame(
            oldItem: CardStatementEntity,
            newItem: CardStatementEntity
        ): Boolean = oldItem.id == newItem.id

        override fun areContentsTheSame(
            oldItem: CardStatementEntity,
            newItem: CardStatementEntity
        ): Boolean = oldItem == newItem
    }
}
