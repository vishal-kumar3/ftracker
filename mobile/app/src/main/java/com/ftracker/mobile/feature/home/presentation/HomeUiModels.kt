package com.ftracker.mobile.feature.home.presentation

import com.ftracker.mobile.R
import com.ftracker.mobile.core.transactions.MoneyInSignals
import com.ftracker.mobile.core.transactions.PaymentInstrumentType
import com.ftracker.mobile.core.transactions.TransactionType
import com.ftracker.mobile.core.ui.components.AmountModel
import com.ftracker.mobile.core.ui.components.AmountTone
import com.ftracker.mobile.core.ui.components.BudgetProgress
import com.ftracker.mobile.core.ui.components.BudgetState
import com.ftracker.mobile.core.ui.components.TransactionKind
import com.ftracker.mobile.core.ui.components.TransactionRowModel
import com.ftracker.mobile.feature.home.domain.PeriodSpendComparison
import com.ftracker.mobile.feature.home.domain.PeriodSpendSummary
import com.ftracker.mobile.feature.transactions.domain.FamiliarSpendAutoApprove
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem
import com.ftracker.mobile.feature.insights.domain.ComparisonBasis
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.insights.domain.SpendScope
import java.time.LocalDate
import kotlin.math.abs

enum class HomePaceStatus { ON_TRACK, AHEAD, OVER }

enum class OnTrackChip { UNDER_TODAYS_PACE, CLOSED_UNDER_BUDGET }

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
    val budget: HomeBudgetPace?,
    /** False once the period has ended (for example Last month): no pace-to-go copy. */
    val isOpen: Boolean = true,
    val proratedDays: Int? = null
)

/** A cause delta as a string resource (carries the sign) plus the absolute amount to format into it. */
data class CauseDeltaText(val stringRes: Int, val absMinor: Long)

enum class HomeDeckPageType { MONTH, ACCOUNT, ADD_ACCOUNT }

data class HomeDeckPage(
    val key: String,
    val type: HomeDeckPageType,
    val accountId: String? = null
)

data class HomeDeckAccount(
    val id: String,
    val isApproved: Boolean,
    val isArchived: Boolean,
    val kind: String = "BANK"
)

object HomeUiModels {
    fun deckPages(accounts: List<HomeDeckAccount>): List<HomeDeckPage> {
        return listOf(HomeDeckPage("month", HomeDeckPageType.MONTH)) +
            accounts.filter { account ->
                account.isApproved && !account.isArchived && account.kind in setOf("CREDIT_CARD", "BANK")
            }
                .map { account -> HomeDeckPage("account:${account.id}", HomeDeckPageType.ACCOUNT, account.id) } +
            HomeDeckPage("add", HomeDeckPageType.ADD_ACCOUNT)
    }

    fun initialDeckPageIndex(pages: List<HomeDeckPage>, mostUrgentAccountId: String?): Int {
        if (mostUrgentAccountId.isNullOrBlank()) {
            return 0
        }
        return pages.indexOfFirst { page -> page.accountId == mostUrgentAccountId }
            .takeIf { index -> index >= 0 } ?: 0
    }

    /** A newly added account moves the deck to its card; otherwise the selected page is kept when it still exists. */
    fun deckIndexAfterPagesChange(
        pages: List<HomeDeckPage>,
        previousKeys: List<String>,
        selectedKey: String?,
        mostUrgentAccountId: String?
    ): Int {
        val addedIndex: Int = pages.indexOfFirst { page ->
            page.type == HomeDeckPageType.ACCOUNT && page.key !in previousKeys
        }
        val preservedIndex: Int = pages.indexOfFirst { page -> page.key == selectedKey }
        return when {
            addedIndex >= 0 -> addedIndex
            preservedIndex >= 0 -> preservedIndex
            else -> initialDeckPageIndex(pages, mostUrgentAccountId)
        }
    }

    /** Hero line for a credit figure: one card says "on this card", Combined keeps "across cards". */
    fun availableStringRes(scope: SpendScope): Int =
        if (scope is SpendScope.Account) R.string.home_period_spend_vs_available_card else R.string.home_period_spend_vs_available

    fun causeDeltaText(deltaMinor: Long): CauseDeltaText = CauseDeltaText(
        stringRes = if (deltaMinor < 0L) R.string.home_compare_cause_down else R.string.home_compare_cause_up,
        absMinor = abs(deltaMinor)
    )

    /** A rolling window always ends today, so it is never "open" with days left to pace against. */
    fun isHeroOpen(period: SpendPeriod, today: LocalDate): Boolean =
        period !is SpendPeriod.RollingWindow && today < period.endDateExclusive

    /** A rolling window's label already carries its day count ("Last 30 days"), so the closed eyebrow omits it. */
    fun closedEyebrowIsLabelOnly(period: SpendPeriod?): Boolean = period is SpendPeriod.RollingWindow

    fun onTrackChip(isOpen: Boolean): OnTrackChip =
        if (isOpen) OnTrackChip.UNDER_TODAYS_PACE else OnTrackChip.CLOSED_UNDER_BUDGET

    /**
     * Headline label for the comparison. Only the first [comparisonDays] of a calendar/custom single period
     * were counted when that is fewer than its days, so say "the same days of" instead of naming the whole period.
     */
    fun comparisonHeadlineLabel(
        basis: ComparisonBasis,
        comparisonDays: Int,
        fullLabel: String,
        sameDaysOf: (String) -> String
    ): String =
        if (basis is ComparisonBasis.Single &&
            basis.period !is SpendPeriod.RollingWindow &&
            comparisonDays < basis.period.dayCount
        ) {
            sameDaysOf(fullLabel)
        } else {
            fullLabel
        }

    /** [elapsedDays] / [totalDays] default to today's place in its calendar month. */
    fun hero(
        summary: PeriodSpendSummary?,
        today: LocalDate,
        elapsedDays: Int = today.dayOfMonth,
        totalDays: Int = today.lengthOfMonth(),
        isOpen: Boolean = true
    ): HomeHeroModel? {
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
            dayOfMonth = elapsedDays,
            daysInMonth = totalDays,
            comparison = summary.comparison,
            comparisonMinor = summary.comparisonMinor,
            budget = budgetMinor?.let { capMinor: Long ->
                pace(summary.spendMinor, capMinor, elapsedDays, totalDays, isOpen)
            },
            isOpen = isOpen,
            proratedDays = summary.proratedDays
        )
    }

    fun pace(spentMinor: Long, capMinor: Long, today: LocalDate): HomeBudgetPace =
        pace(spentMinor, capMinor, today.dayOfMonth, today.lengthOfMonth(), true)

    fun pace(
        spentMinor: Long,
        capMinor: Long,
        elapsedDays: Int,
        totalDays: Int,
        isOpen: Boolean
    ): HomeBudgetPace {
        val progress: BudgetProgress = BudgetProgress.of(spentMinor, capMinor)
        val paceMinor: Long = capMinor * elapsedDays / totalDays
        val status: HomePaceStatus = when {
            progress.state == BudgetState.OVER -> HomePaceStatus.OVER
            spentMinor > paceMinor -> HomePaceStatus.AHEAD
            else -> HomePaceStatus.ON_TRACK
        }
        val daysLeft: Int = (totalDays - elapsedDays).coerceAtLeast(1)
        return HomeBudgetPace(
            capMinor = capMinor,
            fillPercent = progress.percent.coerceAtMost(100),
            paceFraction = elapsedDays.toFloat() / totalDays,
            status = status,
            underPaceMinor = (paceMinor - spentMinor).coerceAtLeast(0L),
            remainingMinor = progress.remainingMinor,
            overMinor = progress.overMinor,
            daysLeft = daysLeft,
            perDayMinor = if (status == HomePaceStatus.OVER || !isOpen) null else progress.remainingMinor / daysLeft
        )
    }

    fun kindTitleRes(type: TransactionType?, tags: List<String>, instrumentType: String?): Int {
        val isCardRepayment: Boolean = tags.any { tag: String ->
            tag == MoneyInSignals.TAG_REPAYMENT || tag == MoneyInSignals.TAG_BILL_PAYMENT
        } || (type == TransactionType.TRANSFER && instrumentType == PaymentInstrumentType.CREDIT_CARD.name)
        return when {
            isCardRepayment -> R.string.home_kind_card_repayment
            type == TransactionType.CREDIT -> R.string.inbox_meta_money_in
            else -> R.string.home_kind_spend
        }
    }

    fun recentRow(
        item: TransactionInboxItem,
        categoryLabel: String?,
        dateLabel: String,
        cardRepaymentTitle: String,
        moneyInTitle: String,
        spendTitle: String,
        unparsedAmountLabel: String,
        categoryEmoji: String? = null,
        autoFiledLabel: String? = null
    ): TransactionRowModel {
        val isAmountMissing: Boolean = item.amountMinor == null || !item.hasParsedTransaction
        val kind: TransactionKind = when {
            item.isPossibleDuplicate -> TransactionKind.DUPLICATE
            item.type == TransactionType.CREDIT -> TransactionKind.CREDIT
            item.type == TransactionType.TRANSFER -> TransactionKind.TRANSFER
            else -> TransactionKind.DEFAULT
        }
        val kindTitle: String = when (kindTitleRes(item.type, item.tags, item.instrumentType)) {
            R.string.home_kind_card_repayment -> cardRepaymentTitle
            R.string.inbox_meta_money_in -> moneyInTitle
            else -> spendTitle
        }
        val title: String = titled(item.merchantName) ?: titled(item.accountDisplayName) ?: kindTitle
        val autoFiled: String? = autoFiledLabel?.takeIf {
            item.tags.contains(FamiliarSpendAutoApprove.AUTO_FILED_TAG)
        }
        return TransactionRowModel(
            title = title,
            subtitle = listOfNotNull(categoryLabel, dateLabel, autoFiled).joinToString(" · "),
            amountMinor = item.amountMinor ?: 0L,
            kind = kind,
            categoryId = item.categoryId,
            caption = if (isAmountMissing) unparsedAmountLabel else null,
            isAmountMissing = isAmountMissing,
            emoji = categoryEmoji
        )
    }

    private fun titled(value: String?): String? {
        val trimmed: String = value?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == UNKNOWN_TITLE) {
            return null
        }
        return trimmed
    }

    private const val UNKNOWN_TITLE: String = "—"
}
