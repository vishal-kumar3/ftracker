package com.ftracker.mobile.feature.home.presentation

import android.content.Context
import com.ftracker.mobile.R
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.DueGroupId
import com.ftracker.mobile.feature.accounts.domain.DueTimelineItem
import com.ftracker.mobile.feature.home.domain.HomeAccountDigest
import com.ftracker.mobile.feature.home.domain.HomeLine
import com.ftracker.mobile.feature.home.domain.PeriodSpendComparison
import com.ftracker.mobile.feature.home.domain.PeriodSpendSummary
import com.ftracker.mobile.feature.home.domain.RepeatStreak
import com.ftracker.mobile.feature.insights.domain.ComparisonBasis
import com.ftracker.mobile.feature.insights.domain.SpendComparisonResult
import com.ftracker.mobile.feature.insights.domain.SpendLabels
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

data class HomeChip(val text: String, val iconRes: Int, val colorRes: Int, val backgroundRes: Int)

data class HomeAction(val label: String, val isFilled: Boolean, val onClick: () -> Unit)

/** Everything under the deck for the selected page. */
data class HomePageContent(
    val action: HomeAction,
    val amount: String? = null,
    val amountDescription: String? = null,
    val chip: HomeChip? = null,
    val note: String? = null,
    val rows: List<HomeRow> = emptyList(),
    /** True when [amount] holds words rather than money and needs the smaller title style. */
    val isAmountHeadline: Boolean = false
)

interface HomeNavigation {
    fun openMonth(): Unit
    fun openInbox(): Unit
    fun openAccount(accountId: String): Unit
    fun recordPayment(statementId: String): Unit
    fun addAccount(): Unit
    fun addSpend(): Unit
    fun openPhone(): Unit
    fun openBudgets(): Unit
    fun turnOnAutoApprove(): Unit
}

object HomeDates {
    fun weekdayDayMonth(epochMs: Long): String = format(epochMs, "EEEE d MMMM")

    fun dayMonth(epochMs: Long): String = format(epochMs, "d MMMM")

    fun shortDayMonth(epochMs: Long): String = format(epochMs, "d MMM")

    fun month(epochMs: Long): String = format(epochMs, "MMMM")

    fun daysUntil(epochMs: Long, nowEpochMs: Long): Int =
        ChronoUnit.DAYS.between(SpendPeriod.istDate(nowEpochMs), SpendPeriod.istDate(epochMs)).toInt()

    private fun format(epochMs: Long, pattern: String): String =
        DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
            .withZone(SpendPeriod.IST)
            .format(Instant.ofEpochMilli(epochMs))
}

class HomePageBuilder(
    private val context: Context,
    private val state: HomeUiState,
    private val navigation: HomeNavigation
) {
    private val hasCaptureIssue: Boolean = !state.isListenerEnabled || !state.isCaptureLikelyAlive
    private val openBills: List<DueTimelineItem> =
        state.dueTimelineItems.filter { item -> item.outstandingMinor > 0L }

    fun build(page: HomeDeckPage): HomePageContent? {
        val summary: PeriodSpendSummary = state.periodSpend ?: return null
        val content: HomePageContent = when (page.type) {
            HomeDeckPageType.MONTH, HomeDeckPageType.ACCOUNT ->
                if (HomeAttention.isWaitingForFirstAlert(state)) return waiting() else spendPage(page, summary) ?: return null
            HomeDeckPageType.ADD_ACCOUNT -> HomePageContent(
                action = HomeAction(string(R.string.home_add_account), true, navigation::addAccount)
            )
        }
        // The capture notice takes the rows' place, so the totals are not read as complete.
        return if (hasCaptureIssue && page.type != HomeDeckPageType.ADD_ACCOUNT) {
            content.copy(rows = emptyList(), action = content.action.copy(isFilled = false))
        } else {
            content
        }
    }

    private fun spendPage(page: HomeDeckPage, summary: PeriodSpendSummary): HomePageContent? {
        if (page.type == HomeDeckPageType.MONTH) {
            return month(summary)
        }
        val account: AccountEntity = state.accounts.firstOrNull { row -> row.id == page.accountId } ?: return null
        return if (account.kind == "CREDIT_CARD") card(account) else bank(account)
    }

    private fun waiting(): HomePageContent {
        val rows: MutableList<HomeRow> = mutableListOf()
        if (!state.isBatteryUnrestricted) {
            rows.add(
                HomeRow(
                    title = string(R.string.home_waiting_battery),
                    subtitle = string(R.string.home_waiting_battery_hint),
                    iconRes = R.drawable.ic_home_warning,
                    onClick = navigation::openPhone
                )
            )
        }
        if (state.categoryBudgets.isEmpty()) {
            rows.add(
                HomeRow(
                    title = string(R.string.home_waiting_budget),
                    subtitle = string(R.string.home_waiting_budget_hint),
                    iconRes = R.drawable.ic_wallet,
                    onClick = navigation::openBudgets
                )
            )
        }
        return HomePageContent(
            action = HomeAction(string(R.string.home_waiting_add_cash), true, navigation::addSpend),
            amount = string(R.string.home_waiting_title),
            note = string(R.string.home_waiting_body),
            rows = rows,
            isAmountHeadline = true
        )
    }

    private fun autoApproveRow(): HomeRow? {
        val streak: RepeatStreak = state.repeatStreak?.takeIf { !state.isAutoApproveEnabled } ?: return null
        val label: String = state.categories.firstOrNull { category -> category.id == streak.categoryId }?.label
            ?: return null
        return HomeRow(
            title = string(R.string.home_row_auto_approve),
            subtitle = context.getString(R.string.home_row_auto_approve_hint, label, streak.count),
            value = string(R.string.home_row_auto_approve_action),
            isValueUnderlined = true,
            iconRes = R.drawable.ic_sparkles,
            onClick = navigation::turnOnAutoApprove
        )
    }

    private fun caughtUpSubtitle(): String {
        val approved: Int = state.approvedTodayCount
        val removed: Int = state.removedTodayCount
        return when {
            approved > 0 && removed > 0 -> context.getString(R.string.home_row_done_today, approved, removed)
            approved > 0 -> context.getString(R.string.home_row_approved_today, approved)
            removed > 0 -> context.getString(R.string.home_row_removed_today, removed)
            else -> string(R.string.home_row_all_caught_up_hint)
        }
    }

    private fun month(summary: PeriodSpendSummary): HomePageContent {
        val isAllClear: Boolean = HomeAttention.showsAllClear(state)
        val rows: MutableList<HomeRow> = mutableListOf()
        if (isAllClear) {
            rows.add(
                HomeRow(
                    title = string(R.string.home_row_all_caught_up),
                    subtitle = caughtUpSubtitle(),
                    iconRes = R.drawable.ic_v3_check,
                    onClick = navigation::openInbox
                )
            )
            nextBillRow(null)?.let { row -> rows.add(row) }
            autoApproveRow()?.let { row -> rows.add(row) }
        } else {
            state.digest.oneOff?.let { line: HomeLine ->
                rows.add(
                    HomeRow(
                        title = string(R.string.home_row_everyday),
                        subtitle = string(R.string.home_row_everyday_hint),
                        value = money(state.digest.everydayMinor),
                        iconRes = R.drawable.ic_arrow_left_right,
                        onClick = navigation::openMonth
                    )
                )
                rows.add(
                    HomeRow(
                        title = string(R.string.home_row_one_off),
                        subtitle = nameAndDate(line),
                        value = money(line.amountMinor),
                        iconRes = R.drawable.ic_v3_calendar,
                        onClick = navigation::openMonth
                    )
                )
            }
            pendingRow()?.let { row -> rows.add(row) }
        }
        val budgetMinor: Long? = summary.comparisonMinor
            ?.takeIf { summary.comparison == PeriodSpendComparison.BUDGET }
        val available: String? = summary.comparisonMinor
            ?.takeIf { summary.comparison == PeriodSpendComparison.AVAILABLE }
            ?.let { amount -> context.getString(R.string.home_deck_available, money(amount)) }
        val scopeNote: String? = state.scopeName?.let { name -> context.getString(R.string.home_month_scope_only, name) }
        return HomePageContent(
            action = HomeAction(string(R.string.home_deck_see_month), !isAllClear, navigation::openMonth),
            amount = money(summary.spendMinor),
            amountDescription = context.getString(R.string.home_deck_period_spent, money(summary.spendMinor)),
            chip = budgetMinor?.let { budget -> budgetChip(summary.spendMinor, budget) },
            note = listOfNotNull(scopeNote, available, delta()).joinToString(" · ").ifEmpty { null },
            rows = rows
        )
    }

    private fun card(account: AccountEntity): HomePageContent {
        val digest: HomeAccountDigest = state.digest.accounts[account.id] ?: HomeAccountDigest()
        val dueItem: DueTimelineItem? = openBills.filter { item -> item.account?.id == account.id }
            .minByOrNull { item -> item.statement.dueDateEpochMs }
        val rows: MutableList<HomeRow> = mutableListOf()
        if (dueItem != null) {
            val due: Long = dueItem.statement.dueDateEpochMs
            val days: Int = HomeDates.daysUntil(due, state.nowEpochMs)
            val sinceMinor: Long? = digest.sinceBillMinor
            val sinceEpochMs: Long? = digest.sinceBillEpochMs
            if (sinceMinor != null && sinceEpochMs != null) {
                rows.add(
                    HomeRow(
                        title = string(R.string.home_row_since_bill),
                        subtitle = context.getString(
                            R.string.home_row_since_bill_hint,
                            HomeDates.shortDayMonth(sinceEpochMs)
                        ),
                        value = money(sinceMinor, account.currencyCode),
                        iconRes = R.drawable.ic_inbox_cards,
                        onClick = { navigation.openAccount(account.id) }
                    )
                )
            }
            pendingRow()?.let { row -> rows.add(row) }
            nextBillRow(account.id)?.let { row -> rows.add(row) }
            val isPast: Boolean = days < 0
            return HomePageContent(
                action = HomeAction(string(R.string.home_deck_paid_bill), true) {
                    navigation.recordPayment(dueItem.statement.id)
                },
                amount = money(dueItem.outstandingMinor, account.currencyCode),
                amountDescription = context.getString(
                    R.string.home_outstanding_description,
                    money(dueItem.outstandingMinor, account.currencyCode)
                ),
                chip = if (isPast) {
                    HomeChip(
                        context.resources.getQuantityString(R.plurals.home_days_past, -days, -days),
                        R.drawable.ic_home_warning,
                        R.color.c_status_warning,
                        R.color.c_status_warning_subtle
                    )
                } else {
                    null
                },
                note = when {
                    isPast -> context.getString(R.string.home_was_due, HomeDates.weekdayDayMonth(due))
                    days == 0 -> context.getString(R.string.home_due_today, HomeDates.weekdayDayMonth(due))
                    else -> context.resources.getQuantityString(
                        R.plurals.home_due_in_days,
                        days,
                        days,
                        HomeDates.weekdayDayMonth(due)
                    )
                },
                rows = rows
            )
        }
        val paid = digest.paidToday
        val spendMinor: Long = digest.sinceBillMinor?.takeIf { paid != null }
            ?: state.accountSpendMinor[account.id] ?: 0L
        if (paid != null) {
            rows.add(
                HomeRow(
                    title = string(R.string.home_row_payment),
                    subtitle = string(R.string.home_row_payment_hint),
                    value = money(paid.paidMinor, account.currencyCode),
                    iconRes = R.drawable.ic_v3_check,
                    iconTintRes = R.color.c_status_success,
                    onClick = { navigation.openAccount(account.id) }
                )
            )
        }
        pendingRow()?.let { row -> rows.add(row) }
        val next: DueTimelineItem? = openBills.firstOrNull { item -> item.account?.id != account.id }
        if (paid == null) {
            nextBillRow(account.id)?.let { row -> rows.add(row) }
        }
        val nextAccount: AccountEntity? = next?.account?.takeIf { paid != null }
        return HomePageContent(
            action = if (nextAccount != null) {
                HomeAction(context.getString(R.string.home_see_due_next, nextAccount.displayName), false) {
                    navigation.openAccount(nextAccount.id)
                }
            } else {
                HomeAction(string(R.string.home_deck_open_account), false) { navigation.openAccount(account.id) }
            },
            amount = money(spendMinor, account.currencyCode),
            chip = paid?.let { statement ->
                HomeChip(
                    context.getString(
                        R.string.home_bill_paid_chip,
                        HomeDates.month(statement.statementDateEpochMs ?: statement.dueDateEpochMs)
                    ),
                    R.drawable.ic_v3_check,
                    R.color.c_status_success,
                    R.color.c_money_credit_subtle
                )
            },
            note = if (paid != null) {
                string(R.string.home_next_bill_so_far)
            } else {
                context.getString(R.string.home_deck_spent_from, account.displayName, state.periodName)
            },
            rows = rows
        )
    }

    private fun bank(account: AccountEntity): HomePageContent {
        val digest: HomeAccountDigest = state.digest.accounts[account.id] ?: HomeAccountDigest()
        val rows: MutableList<HomeRow> = mutableListOf()
        digest.moneyIn?.let { line: HomeLine ->
            rows.add(
                HomeRow(
                    title = string(R.string.home_row_money_in),
                    subtitle = nameAndDate(line),
                    value = context.getString(
                        R.string.home_row_money_in_value,
                        money(line.amountMinor, account.currencyCode)
                    ),
                    iconRes = R.drawable.ic_arrow_down_left,
                    onClick = { navigation.openAccount(account.id) }
                )
            )
        }
        digest.billsPaid?.let { line: HomeLine ->
            rows.add(
                HomeRow(
                    title = string(R.string.home_row_bills_paid),
                    subtitle = string(R.string.home_row_bills_paid_hint),
                    value = money(line.amountMinor, account.currencyCode),
                    iconRes = R.drawable.ic_inbox_cards,
                    onClick = { navigation.openAccount(account.id) }
                )
            )
        }
        digest.pending?.let { line: HomeLine ->
            rows.add(pendingRow(context.getString(R.string.home_row_pending_here, line.count), line))
        }
        return HomePageContent(
            action = HomeAction(string(R.string.home_see_in_out), false) { navigation.openAccount(account.id) },
            amount = money(state.accountSpendMinor[account.id] ?: 0L, account.currencyCode),
            note = context.getString(R.string.home_deck_spent_from, account.displayName, state.periodName),
            rows = rows
        )
    }

    private fun pendingRow(): HomeRow? = state.digest.pending?.let { line: HomeLine ->
        pendingRow(context.getString(R.string.home_deck_pending, line.count), line)
    }

    private fun pendingRow(title: String, line: HomeLine): HomeRow = HomeRow(
        title = title,
        subtitle = string(R.string.home_row_pending_hint),
        value = money(line.amountMinor).takeIf { line.amountMinor > 0L },
        iconRes = R.drawable.ic_inbox,
        iconTintRes = R.color.c_status_warning,
        onClick = navigation::openInbox
    )

    private fun nextBillRow(excludedAccountId: String?): HomeRow? {
        val item: DueTimelineItem = openBills.firstOrNull { row -> row.account?.id != excludedAccountId }
            ?: return null
        val account: AccountEntity = item.account ?: return null
        return HomeRow(
            title = if (excludedAccountId == null) {
                context.getString(R.string.home_row_next_bill, account.displayName)
            } else {
                account.displayName
            },
            subtitle = context.getString(
                if (item.group == DueGroupId.OVERDUE) R.string.home_was_due else R.string.home_row_due_on,
                HomeDates.weekdayDayMonth(item.statement.dueDateEpochMs)
            ),
            value = money(item.outstandingMinor, account.currencyCode),
            iconRes = R.drawable.ic_inbox_cards,
            onClick = { navigation.openAccount(account.id) }
        )
    }

    private fun budgetChip(spendMinor: Long, budgetMinor: Long): HomeChip {
        val isOver: Boolean = spendMinor > budgetMinor
        return HomeChip(
            context.getString(
                if (isOver) R.string.home_over_budget else R.string.home_under_budget,
                money(abs(spendMinor - budgetMinor))
            ),
            if (isOver) R.drawable.ic_home_trend_up else R.drawable.ic_v3_check,
            if (isOver) R.color.c_status_overdue else R.color.c_status_success,
            if (isOver) R.color.c_status_overdue_subtle else R.color.c_money_credit_subtle
        )
    }

    /** "₹5,781 more than Nov"; nothing when the compared period has no spend to compare with. */
    private fun delta(): String? {
        val result: SpendComparisonResult = state.comparison ?: return null
        val basis: ComparisonBasis = state.resolvedChoice?.basis ?: return null
        if (result.deltaMinor == 0L || result.comparison.netMinor == 0L) {
            return null
        }
        val today: LocalDate = SpendPeriod.istDate(state.nowEpochMs)
        val single: SpendPeriod? = (basis as? ComparisonBasis.Single)?.period
        val label: String = if (single != null && single.startDate.dayOfMonth == 1 &&
            single.endDateExclusive == single.startDate.plusMonths(1)
        ) {
            single.startDate.format(DateTimeFormatter.ofPattern("MMM", Locale.getDefault()))
        } else {
            SpendLabels.comparison(basis, today, Locale.getDefault(), ResSpendLabelText(context.resources))
        }
        return context.getString(
            if (result.deltaMinor > 0L) R.string.home_delta_more else R.string.home_delta_less,
            money(abs(result.deltaMinor)),
            label
        )
    }

    private fun nameAndDate(line: HomeLine): String = listOfNotNull(
        line.name?.takeIf { name -> name.isNotBlank() },
        line.dateEpochMs?.let { epochMs -> HomeDates.shortDayMonth(epochMs) }
    ).joinToString(", ")

    private fun money(amountMinor: Long, currencyCode: String = "INR"): String =
        HomeMoney.format(amountMinor, currencyCode)

    private fun string(resId: Int): String = context.getString(resId)
}
