package com.ftracker.mobile.feature.spends.presentation

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.GroupedCardDecoration
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.core.ui.components.TransactionKind
import com.ftracker.mobile.core.ui.components.TransactionRowModel
import com.ftracker.mobile.databinding.ItemSpendsRowBinding
import com.ftracker.mobile.databinding.ItemSpendsSectionBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.home.presentation.HomeUiModels
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.domain.FamiliarSpendAutoApprove
import com.ftracker.mobile.feature.transactions.domain.LedgerCategories
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.transactions.presentation.LedgerItems
import com.ftracker.mobile.feature.transactions.presentation.OwnTransfers
import com.google.android.material.color.MaterialColors
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

sealed interface SpendsListItem {
    data class Header(val date: LocalDate?, val month: YearMonth?, val spendMinor: Long) : SpendsListItem
    data class Row(val date: LocalDate?, val month: YearMonth?, val row: TransactionEntity) : SpendsListItem
}

/** One view per transaction, so a month or a search with thousands of rows stays virtualised. */
class SpendsAdapter(
    private val onItemClick: (TransactionEntity) -> Unit
) : ListAdapter<SpendsListItem, RecyclerView.ViewHolder>(DiffCallback) {
    private var accounts: List<AccountEntity> = emptyList()
    private var categories: Map<String, LedgerCategory> = emptyMap()
    private var today: LocalDate = SpendPeriod.istDate(System.currentTimeMillis())
    private var sections: List<SpendsSection>? = null
    private var decoration: GroupedCardDecoration? = null

    fun submit(
        sections: List<SpendsSection>,
        accounts: List<AccountEntity>,
        categories: List<LedgerCategory>,
        nowEpochMs: Long
    ): Unit {
        val byId: Map<String, LedgerCategory> = categories.associateBy { category -> category.id }
        val date: LocalDate = SpendPeriod.istDate(nowEpochMs)
        val isRebindNeeded: Boolean = this.accounts != accounts || this.categories != byId || today != date
        this.accounts = accounts
        this.categories = byId
        today = date
        if (this.sections !== sections) {
            this.sections = sections
            val items: List<SpendsListItem> = sections.flatMap { section ->
                listOf(SpendsListItem.Header(section.date, section.month, section.spendMinor)) +
                    section.rows.map { row -> SpendsListItem.Row(section.date, section.month, row) }
            }
            // Diffing thousands of unrelated rows takes seconds; replace the list outright instead.
            if (abs(items.size - currentList.size) > MAX_DIFF_CHANGE) {
                submitList(null)
            }
            submitList(items)
        }
        if (isRebindNeeded) {
            notifyItemRangeChanged(0, itemCount)
        }
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView): Unit {
        val context: Context = recyclerView.context
        val added: GroupedCardDecoration = GroupedCardDecoration(
            fillColor = MaterialColors.getColor(recyclerView, com.google.android.material.R.attr.colorSurface),
            strokeColor = ContextCompat.getColor(context, R.color.c_border_subtle),
            radius = context.resources.getDimension(R.dimen.comp_radius_card),
            stroke = context.resources.getDimensionPixelSize(R.dimen.comp_stroke),
            dividerInset = 0,
            gapAfterGroup = context.resources.getDimensionPixelSize(R.dimen.space_12),
            groupOf = { position: Int ->
                (currentList.getOrNull(position) as? SpendsListItem.Row)?.let { item -> item.date to item.month }
            }
        )
        decoration = added
        recyclerView.addItemDecoration(added)
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView): Unit {
        decoration?.let { added -> recyclerView.removeItemDecoration(added) }
        decoration = null
    }

    override fun getItemViewType(position: Int): Int =
        if (getItem(position) is SpendsListItem.Header) VIEW_HEADER else VIEW_ROW

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater: LayoutInflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_HEADER) {
            HeaderViewHolder(ItemSpendsSectionBinding.inflate(inflater, parent, false))
        } else {
            RowViewHolder(ItemSpendsRowBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int): Unit {
        when (val item: SpendsListItem = getItem(position)) {
            is SpendsListItem.Header -> bindHeader((holder as HeaderViewHolder).binding, item)
            is SpendsListItem.Row -> bindRow((holder as RowViewHolder).binding, item.row)
        }
    }

    private fun bindHeader(binding: ItemSpendsSectionBinding, header: SpendsListItem.Header): Unit {
        val context: Context = binding.root.context
        binding.spendsSectionTitle.text = header.date?.let { date ->
            if (date == today) {
                context.getString(
                    R.string.spends_today,
                    date.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
                )
            } else {
                date.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.getDefault()))
            }
        } ?: header.month?.let { month: YearMonth ->
            month.format(DateTimeFormatter.ofPattern(if (month.year == today.year) "LLLL" else "LLLL yyyy", Locale.getDefault()))
        }.orEmpty()
        binding.spendsSectionTotal.text = MoneyFormats.formatAbsolute(header.spendMinor, "INR")
    }

    private fun bindRow(binding: ItemSpendsRowBinding, row: TransactionEntity): Unit {
        val context: Context = binding.root.context
        val item = LedgerItems.fromEntity(row, accounts)
        val category: LedgerCategory? = row.categoryId?.let { id -> categories[id] }
        val categoryLabel: String = category?.label
            ?: row.categoryId?.let { id -> LedgerCategories.label(id) }
            ?: context.getString(R.string.spends_choose_category)
        val cashLabel: String = context.getString(R.string.spends_cash)
        val isNameless: Boolean = item.merchantName.isNullOrBlank() && item.accountDisplayName == null
        val summary: List<String> = listOfNotNull(
            categoryLabel,
            item.accountDisplayName ?: if (row.accountId == null) cashLabel else null,
            context.getString(R.string.spends_auto_approved).takeIf {
                item.tags.contains(FamiliarSpendAutoApprove.AUTO_FILED_TAG)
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
        binding.spendsRow.bind(model)
        binding.spendsRow.setOnClickListener { onItemClick(row) }
    }

    private class HeaderViewHolder(val binding: ItemSpendsSectionBinding) : RecyclerView.ViewHolder(binding.root)

    private class RowViewHolder(val binding: ItemSpendsRowBinding) : RecyclerView.ViewHolder(binding.root)

    private object DiffCallback : DiffUtil.ItemCallback<SpendsListItem>() {
        override fun areItemsTheSame(oldItem: SpendsListItem, newItem: SpendsListItem): Boolean = when (oldItem) {
            is SpendsListItem.Header -> newItem is SpendsListItem.Header &&
                oldItem.date == newItem.date && oldItem.month == newItem.month
            is SpendsListItem.Row -> newItem is SpendsListItem.Row && oldItem.row.id == newItem.row.id
        }

        override fun areContentsTheSame(oldItem: SpendsListItem, newItem: SpendsListItem): Boolean =
            oldItem == newItem
    }

    private companion object {
        const val VIEW_HEADER: Int = 0
        const val VIEW_ROW: Int = 1
        const val MAX_DIFF_CHANGE: Int = 1_000
    }
}
