package com.ftracker.mobile.feature.counterparties.presentation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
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
import com.ftracker.mobile.databinding.FragmentCounterpartiesBinding
import com.ftracker.mobile.databinding.ItemCounterpartyUnknownBinding
import com.ftracker.mobile.databinding.ItemCounterpartyRowBinding
import kotlinx.coroutines.launch

class CounterpartiesFragment : Fragment() {
    private var binding: FragmentCounterpartiesBinding? = null
    private val viewModel: CounterpartiesViewModel by viewModels()
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentCounterpartiesBinding.inflate(inflater, container, false)
        return binding!!.root
    }
    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentCounterpartiesBinding = binding!!
        viewBinding.counterpartiesToolbar.setNavigationOnClickListener {
            findNavController().popBackStack()
        }
        viewBinding.counterpartySearchLayout.hint = getString(
            R.string.organise_counterparty_search,
            0
        )
        viewBinding.counterpartySearchInput.doAfterTextChanged { text ->
            viewModel.onEvent(CounterpartiesEvent.SetSearch(text?.toString().orEmpty()))
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state -> render(state) }
            }
        }
    }
    override fun onResume(): Unit {
        super.onResume()
        viewModel.onEvent(CounterpartiesEvent.Refresh)
    }
    override fun onDestroyView(): Unit {
        binding = null
        super.onDestroyView()
    }
    private fun render(state: CounterpartiesUiState): Unit {
        val viewBinding: FragmentCounterpartiesBinding = binding ?: return
        viewBinding.counterpartySearchLayout.hint = getString(
            R.string.organise_counterparty_search,
            state.totalNames
        )
        if (viewBinding.counterpartySearchInput.text?.toString() != state.query) {
            viewBinding.counterpartySearchInput.setText(state.query)
        }
        val (active, other) = state.items.partition { it.hasActivity }
        viewBinding.counterpartiesMonth.text = state.monthLabel
        viewBinding.counterpartiesMonth.isVisible = active.isNotEmpty()
        viewBinding.counterpartiesEmpty.isVisible = state.isEmpty
        viewBinding.counterpartiesEmpty.text = if (state.query.isBlank()) {
            getString(R.string.organise_counterparty_empty)
        } else {
            getString(R.string.organise_counterparty_no_results, state.query)
        }
        viewBinding.counterpartiesList.isVisible = active.isNotEmpty()
        viewBinding.counterpartiesOtherTitle.isVisible = other.isNotEmpty()
        viewBinding.counterpartiesOtherList.isVisible = other.isNotEmpty()
        renderRows(viewBinding.counterpartiesList, active)
        renderRows(viewBinding.counterpartiesOtherList, other)
        viewBinding.unknownCounterpartyRows.removeAllViews()
        for (item: UnknownCounterpartyItem in state.unknownItems) {
            val row: ItemCounterpartyUnknownBinding = ItemCounterpartyUnknownBinding.inflate(
                layoutInflater,
                viewBinding.unknownCounterpartyRows,
                false
            )
            row.unknownCounterpartyTitle.text = getString(R.string.organise_counterparty_unknown_title, item.vpa)
            row.unknownCounterpartyMeta.text = resources.getQuantityString(
                R.plurals.organise_counterparty_unknown_subtitle,
                item.alertCount,
                item.alertCount
            )
            row.root.contentDescription = "${row.unknownCounterpartyTitle.text}, ${row.unknownCounterpartyMeta.text}"
            row.root.setOnClickListener { LinkVpaSheet.show(this, item.vpa) { viewModel.onEvent(CounterpartiesEvent.Refresh) } }
            viewBinding.unknownCounterpartyRows.addView(row.root)
        }
    }
    private fun renderRows(group: ViewGroup, items: List<CounterpartyListItem>): Unit {
        group.removeAllViews()
        for (item: CounterpartyListItem in items) {
            val row: ItemCounterpartyRowBinding = ItemCounterpartyRowBinding.inflate(layoutInflater, group, false)
            row.counterpartyRowName.text = item.name
            row.counterpartyRowMeta.text = item.meta
            row.counterpartyRowAvatar.text = item.name.firstOrNull()?.uppercaseChar()?.toString().orEmpty()
            row.counterpartyRowAmount.text = item.amount
            row.root.contentDescription = "${item.name}, ${item.meta}, ${item.amount}"
            row.root.setOnClickListener { openCounterparty(item.id) }
            group.addView(row.root)
        }
    }
    private fun openCounterparty(id: String): Unit {
        HapticFeedbacks.performClick(requireView())
        findNavController().navigate(
            R.id.action_counterparties_to_detail,
            bundleOf(ARG_COUNTERPARTY_ID to id)
        )
    }
    companion object {
        const val ARG_COUNTERPARTY_ID: String = "counterpartyId"
    }
}
