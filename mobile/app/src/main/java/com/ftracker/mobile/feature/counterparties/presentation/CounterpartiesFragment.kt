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
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.databinding.FragmentCounterpartiesBinding
import com.ftracker.mobile.databinding.ItemCounterpartyUnknownBinding
import com.ftracker.mobile.databinding.ItemCounterpartyRowBinding
import kotlinx.coroutines.launch

class CounterpartiesFragment : Fragment() {
    private var binding: FragmentCounterpartiesBinding? = null
    private val viewModel: CounterpartiesViewModel by viewModels()
    private val adapter: CounterpartyAdapter = CounterpartyAdapter { id ->
        HapticFeedbacks.performClick(requireView())
        findNavController().navigate(
            R.id.action_counterparties_to_detail,
            bundleOf(ARG_COUNTERPARTY_ID to id)
        )
    }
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
        viewBinding.counterpartiesList.adapter = adapter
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
        viewBinding.counterpartiesMonth.text = state.monthLabel
        viewBinding.counterpartiesMonth.isVisible = state.items.isNotEmpty()
        viewBinding.counterpartiesEmpty.isVisible = state.isEmpty
        viewBinding.counterpartiesEmpty.text = if (state.query.isBlank()) {
            getString(R.string.organise_counterparty_empty)
        } else {
            getString(R.string.organise_counterparty_no_results, state.query)
        }
        viewBinding.counterpartiesList.isVisible = state.items.isNotEmpty()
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
        adapter.submit(state.items)
    }
    private class CounterpartyAdapter(
        private val onOpen: (String) -> Unit
    ) : RecyclerView.Adapter<CounterpartyAdapter.Holder>() {
        private var items: List<CounterpartyListItem> = emptyList()
        fun submit(items: List<CounterpartyListItem>): Unit {
            this.items = items
            notifyDataSetChanged()
        }
        override fun getItemCount(): Int = items.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemCounterpartyRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        override fun onBindViewHolder(holder: Holder, position: Int): Unit = holder.bind(items[position], onOpen)
        class Holder(private val binding: ItemCounterpartyRowBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(item: CounterpartyListItem, onOpen: (String) -> Unit): Unit {
                binding.counterpartyRowName.text = item.name
                binding.counterpartyRowMeta.text = item.meta
                binding.counterpartyRowAvatar.text = item.name.firstOrNull()?.uppercaseChar()?.toString().orEmpty()
                binding.counterpartyRowAmount.text = item.amount
                binding.root.contentDescription = "${item.name}, ${item.meta}, ${item.amount}"
                binding.root.setOnClickListener { onOpen(item.id) }
            }
        }
    }
    companion object {
        const val ARG_COUNTERPARTY_ID: String = "counterpartyId"
    }
}
