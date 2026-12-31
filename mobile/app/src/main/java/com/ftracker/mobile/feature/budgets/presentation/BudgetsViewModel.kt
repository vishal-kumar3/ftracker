package com.ftracker.mobile.feature.budgets.presentation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.budgets.domain.BudgetableCategories
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRecommendations
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetRow
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetStore
import com.ftracker.mobile.feature.transactions.domain.CategoryStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode

class BudgetsViewModel(
    application: Application
) : AndroidViewModel(application) {
    private val app: FtrackerApplication = application as FtrackerApplication
    private val budgetStore: CategoryBudgetStore = app.categoryBudgetStore
    private val categoryStore: CategoryStore = app.categoryStore
    private val accountRepository: AccountRepository = app.accountRepository
    private val mutableUiState: MutableStateFlow<BudgetsUiState> = MutableStateFlow(BudgetsUiState())
    val uiState: StateFlow<BudgetsUiState> = mutableUiState.asStateFlow()
    private val mutableEffects: MutableSharedFlow<BudgetsEffect> = MutableSharedFlow()
    val effects: SharedFlow<BudgetsEffect> = mutableEffects.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(
                categoryStore.observeCategories(),
                budgetStore.observeBudgets(),
                accountRepository.observeActiveTransactions()
            ) { categories, budgets, transactions ->
                val amounts: Map<String, Long> = budgets.associate { row ->
                    row.categoryId to row.amountMinor
                }
                val usualAmounts: Map<String, Long> =
                    CategoryBudgetRecommendations.usualSpendMinor(transactions, System.currentTimeMillis())
                val lines: List<BudgetLine> = categories.filter { category ->
                    BudgetableCategories.isBudgetable(category.id)
                }
                    .map { category ->
                        BudgetLine(
                            categoryId = category.id,
                            label = category.displayLabel,
                            amountMajor = amounts[category.id]?.let { minor -> formatMajor(minor) }
                                .orEmpty(),
                            usualAmountMinor = usualAmounts[category.id],
                            emoji = category.emoji
                        )
                    }
                BudgetsUiState(
                    lines = lines,
                    totalBudgetMinor = budgets.sumOf { row -> row.amountMinor }
                )
            }.flowOn(Dispatchers.Default).collect { state -> mutableUiState.value = state }
        }
    }

    fun onEvent(event: BudgetsEvent): Unit {
        when (event) {
            is BudgetsEvent.Save -> viewModelScope.launch { save(event.amountsByCategoryId) }
        }
    }

    private suspend fun save(amountsByCategoryId: Map<String, String>): Unit {
        val nowEpochMs: Long = System.currentTimeMillis()
        val next: MutableList<CategoryBudgetRow> = mutableListOf()
        for ((categoryId, raw) in amountsByCategoryId) {
            if (!BudgetableCategories.isBudgetable(categoryId)) {
                continue
            }
            val trimmed: String = raw.trim()
            if (trimmed.isBlank()) {
                continue
            }
            val amountMinor: Long? = parseAmountMinor(trimmed)
            if (amountMinor == null) {
                mutableEffects.emit(BudgetsEffect.InvalidAmount)
                return
            }
            if (amountMinor > 0L) {
                next.add(
                    CategoryBudgetRow(
                        categoryId = categoryId,
                        amountMinor = amountMinor,
                        updatedAtEpochMs = nowEpochMs
                    )
                )
            }
        }
        budgetStore.replaceBudgets(next)
        mutableEffects.emit(BudgetsEffect.Saved)
    }

    private fun formatMajor(amountMinor: Long): String {
        return BigDecimal(amountMinor).movePointLeft(2).stripTrailingZeros().toPlainString()
    }

    private fun parseAmountMinor(value: String): Long? {
        val parsed: BigDecimal = value.toBigDecimalOrNull() ?: return null
        if (parsed < BigDecimal.ZERO || parsed.scale() > 2) {
            return null
        }
        return parsed.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact()
    }
}
