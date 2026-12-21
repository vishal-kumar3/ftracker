package com.ftracker.mobile.feature.counterparties.presentation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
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
        viewBinding.counterpartiesEmpty.isVisible = state.isEmpty
        viewBinding.counterpartiesList.isVisible = !state.isEmpty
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
                binding.root.contentDescription = "${item.name}, ${item.meta}"
                binding.root.setOnClickListener { onOpen(item.id) }
            }
        }
    }
    companion object {
        const val ARG_COUNTERPARTY_ID: String = "counterpartyId"
    }
}
