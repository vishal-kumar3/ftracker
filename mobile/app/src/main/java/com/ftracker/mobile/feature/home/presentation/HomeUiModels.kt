package com.ftracker.mobile.feature.home.presentation

import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.components.AmountModel
import com.ftracker.mobile.core.ui.components.AmountTone
import com.ftracker.mobile.core.ui.components.BudgetProgress
import com.ftracker.mobile.core.ui.components.BudgetState
import com.ftracker.mobile.core.ui.components.TransactionKind
import com.ftracker.mobile.core.ui.components.TransactionRowModel
import com.ftracker.mobile.feature.home.domain.PeriodSpendComparison
import com.ftracker.mobile.feature.home.domain.PeriodSpendSummary
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import java.time.LocalDate

enum class HomePaceStatus { ON_TRACK, AHEAD, OVER }

data class HomeBudgetPace(
    val capMinor: Long,
    val fillPercent: Int,
    val paceFraction: Float,
    val status: HomePaceStatus,
    val underPaceMinor: Long,
    val remainingMinor: Long,
    val overMinor: Long,
    val daysLeft: Int,
    val perDayMinor: Long?
)

data class HomeHeroModel(
    val amount: AmountModel,
    val monthLabel: String,
    val dayOfMonth: Int,
    val daysInMonth: Int,
    val comparison: PeriodSpendComparison,
    val comparisonMinor: Long?,
    val budget: HomeBudgetPace?
)

object HomeUiModels {
    fun hero(summary: PeriodSpendSummary?, today: LocalDate): HomeHeroModel? {
        if (summary == null) {
            return null
        }
        if (summary.spendMinor <= 0L && summary.comparison == PeriodSpendComparison.NONE) {
            return null
        }
        val budgetMinor: Long? = summary.comparisonMinor
            ?.takeIf { summary.comparison == PeriodSpendComparison.BUDGET }
        return HomeHeroModel(
            amount = AmountModel(amountMinor = summary.spendMinor, tone = AmountTone.ON_HERO),
            monthLabel = summary.monthLabel,
            dayOfMonth = today.dayOfMonth,
            daysInMonth = today.lengthOfMonth(),
            comparison = summary.comparison,
            comparisonMinor = summary.comparisonMinor,
            budget = budgetMinor?.let { capMinor: Long -> pace(summary.spendMinor, capMinor, today) }
        )
    }

    fun pace(spentMinor: Long, capMinor: Long, today: LocalDate): HomeBudgetPace {
        val progress: BudgetProgress = BudgetProgress.of(spentMinor, capMinor)
        val daysInMonth: Int = today.lengthOfMonth()
        val paceMinor: Long = capMinor * today.dayOfMonth / daysInMonth
        val status: HomePaceStatus = when {
            progress.state == BudgetState.OVER -> HomePaceStatus.OVER
            spentMinor > paceMinor -> HomePaceStatus.AHEAD
            else -> HomePaceStatus.ON_TRACK
        }
        val daysLeft: Int = (daysInMonth - today.dayOfMonth).coerceAtLeast(1)
        return HomeBudgetPace(
            capMinor = capMinor,
            fillPercent = progress.percent.coerceAtMost(100),
            paceFraction = today.dayOfMonth.toFloat() / daysInMonth,
            status = status,
            underPaceMinor = (paceMinor - spentMinor).coerceAtLeast(0L),
            remainingMinor = progress.remainingMinor,
            overMinor = progress.overMinor,
            daysLeft = daysLeft,
            perDayMinor = if (status == HomePaceStatus.OVER) null else progress.remainingMinor / daysLeft
        )
    }

    fun recentRow(
        item: TransactionInboxItem,
        categoryLabel: String?,
        dateLabel: String,
        fallbackTitle: String,
        unparsedAmountLabel: String
    ): TransactionRowModel {
        val isAmountMissing: Boolean = item.amountMinor == null || !item.hasParsedTransaction
        val kind: TransactionKind = when {
            item.isPossibleDuplicate -> TransactionKind.DUPLICATE
            item.type == TransactionType.CREDIT -> TransactionKind.CREDIT
            item.type == TransactionType.TRANSFER -> TransactionKind.TRANSFER
            else -> TransactionKind.DEFAULT
        }
        return TransactionRowModel(
            title = item.merchantName?.takeIf { name: String -> name.isNotBlank() }
                ?: item.title.ifBlank { fallbackTitle },
            subtitle = listOfNotNull(categoryLabel, dateLabel).joinToString(" · "),
            amountMinor = item.amountMinor ?: 0L,
            kind = kind,
            categoryId = item.categoryId,
            caption = if (isAmountMissing) unparsedAmountLabel else null,
            isAmountMissing = isAmountMissing
        )
    }
}
