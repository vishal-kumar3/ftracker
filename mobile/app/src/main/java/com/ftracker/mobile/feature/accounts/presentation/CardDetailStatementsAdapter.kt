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
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

class CardDetailStatementsAdapter(
    private val onClick: (CardStatementEntity) -> Unit
) :
    ListAdapter<CardStatementEntity, CardDetailStatementsAdapter.Holder>(Diff) {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        return Holder(
            ItemCardStatementBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )
    }

    override fun onBindViewHolder(holder: Holder, position: Int): Unit {
        val row: CardStatementEntity = getItem(position)
        holder.bind(row)
        holder.itemView.setOnClickListener { onClick(row) }
    }

    class Holder(
        private val binding: ItemCardStatementBinding
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: CardStatementEntity): Unit {
            val dateEpochMs: Long = row.statementDateEpochMs ?: row.dueDateEpochMs
            val locale: Locale = binding.root.resources.configuration.locales[0]
            val dateLabel: String = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .withLocale(locale)
                .format(SpendPeriod.istDate(dateEpochMs))
            val monthLabel: String = DateTimeFormatter.ofPattern("MMMM", locale)
                .format(SpendPeriod.istDate(dateEpochMs))
            val remainingMinor: Long = (row.totalDueMinor - row.paidMinor).coerceAtLeast(0L)
            binding.statementTitleText.text = binding.root.context.getString(
                R.string.card_detail_statement_month_format,
                monthLabel
            )
            binding.statementAmountText.text = MoneyFormats.formatAbsolute(remainingMinor, "INR")
            binding.statementMetaText.text = when {
                row.status == "PAID" || remainingMinor == 0L -> binding.root.context.getString(
                    R.string.card_detail_statement_paid_meta,
                    dateLabel
                )
                row.paidMinor > 0L -> binding.root.context.getString(
                    R.string.card_detail_statement_partial_meta,
                    MoneyFormats.formatAbsolute(row.paidMinor, "INR"),
                    dateLabel
                )
                else -> binding.root.context.getString(
                    R.string.card_detail_statement_due_meta,
                    dateLabel
                )
            }
            binding.root.contentDescription = binding.root.context.getString(
                R.string.card_detail_statement_content_description,
                monthLabel,
                MoneyFormats.formatAbsolute(remainingMinor, "INR"),
                binding.statementMetaText.text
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
