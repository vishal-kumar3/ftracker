package com.ftracker.mobile.feature.counterparties.presentation

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.ItemCounterpartyRowBinding
import com.ftracker.mobile.databinding.ItemCounterpartyTitleBinding
import com.ftracker.mobile.databinding.ItemCounterpartyUnknownBinding

sealed interface CounterpartiesListRow {
    data class Unknown(val item: UnknownCounterpartyItem) : CounterpartiesListRow
    data class Title(val text: String) : CounterpartiesListRow
    data class Named(val item: CounterpartyListItem) : CounterpartiesListRow
}

class CounterpartiesAdapter(
    private val onUnknownClick: (UnknownCounterpartyItem) -> Unit,
    private val onItemClick: (CounterpartyListItem) -> Unit
) : ListAdapter<CounterpartiesListRow, CounterpartiesAdapter.Holder>(DiffCallback) {
    sealed class Holder(view: android.view.View) : RecyclerView.ViewHolder(view) {
        class Unknown(val binding: ItemCounterpartyUnknownBinding) : Holder(binding.root)
        class Title(val binding: ItemCounterpartyTitleBinding) : Holder(binding.root)
        class Named(val binding: ItemCounterpartyRowBinding) : Holder(binding.root)
    }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is CounterpartiesListRow.Unknown -> VIEW_UNKNOWN
        is CounterpartiesListRow.Title -> VIEW_TITLE
        is CounterpartiesListRow.Named -> VIEW_NAMED
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val inflater: LayoutInflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            VIEW_UNKNOWN -> Holder.Unknown(ItemCounterpartyUnknownBinding.inflate(inflater, parent, false))
            VIEW_TITLE -> Holder.Title(ItemCounterpartyTitleBinding.inflate(inflater, parent, false))
            else -> Holder.Named(ItemCounterpartyRowBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: Holder, position: Int): Unit {
        when (val row: CounterpartiesListRow = getItem(position)) {
            is CounterpartiesListRow.Unknown -> bindUnknown((holder as Holder.Unknown).binding, row.item)
            is CounterpartiesListRow.Title -> (holder as Holder.Title).binding.root.text = row.text
            is CounterpartiesListRow.Named -> bindNamed((holder as Holder.Named).binding, row.item)
        }
    }

    private fun bindUnknown(binding: ItemCounterpartyUnknownBinding, item: UnknownCounterpartyItem): Unit {
        val resources = binding.root.resources
        binding.unknownCounterpartyTitle.text = resources.getString(R.string.organise_counterparty_unknown_title, item.vpa)
        binding.unknownCounterpartyMeta.text = resources.getQuantityString(
            R.plurals.organise_counterparty_unknown_subtitle,
            item.alertCount,
            item.alertCount
        )
        binding.root.contentDescription =
            "${binding.unknownCounterpartyTitle.text}, ${binding.unknownCounterpartyMeta.text}"
        binding.root.setOnClickListener { onUnknownClick(item) }
    }

    private fun bindNamed(binding: ItemCounterpartyRowBinding, item: CounterpartyListItem): Unit {
        binding.counterpartyRowName.text = item.name
        binding.counterpartyRowMeta.text = item.meta
        binding.counterpartyRowAvatar.text = item.name.firstOrNull()?.uppercaseChar()?.toString().orEmpty()
        binding.counterpartyRowAmount.text = item.amount
        binding.root.contentDescription = "${item.name}, ${item.meta}, ${item.amount}"
        binding.root.setOnClickListener { onItemClick(item) }
    }

    private object DiffCallback : DiffUtil.ItemCallback<CounterpartiesListRow>() {
        override fun areItemsTheSame(oldItem: CounterpartiesListRow, newItem: CounterpartiesListRow): Boolean =
            when (oldItem) {
                is CounterpartiesListRow.Unknown ->
                    newItem is CounterpartiesListRow.Unknown && oldItem.item.vpa == newItem.item.vpa
                is CounterpartiesListRow.Title -> oldItem == newItem
                is CounterpartiesListRow.Named ->
                    newItem is CounterpartiesListRow.Named && oldItem.item.id == newItem.item.id
            }

        override fun areContentsTheSame(oldItem: CounterpartiesListRow, newItem: CounterpartiesListRow): Boolean =
            oldItem == newItem
    }

    private companion object {
        const val VIEW_UNKNOWN: Int = 0
        const val VIEW_TITLE: Int = 1
        const val VIEW_NAMED: Int = 2
    }
}
