package com.ftracker.mobile.feature.counterparties.presentation

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.GroupedCardDecoration
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.databinding.FragmentCounterpartiesBinding
import kotlinx.coroutines.launch

class CounterpartiesFragment : Fragment() {
    private var binding: FragmentCounterpartiesBinding? = null
    private val viewModel: CounterpartiesViewModel by viewModels()
    private val adapter: CounterpartiesAdapter = CounterpartiesAdapter(
        onUnknownClick = { item ->
            LinkVpaSheet.show(this, item.vpa) { viewModel.onEvent(CounterpartiesEvent.Refresh) }
        },
        onItemClick = { item -> openCounterparty(item.id) }
    )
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
        viewBinding.counterpartiesList.layoutManager = LinearLayoutManager(requireContext())
        viewBinding.counterpartiesList.adapter = adapter
        viewBinding.counterpartiesList.addItemDecoration(createGroupDecoration(viewBinding.counterpartiesList))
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
        binding?.counterpartiesList?.adapter = null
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
        viewBinding.counterpartiesEmpty.isVisible = state.isEmpty
        viewBinding.counterpartiesEmpty.text = if (state.query.isBlank()) {
            getString(R.string.organise_counterparty_empty)
        } else {
            getString(R.string.organise_counterparty_no_results, state.query)
        }
        val rows: MutableList<CounterpartiesListRow> = mutableListOf()
        state.unknownItems.mapTo(rows) { item -> CounterpartiesListRow.Unknown(item) }
        if (active.isNotEmpty()) {
            rows.add(CounterpartiesListRow.Title(state.monthLabel))
            active.mapTo(rows) { item -> CounterpartiesListRow.Named(item) }
        }
        if (other.isNotEmpty()) {
            rows.add(CounterpartiesListRow.Title(getString(R.string.organise_counterparty_other_names)))
            other.mapTo(rows) { item -> CounterpartiesListRow.Named(item) }
        }
        adapter.submitList(rows)
    }
    private fun createGroupDecoration(list: RecyclerView): GroupedCardDecoration {
        val context: Context = list.context
        return GroupedCardDecoration(
            fillColor = ContextCompat.getColor(context, R.color.c_surface_raised),
            strokeColor = ContextCompat.getColor(context, R.color.c_border_subtle),
            radius = context.resources.getDimension(R.dimen.radius_group),
            stroke = context.resources.getDimensionPixelSize(R.dimen.comp_stroke),
            dividerInset = context.resources.getDimensionPixelSize(R.dimen.space_16),
            gapAfterGroup = 0,
            groupOf = { position: Int ->
                // The month's names and the other names are two separate cards, split by their title row.
                (adapter.currentList.getOrNull(position) as? CounterpartiesListRow.Named)?.item?.hasActivity
            }
        )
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
