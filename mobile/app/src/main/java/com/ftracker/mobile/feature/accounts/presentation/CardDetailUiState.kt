package com.ftracker.mobile.feature.accounts.presentation

import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity
import com.ftracker.mobile.feature.accounts.data.local.StatementSummaryEntity
import com.ftracker.mobile.feature.accounts.domain.StatementCost
import com.ftracker.mobile.feature.accounts.domain.AccountGlanceMetrics
import com.ftracker.mobile.feature.accounts.domain.CardRewards
import com.ftracker.mobile.feature.insights.domain.SpendPeriod
import com.ftracker.mobile.feature.insights.domain.SpendBreakdown
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity

data class CardDetailBillSelection(
    val option: CardDetailBillOption,
    val breakdown: SpendBreakdown,
    val activity: List<TransactionEntity>,
    val paymentHistory: List<TransactionEntity>,
    val amountMinor: Long
)

data class CardDetailUiState(
    val isReady: Boolean = false,
    val account: AccountEntity? = null,
    val metrics: AccountGlanceMetrics? = null,
    val activity: List<TransactionEntity> = emptyList(),
    /** More activity rows exist beyond [activity]; "Show more" loads the next page. */
    val hasMoreActivity: Boolean = false,
    val categories: List<LedgerCategory> = emptyList(),
    /** Every account, for the activity edit dialog's account picker. */
    val accounts: List<AccountEntity> = emptyList(),
    val statements: List<CardStatementEntity> = emptyList(),
    val billOptions: List<CardDetailBillOption> = emptyList(),
    val selectedBill: CardDetailBillSelection? = null,
    val sinceLastBill: CardDetailBillSelection? = null,
    val bankSpendMinor: Long = 0L,
    val bankMoneyInMinor: Long = 0L,
    val bankMovedInMinor: Long = 0L,
    val bankCardBillsMinor: Long = 0L,
    val bankOtherTransfersMinor: Long = 0L,
    val bankCategoryTotals: Map<String?, Long> = emptyMap(),
    /** Credit cards only. Period is [rewardsCycle] when the statement day is known, else the IST calendar month. */
    val rewards: CardRewards? = null,
    val rewardsCycle: SpendPeriod.CardCycle? = null,
    /** This card's live entries, newest first. */
    val rewardEntries: List<RewardEntryEntity> = emptyList(),
    /** Credit cards only: the latest imported statement's charges beside its rewards. */
    val lastStatement: StatementSummaryEntity? = null,
    val lastStatementCost: StatementCost? = null
)
