package com.ftracker.mobile.feature.home.presentation

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.ItemDeckAccountBinding
import com.ftracker.mobile.databinding.ItemDeckAddAccountBinding
import com.ftracker.mobile.databinding.ItemDeckMonthBinding
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.ftracker.mobile.feature.home.domain.PeriodSpendComparison
import kotlin.math.abs

class HomeDeckAdapter(
    private val onPageTap: (HomeDeckPage) -> Unit
) : RecyclerView.Adapter<HomeDeckAdapter.PageHolder>() {
    private var pages: List<HomeDeckPage> = emptyList()
    private var state: HomeUiState = HomeUiState()

    override fun getItemCount(): Int = pages.size

    override fun getItemViewType(position: Int): Int = pages[position].type.ordinal

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
        val inflater: LayoutInflater = LayoutInflater.from(parent.context)
        val layout: Int = when (HomeDeckPageType.entries[viewType]) {
            HomeDeckPageType.MONTH -> R.layout.item_deck_month
            HomeDeckPageType.ACCOUNT -> R.layout.item_deck_account
            HomeDeckPageType.ADD_ACCOUNT -> R.layout.item_deck_add_account
        }
        return PageHolder(inflater.inflate(layout, parent, false))
    }

    override fun onBindViewHolder(holder: PageHolder, position: Int): Unit {
        val page: HomeDeckPage = pages[position]
        when (page.type) {
            HomeDeckPageType.MONTH -> bindMonth(ItemDeckMonthBinding.bind(holder.itemView), page)
            HomeDeckPageType.ACCOUNT -> bindAccount(ItemDeckAccountBinding.bind(holder.itemView), page)
            HomeDeckPageType.ADD_ACCOUNT -> bindAddAccount(ItemDeckAddAccountBinding.bind(holder.itemView), page)
        }
    }

    fun submit(newPages: List<HomeDeckPage>, newState: HomeUiState): Unit {
        val pagesChanged: Boolean = pages != newPages
        pages = newPages
        state = newState
        if (pagesChanged) {
            notifyDataSetChanged()
        } else if (pages.isNotEmpty()) {
            notifyItemRangeChanged(0, pages.size)
        }
    }

    fun pageAt(position: Int): HomeDeckPage? = pages.getOrNull(position)

    fun indexOfKey(key: String?): Int = pages.indexOfFirst { page -> page.key == key }

    private fun bindMonth(binding: ItemDeckMonthBinding, page: HomeDeckPage): Unit {
        val context: Context = binding.root.context
        val summary = state.periodSpend
        val title: String = state.periodName.ifBlank { context.getString(R.string.home_nav_month) }
        val totals: List<Long> = state.digest.runningSpendMinor
        val days: Int = state.digest.periodDays
        val budgetMinor: Long? = summary?.comparisonMinor?.takeIf { summary.comparison == PeriodSpendComparison.BUDGET }
        binding.monthName.text = title
        binding.monthDayCount.text = context.getString(R.string.home_deck_day_count, totals.size, days)
        binding.monthChart.inkColor = context.getColor(R.color.home_paper_ink)
        binding.monthChart.submit(
            runningTotals = totals,
            periodDays = days,
            capMinor = budgetMinor,
            capLabel = budgetMinor?.let { amount ->
                context.getString(R.string.home_deck_budget, HomeMoney.format(amount))
            }.orEmpty()
        )
        val spentMinor: Long = summary?.spendMinor ?: 0L
        val takeaway: String = context.getString(
            R.string.home_chart_summary,
            title,
            HomeMoney.format(spentMinor),
            totals.size,
            days
        )
        val budgetTakeaway: String? = budgetMinor?.let { amount ->
            context.getString(
                if (spentMinor > amount) R.string.home_chart_over_budget else R.string.home_chart_under_budget,
                HomeMoney.format(abs(spentMinor - amount)),
                HomeMoney.format(amount)
            )
        }
        binding.root.contentDescription = listOfNotNull(takeaway, budgetTakeaway).joinToString(" ")
        binding.root.setOnClickListener { onPageTap(page) }
    }

    private fun bindAccount(binding: ItemDeckAccountBinding, page: HomeDeckPage): Unit {
        val account = state.accounts.firstOrNull { row -> row.id == page.accountId } ?: return
        val context = binding.root.context
        val art: Int = when (CardLook.of(account.colorHex, account.id)) {
            CardLook.INK -> R.drawable.art_card_ink
            CardLook.PLUM -> R.drawable.art_card_plum
            CardLook.EMBER -> R.drawable.art_card_ember
            CardLook.TEAL -> R.drawable.art_card_teal
        }
        binding.cardArt.setBackgroundResource(art)
        binding.accountName.text = account.displayName
        val isCard: Boolean = account.kind == "CREDIT_CARD"
        binding.accountChip.visibility = if (isCard) View.VISIBLE else View.INVISIBLE
        binding.accountDigits.text = account.lastDigits?.let { digits ->
            context.getString(R.string.home_account_last_four, digits)
        } ?: context.getString(R.string.home_account_no_digits)
        binding.accountBank.text = account.bankCode.orEmpty()
        binding.accountKindIcon.setImageResource(
            if (isCard) R.drawable.ic_home_contactless else R.drawable.ic_home_bank
        )
        binding.root.contentDescription = context.getString(
            R.string.home_deck_account_content_description,
            account.displayName
        ) + ", " + context.getString(if (isCard) R.string.home_account_card else R.string.home_account_bank)
        binding.root.setOnClickListener { onPageTap(page) }
    }

    private fun bindAddAccount(binding: ItemDeckAddAccountBinding, page: HomeDeckPage): Unit {
        binding.root.setOnClickListener { onPageTap(page) }
    }

    class PageHolder(itemView: View) : RecyclerView.ViewHolder(itemView)
}
