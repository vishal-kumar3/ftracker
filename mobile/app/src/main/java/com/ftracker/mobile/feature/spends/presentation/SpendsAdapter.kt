package com.ftracker.mobile.feature.spends.presentation

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.core.ui.components.TransactionKind
import com.ftracker.mobile.core.ui.components.TransactionRowModel
import com.ftracker.mobile.databinding.ItemSpendsSectionBinding
import com.ftracker.mobile.databinding.ItemSpendsRowBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.home.presentation.HomeUiModels
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.LedgerCategories
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.presentation.LedgerItems
import com.ftracker.mobile.feature.transactions.presentation.OwnTransfers
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

class SpendsAdapter(
    private val onItemClick: (TransactionEntity) -> Unit
) : ListAdapter<SpendsSection, SpendsAdapter.SectionViewHolder>(DiffCallback) {
    private var accounts: List<AccountEntity> = emptyList()
    private var categories: List<LedgerCategory> = emptyList()
    private var nowEpochMs: Long = System.currentTimeMillis()

    fun submit(
        sections: List<SpendsSection>,
        accounts: List<AccountEntity>,
        categories: List<LedgerCategory>,
        nowEpochMs: Long
    ): Unit {
        this.accounts = accounts
        this.categories = categories
        this.nowEpochMs = nowEpochMs
        submitList(sections)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SectionViewHolder {
        val binding: ItemSpendsSectionBinding = ItemSpendsSectionBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return SectionViewHolder(binding, onItemClick)
    }

    override fun onBindViewHolder(holder: SectionViewHolder, position: Int): Unit {
        holder.bind(getItem(position), accounts, categories, nowEpochMs)
    }

    class SectionViewHolder(
        private val binding: ItemSpendsSectionBinding,
        private val onItemClick: (TransactionEntity) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(
            section: SpendsSection,
            accounts: List<AccountEntity>,
            categories: List<LedgerCategory>,
            nowEpochMs: Long
        ): Unit {
            val context = binding.root.context
            binding.spendsSectionTitle.text = section.date?.let { date ->
                val today = com.ftracker.mobile.feature.insights.domain.SpendPeriod.istDate(nowEpochMs)
                if (date == today) {
                    context.getString(
                        R.string.spends_today,
                        date.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
                    )
                } else {
                    date.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()))
                }
            } ?: section.month?.let { month: YearMonth ->
                month.format(DateTimeFormatter.ofPattern("LLLL", Locale.getDefault()))
            }.orEmpty()
            binding.spendsSectionTotal.text = MoneyFormats.formatAbsolute(section.spendMinor, "INR")
            binding.spendsSectionRows.removeAllViews()
            section.rows.forEachIndexed { index, row ->
                val rowBinding: ItemSpendsRowBinding = ItemSpendsRowBinding.inflate(
                    LayoutInflater.from(context),
                    binding.spendsSectionRows,
                    false
                )
                val item = LedgerItems.fromEntity(row, accounts)
                val category = categories.firstOrNull { candidate -> candidate.id == row.categoryId }
                val categoryLabel: String = category?.label
                    ?: row.categoryId?.let { id -> LedgerCategories.label(id) }
                    ?: context.getString(R.string.spends_choose_category)
                val cashLabel: String = context.getString(R.string.spends_cash)
                val isNameless: Boolean = item.merchantName.isNullOrBlank() && item.accountDisplayName == null
                val summary: List<String> = listOfNotNull(
                    categoryLabel,
                    item.accountDisplayName ?: if (row.accountId == null) cashLabel else null,
                    context.getString(R.string.spends_auto_approved).takeIf {
                        item.tags.contains(com.ftracker.mobile.feature.transactions.domain.FamiliarSpendAutoApprove.AUTO_FILED_TAG)
                    }
                )
                val baseModel: TransactionRowModel = HomeUiModels.recentRow(
                    item = item,
                    categoryLabel = categoryLabel,
                    dateLabel = "",
                    cardRepaymentTitle = context.getString(R.string.home_kind_card_repayment),
                    moneyInTitle = context.getString(R.string.inbox_meta_money_in),
                    spendTitle = context.getString(R.string.home_kind_spend),
                    unparsedAmountLabel = context.getString(R.string.home_unparsed_amount),
                    categoryEmoji = category?.emoji.takeUnless { category?.isBuiltIn == true },
                    autoFiledLabel = context.getString(R.string.spends_auto_approved)
                )
                val model: TransactionRowModel = when {
                    OwnTransfers.isTransfer(row) -> {
                        val counterpartyName: String? = item.transferCounterpartyAccountId?.let { id ->
                            accounts.firstOrNull { account -> account.id == id }?.displayName
                        }
                        baseModel.copy(
                            title = OwnTransfers.title(context, item.accountDisplayName, counterpartyName),
                            subtitle = context.getString(R.string.transfer_not_counted),
                            kind = TransactionKind.TRANSFER
                        )
                    }
                    isNameless && row.accountId == null -> baseModel.copy(
                        title = cashLabel,
                        subtitle = summary.filterNot { label -> label == cashLabel }.joinToString(", ")
                    )
                    else -> baseModel.copy(subtitle = summary.joinToString(", "))
                }
                rowBinding.spendsRow.bind(model)
                rowBinding.spendsRow.setOnClickListener { onItemClick(row) }
                binding.spendsSectionRows.addView(rowBinding.root)
                if (index < section.rows.lastIndex) {
                    val divider: View = View(context).apply {
                        setBackgroundColor(
                            androidx.core.content.ContextCompat.getColor(context, R.color.c_border_subtle)
                        )
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            context.resources.getDimensionPixelSize(R.dimen.comp_stroke)
                        )
                    }
                    binding.spendsSectionRows.addView(divider)
                }
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<SpendsSection>() {
        override fun areItemsTheSame(oldItem: SpendsSection, newItem: SpendsSection): Boolean =
            oldItem.date == newItem.date && oldItem.month == newItem.month

        override fun areContentsTheSame(oldItem: SpendsSection, newItem: SpendsSection): Boolean =
            oldItem == newItem
    }
}
