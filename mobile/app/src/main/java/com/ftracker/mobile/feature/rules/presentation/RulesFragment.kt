package com.ftracker.mobile.feature.rules.presentation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.components.bindCategory
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.FragmentRulesBinding
import com.ftracker.mobile.databinding.ItemRuleRowBinding
import com.ftracker.mobile.databinding.SheetRuleEditorBinding
import com.ftracker.mobile.feature.pickers.presentation.CategorySheets
import com.ftracker.mobile.feature.transactions.domain.LedgerCategory
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.divider.MaterialDivider
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class RulesFragment : Fragment() {
    private var binding: FragmentRulesBinding? = null
    private val viewModel: RulesViewModel by viewModels()
    private var ruleSheet: BottomSheetDialog? = null
    private var ruleSheetBinding: SheetRuleEditorBinding? = null
    private var sheetCategories: List<LedgerCategory> = emptyList()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentRulesBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentRulesBinding = binding!!
        viewBinding.rulesToolbar.setNavigationOnClickListener {
            findNavController().popBackStack()
        }
        val addItem: MenuItem = viewBinding.rulesToolbar.menu.add(
            Menu.NONE,
            MENU_ADD_RULE,
            Menu.NONE,
            R.string.organise_rule_add
        ).apply {
            setIcon(R.drawable.ic_add_24)
            setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            contentDescription = getString(R.string.organise_rule_add)
        }
        viewBinding.rulesToolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == addItem.itemId) {
                openRuleEditor(null)
                true
            } else {
                false
            }
        }
        viewBinding.addRuleButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            openRuleEditor(null)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state -> render(state) }
                }
                launch {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            RulesEffect.Saved -> {
                                ruleSheet?.dismiss()
                                showAnchoredSnackbar(R.string.organise_rule_saved)
                            }
                            RulesEffect.InvalidMerchant -> {
                                ruleSheetBinding?.ruleMerchantLayout?.error =
                                    getString(R.string.organise_rule_invalid)
                            }
                            is RulesEffect.Deleted -> {
                                ruleSheet?.dismiss()
                                showAnchoredSnackbar(
                                    messageResId = R.string.organise_rule_deleted,
                                    actionLabelRes = R.string.action_undo,
                                    onAction = {
                                        viewModel.onEvent(
                                            RulesEvent.UndoDelete(effect.previous, effect.position)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroyView(): Unit {
        ruleSheet?.setOnDismissListener(null)
        ruleSheet?.dismiss()
        ruleSheet = null
        ruleSheetBinding = null
        binding = null
        super.onDestroyView()
    }

    private fun render(state: RulesUiState): Unit {
        val viewBinding: FragmentRulesBinding = binding ?: return
        viewBinding.ruleListCard.isVisible = state.rules.isNotEmpty()
        viewBinding.rulesEmptyText.isVisible = state.isLoaded && state.rules.isEmpty()
        viewBinding.addRuleButton.isEnabled = state.categories.isNotEmpty()
        viewBinding.rulesToolbar.menu.findItem(MENU_ADD_RULE)?.isEnabled = state.categories.isNotEmpty()
        viewBinding.ruleRows.removeAllViews()
        for ((index: Int, line: RuleLine) in state.rules.withIndex()) {
            if (index > 0) {
                val divider: MaterialDivider = MaterialDivider(requireContext())
                divider.layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    resources.getDimensionPixelSize(R.dimen.comp_stroke)
                )
                viewBinding.ruleRows.addView(divider)
            }
            val row: ItemRuleRowBinding = ItemRuleRowBinding.inflate(
                layoutInflater,
                viewBinding.ruleRows,
                false
            )
            row.ruleSummaryText.text = getString(
                R.string.organise_rule_row_format,
                line.merchantContains,
                line.categoryLabel
            )
            row.ruleCountText.text = resources.getQuantityString(
                R.plurals.organise_rule_month_spends,
                line.monthSpendCount,
                line.monthSpendCount,
                state.monthLabel
            )
            row.root.contentDescription = getString(
                R.string.organise_rule_edit_content_description,
                line.merchantContains,
                line.categoryLabel
            )
            row.root.setOnClickListener { tapped ->
                HapticFeedbacks.performClick(tapped)
                openRuleEditor(line.id)
            }
            viewBinding.ruleRows.addView(row.root)
        }
        renderEditor(state)
    }

    private fun openRuleEditor(ruleId: String?): Unit {
        viewModel.onEvent(RulesEvent.BeginEdit(ruleId))
        val state: RulesUiState = viewModel.uiState.value
        if (!state.isEditorOpen) {
            return
        }
        val sheet: BottomSheetDialog = BottomSheetDialog(
            requireContext(),
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        val sheetBinding: SheetRuleEditorBinding = SheetRuleEditorBinding.inflate(layoutInflater)
        this.ruleSheet = sheet
        this.ruleSheetBinding = sheetBinding
        this.sheetCategories = emptyList()
        sheet.setContentView(sheetBinding.root)
        sheetBinding.ruleEditorTitle.setText(
            if (state.editorRuleId == null) R.string.organise_rule_new else R.string.organise_rule_edit
        )
        sheetBinding.ruleMerchantInput.setText(state.editorMerchant)
        sheetBinding.ruleMerchantInput.doAfterTextChanged { text ->
            sheetBinding.ruleMerchantLayout.error = null
            viewModel.onEvent(RulesEvent.SetEditorMerchant(text?.toString().orEmpty()))
        }
        sheetBinding.ruleMoreCategories.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            val currentState: RulesUiState = viewModel.uiState.value
            CategorySheets.showCategoryPicker(
                fragment = this,
                categories = currentState.categories,
                selectedCategoryId = currentState.editorCategoryId,
                onSelect = { categoryId ->
                    viewModel.onEvent(RulesEvent.SetEditorCategory(categoryId))
                }
            )
        }
        sheetBinding.ruleSaveButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            viewModel.onEvent(RulesEvent.SaveEditor)
        }
        sheetBinding.ruleDeleteButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            showDeleteConfirmation(state.editorRuleId ?: return@setOnClickListener)
        }
        sheetBinding.ruleEditorClose.setOnClickListener { sheet.dismiss() }
        sheet.setOnDismissListener {
            if (ruleSheet === sheet) {
                ruleSheet = null
                ruleSheetBinding = null
                sheetCategories = emptyList()
                viewModel.onEvent(RulesEvent.CloseEditor)
            }
        }
        renderEditor(state)
        sheet.show()
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
    }

    private fun renderEditor(state: RulesUiState): Unit {
        val editor: SheetRuleEditorBinding = ruleSheetBinding ?: return
        editor.ruleMatchesText.text = resources.getQuantityString(
            R.plurals.organise_rule_matches_waiting,
            state.editorInboxMatches,
            state.editorInboxMatches
        )
        if (sheetCategories != state.categories) {
            renderCategoryChips(editor, state)
            sheetCategories = state.categories
        }
        for (index: Int in 0 until editor.ruleCategoryChips.childCount) {
            val chip: View = editor.ruleCategoryChips.getChildAt(index)
            if (chip is Chip) {
                chip.isChecked = chip.tag == state.editorCategoryId
            }
        }
        editor.ruleDeleteButton.isVisible = state.editorRuleId != null
    }

    private fun renderCategoryChips(editor: SheetRuleEditorBinding, state: RulesUiState): Unit {
        editor.ruleCategoryChips.removeAllViews()
        val byId: Map<String, LedgerCategory> = state.categories.associateBy { category -> category.id }
        val preferredIds: List<String> = listOf("shopping", "groceries", "bills", "dining", "transport", "health")
        val quickCategories: List<LedgerCategory> = (
            listOfNotNull(byId[state.editorCategoryId]) +
                preferredIds.mapNotNull { id -> byId[id] }.filter { category ->
                    category.id != state.editorCategoryId
                }
            ).distinctBy { category -> category.id }
            .take(3)
        for (category: LedgerCategory in quickCategories) {
            val chip: Chip = Chip(requireContext()).apply {
                tag = category.id
                isCheckable = true
                isChecked = category.id == state.editorCategoryId
                minimumHeight = resources.getDimensionPixelSize(R.dimen.min_touch_target)
                bindCategory(
                    categoryId = category.id,
                    label = category.label,
                    emoji = category.emoji.takeUnless { category.isBuiltIn }
                )
                setOnClickListener {
                    viewModel.onEvent(RulesEvent.SetEditorCategory(category.id))
                }
            }
            editor.ruleCategoryChips.addView(chip)
        }
    }

    private fun showDeleteConfirmation(ruleId: String): Unit {
        MaterialAlertDialogBuilder(requireContext())
            .setMessage(R.string.organise_rule_delete_confirm)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.organise_rule_delete) { _, _ ->
                viewModel.onEvent(RulesEvent.DeleteRule(ruleId))
            }
            .show()
    }

    private companion object {
        const val MENU_ADD_RULE: Int = 1
    }
}
