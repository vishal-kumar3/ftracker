package com.ftracker.mobile.feature.rules.presentation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.FragmentRulesBinding
import com.ftracker.mobile.databinding.ItemRuleRowBinding
import kotlinx.coroutines.launch

class RulesFragment : Fragment() {
    private var binding: FragmentRulesBinding? = null
    private val viewModel: RulesViewModel by viewModels()
    private var suppressDraftCallbacks: Boolean = false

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
        viewBinding.ruleMerchantInput.doAfterTextChanged { text ->
            if (suppressDraftCallbacks) {
                return@doAfterTextChanged
            }
            viewModel.onEvent(RulesEvent.SetDraftMerchant(text?.toString().orEmpty()))
        }
        viewBinding.ruleCategorySpinner.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    itemView: View?,
                    position: Int,
                    id: Long
                ): Unit {
                    if (suppressDraftCallbacks) {
                        return
                    }
                    val categoryId: String =
                        viewModel.uiState.value.categories.getOrNull(position)?.id ?: return
                    viewModel.onEvent(RulesEvent.SetDraftCategory(categoryId))
                }
                override fun onNothingSelected(parent: AdapterView<*>?): Unit = Unit
            }
        viewBinding.addRuleButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            viewModel.onEvent(RulesEvent.Add)
        }
        viewBinding.saveRulesButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            viewModel.onEvent(RulesEvent.Save)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state -> render(state) }
                }
                launch {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            RulesEffect.Saved -> showAnchoredSnackbar(R.string.rules_saved)
                            RulesEffect.InvalidMerchant ->
                                showAnchoredSnackbar(R.string.rules_merchant_error)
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

    private fun render(state: RulesUiState): Unit {
        val viewBinding: FragmentRulesBinding = binding ?: return
        suppressDraftCallbacks = true
        val labels: List<String> = state.categories.map { category -> category.displayLabel }
        val spinner: ArrayAdapter<String> = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            labels
        )
        viewBinding.ruleCategorySpinner.adapter = spinner
        val selected: Int = state.categories.indexOfFirst { category ->
            category.id == state.draftCategoryId
        }.coerceAtLeast(0)
        if (state.categories.isNotEmpty()) {
            viewBinding.ruleCategorySpinner.setSelection(selected)
        }
        if (viewBinding.ruleMerchantInput.text?.toString() != state.draftMerchant) {
            viewBinding.ruleMerchantInput.setText(state.draftMerchant)
        }
        suppressDraftCallbacks = false
        viewBinding.ruleRows.removeAllViews()
        val inflater: LayoutInflater = layoutInflater
        for (line in state.rules) {
            val row: ItemRuleRowBinding =
                ItemRuleRowBinding.inflate(inflater, viewBinding.ruleRows, false)
            row.ruleMerchantText.text = line.merchantContains
            row.ruleCategoryText.text = line.categoryLabel
            row.ruleDeleteButton.setOnClickListener { button ->
                HapticFeedbacks.performClick(button)
                viewModel.onEvent(RulesEvent.Remove(line.id))
            }
            viewBinding.ruleRows.addView(row.root)
        }
    }
}
