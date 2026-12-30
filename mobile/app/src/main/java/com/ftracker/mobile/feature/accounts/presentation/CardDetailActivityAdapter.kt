package com.ftracker.mobile.feature.accounts.presentation

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.components.TransactionKind
import com.ftracker.mobile.core.ui.components.TransactionRowModel
import com.ftracker.mobile.databinding.ItemHomeRecentBinding
import com.ftracker.mobile.feature.home.presentation.HomeUiModels
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.LedgerCategories
import com.ftracker.mobile.feature.transactions.domain.TransactionTags
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import java.time.format.DateTimeFormatter

class CardDetailActivityAdapter(
    private val onClick: (TransactionEntity) -> Unit,
    private val transferTitleFor: (TransactionEntity) -> String? = { null }
) : ListAdapter<TransactionEntity, CardDetailActivityAdapter.Holder>(Diff) {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding: ItemHomeRecentBinding = ItemHomeRecentBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return Holder(binding, transferTitleFor)
    }

    override fun onBindViewHolder(holder: Holder, position: Int): Unit {
        val row: TransactionEntity = getItem(position)
        holder.bind(row)
        holder.itemView.setOnClickListener { onClick(row) }
    }

    class Holder(
        private val binding: ItemHomeRecentBinding,
        private val transferTitleFor: (TransactionEntity) -> String?
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: TransactionEntity): Unit {
            val type: TransactionType? = runCatching { TransactionType.valueOf(row.type) }.getOrNull()
            val tags: List<String> = TransactionTags.decode(row.tagsJson)
            val title: String = if (type == TransactionType.TRANSFER) {
                transferTitleFor(row)?.takeIf { name: String -> name.isNotBlank() }
                    ?: row.merchantName?.takeIf { name: String -> name.isNotBlank() }
                    ?: binding.root.context.getString(HomeUiModels.kindTitleRes(type, tags, row.instrumentType))
            } else {
                row.merchantName?.takeIf { name: String -> name.isNotBlank() }
                ?: row.categoryId?.let { id: String -> LedgerCategories.label(id) }
                ?: binding.root.context.getString(HomeUiModels.kindTitleRes(type, tags, row.instrumentType))
            }
            val whenLabel: String = DateTimeFormatter.ofPattern(
                "d MMM",
                binding.root.resources.configuration.locales[0]
            ).format(SpendPeriod.istDate(row.occurredAtEpochMs))
            val detail: String? = row.categoryId?.let { id: String -> LedgerCategories.label(id) } ?: row.channel
            val kind: TransactionKind = when (type) {
                TransactionType.CREDIT -> TransactionKind.CREDIT
                TransactionType.TRANSFER -> TransactionKind.TRANSFER
                else -> TransactionKind.DEFAULT
            }
            binding.recentRow.bind(
                TransactionRowModel(
                    title = title,
                    subtitle = detail?.let { text: String ->
                        binding.root.context.getString(R.string.card_detail_row_meta, whenLabel, text)
                    } ?: whenLabel,
                    amountMinor = row.amountMinor,
                    kind = kind,
                    categoryId = row.categoryId
                )
            )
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
