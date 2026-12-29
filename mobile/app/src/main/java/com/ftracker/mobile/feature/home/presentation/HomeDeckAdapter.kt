package com.ftracker.mobile.feature.home.presentation

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.databinding.ItemDeckAccountBinding
import com.ftracker.mobile.databinding.ItemDeckAddAccountBinding
import com.ftracker.mobile.databinding.ItemDeckMonthBinding
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.ftracker.mobile.feature.home.domain.PeriodSpendComparison
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import java.time.LocalDate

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
        val date: LocalDate = SpendPeriod.istDate(state.nowEpochMs.takeIf { value -> value > 0L } ?: System.currentTimeMillis())
        val summary = state.periodSpend
        binding.monthName.text = summary?.monthLabel ?: binding.root.context.getString(R.string.home_nav_month)
        binding.monthDayCount.text = binding.root.context.getString(
            R.string.home_deck_day_count,
            date.dayOfMonth,
            date.lengthOfMonth()
        )
        val budgetMinor: Long? = summary?.comparisonMinor?.takeIf { summary.comparison == PeriodSpendComparison.BUDGET }
        binding.monthBudget.isVisible = budgetMinor != null
        binding.monthProgress.isVisible = budgetMinor != null
        binding.monthBudget.text = budgetMinor?.let { amount ->
            binding.root.context.getString(
                R.string.home_deck_budget,
                MoneyFormats.formatAbsolute(amount, "INR")
            )
        }.orEmpty()
        binding.monthProgress.progress = if (budgetMinor == null || budgetMinor <= 0L) {
            0
        } else {
            (summary.spendMinor.coerceAtMost(budgetMinor) * 100L / budgetMinor).toInt()
        }
        binding.root.contentDescription = binding.root.context.getString(
            R.string.home_deck_month_content_description,
            summary?.monthLabel ?: binding.root.context.getString(R.string.home_nav_month)
        )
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
        binding.accountKind.text = context.getString(
            if (account.kind == "CREDIT_CARD") R.string.home_account_card else R.string.home_account_bank
        )
        binding.accountDigits.text = account.lastDigits?.let { digits ->
            context.getString(R.string.home_account_last_four, digits)
        } ?: context.getString(R.string.home_account_no_digits)
        binding.accountBank.text = account.bankCode.orEmpty()
        binding.accountKindIcon.setImageResource(
            if (account.kind == "CREDIT_CARD") R.drawable.ic_inbox_cards else R.drawable.ic_wallet
        )
        binding.root.contentDescription = context.getString(
            R.string.home_deck_account_content_description,
            account.displayName
        )
        binding.root.setOnClickListener { onPageTap(page) }
    }

    private fun bindAddAccount(binding: ItemDeckAddAccountBinding, page: HomeDeckPage): Unit {
        binding.root.setOnClickListener { onPageTap(page) }
    }

    class PageHolder(itemView: View) : RecyclerView.ViewHolder(itemView)
}
