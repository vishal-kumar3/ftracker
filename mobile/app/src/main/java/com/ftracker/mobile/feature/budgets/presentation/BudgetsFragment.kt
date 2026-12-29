package com.ftracker.mobile.feature.budgets.presentation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.core.view.isVisible
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.core.ui.components.CategoryVisuals
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.FragmentBudgetsBinding
import com.ftracker.mobile.databinding.ItemBudgetRowBinding
import kotlinx.coroutines.launch

class BudgetsFragment : Fragment() {
    private var binding: FragmentBudgetsBinding? = null
    private val viewModel: BudgetsViewModel by viewModels()
    private val renderedAmounts: MutableMap<String, String> = mutableMapOf()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentBudgetsBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentBudgetsBinding = binding!!
        viewBinding.budgetsToolbar.setNavigationOnClickListener {
            findNavController().popBackStack()
        }
        viewBinding.saveBudgetsButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            val amounts: MutableMap<String, String> = mutableMapOf()
            for (index in 0 until viewBinding.budgetRows.childCount) {
                val row = ItemBudgetRowBinding.bind(viewBinding.budgetRows.getChildAt(index))
                val categoryId: String = row.root.tag as? String ?: continue
                amounts[categoryId] = row.budgetAmountInput.text?.toString().orEmpty()
            }
            viewModel.onEvent(BudgetsEvent.Save(amounts))
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state -> render(state) }
                }
                launch {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            BudgetsEffect.Saved -> showAnchoredSnackbar(R.string.budgets_saved)
                            BudgetsEffect.InvalidAmount ->
                                showAnchoredSnackbar(R.string.budgets_amount_error)
                        }
                    }
                }
            }
        }
    }

    override fun onDestroyView(): Unit {
        binding = null
        super.onDestroyView()
    }

    private fun render(state: BudgetsUiState): Unit {
        val viewBinding: FragmentBudgetsBinding = binding ?: return
        viewBinding.budgetTotalText.text = getString(
            R.string.month_budget_total,
            MoneyFormats.formatAbsolute(state.totalBudgetMinor, "INR")
        )
        val currentIds: List<String> = (0 until viewBinding.budgetRows.childCount).mapNotNull { index: Int ->
            ItemBudgetRowBinding.bind(viewBinding.budgetRows.getChildAt(index)).root.tag as? String
        }
        val nextIds: List<String> = state.lines.map { line -> line.categoryId }
        val canReuseRows: Boolean = currentIds == nextIds
        if (!canReuseRows) {
            viewBinding.budgetRows.removeAllViews()
            renderedAmounts.clear()
        }
        val inflater: LayoutInflater = layoutInflater
        for ((index: Int, line: BudgetLine) in state.lines.withIndex()) {
            val row: ItemBudgetRowBinding = if (canReuseRows) {
                ItemBudgetRowBinding.bind(viewBinding.budgetRows.getChildAt(index))
            } else {
                ItemBudgetRowBinding.inflate(inflater, viewBinding.budgetRows, false)
            }
            row.root.tag = line.categoryId
            CategoryVisuals.bindTile(
                row.budgetCategoryTile,
                row.budgetCategoryIcon,
                row.budgetCategoryEmoji,
                CategoryVisuals.forId(line.categoryId),
                line.emoji
            )
            row.budgetCategoryText.text = line.label
            row.budgetUsuallyText.isVisible = line.usualAmountMinor != null
            row.budgetUsuallyText.text = line.usualAmountMinor?.let { amountMinor: Long ->
                getString(R.string.month_budget_usually, MoneyFormats.formatAbsolute(amountMinor, "INR"))
            }.orEmpty()
            if (!canReuseRows || (
                renderedAmounts[line.categoryId] != line.amountMajor && !row.budgetAmountInput.hasFocus()
            )) {
                row.budgetAmountInput.setText(line.amountMajor)
            }
            renderedAmounts[line.categoryId] = line.amountMajor
            row.budgetDivider.isVisible = index < state.lines.lastIndex
            if (!canReuseRows) {
                viewBinding.budgetRows.addView(row.root)
            }
        }
    }
}
