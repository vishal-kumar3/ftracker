package com.ftracker.mobile.feature.pickers.presentation

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.DialogOptionPickerBinding
import com.ftracker.mobile.databinding.ItemPickerOptionBinding
import com.ftracker.mobile.feature.pickers.domain.PickerOption
import com.ftracker.mobile.feature.pickers.domain.PickerOrdering
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object OptionPickerDialog {
    fun show(
        fragment: Fragment,
        title: String,
        options: List<PickerOption>,
        allowCustom: Boolean = false,
        initialQuery: String = "",
        onPick: (PickerOption?, String?) -> Unit
    ): Unit {
        val binding: DialogOptionPickerBinding =
            DialogOptionPickerBinding.inflate(fragment.layoutInflater)
        binding.pickerSearch.setText(initialQuery)
        val adapter: PickerAdapter = PickerAdapter(fragment, allowCustom, onPick)
        binding.pickerOptions.adapter = adapter
        adapter.setQuery(initialQuery)
        adapter.update(PickerOrdering.filter(options.sortedWith(PickerOrdering.byFrequencyThenRecent), initialQuery))
        binding.pickerSearch.doAfterTextChanged { text ->
            val query: String = text?.toString().orEmpty()
            adapter.setQuery(query)
            adapter.update(PickerOrdering.filter(options, query))
        }
        val dialog = MaterialAlertDialogBuilder(fragment.requireContext())
            .setTitle(title)
            .setView(binding.root)
            .setNegativeButton(R.string.edit_cancel, null)
            .create()
        adapter.dialog = dialog
        dialog.show()
    }

    private class PickerAdapter(
        private val fragment: Fragment,
        private val allowCustom: Boolean,
        private val onPick: (PickerOption?, String?) -> Unit
    ) : RecyclerView.Adapter<PickerAdapter.ViewHolder>() {
        var dialog: androidx.appcompat.app.AlertDialog? = null
        private var options: List<PickerOption> = emptyList()
        private var query: String = ""
        fun update(filtered: List<PickerOption>): Unit {
            options = filtered
            notifyDataSetChanged()
        }
        override fun getItemCount(): Int =
            options.size + if (allowCustom && query.isNotBlank()) 1 else 0
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
            ViewHolder(ItemPickerOptionBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        override fun onBindViewHolder(holder: ViewHolder, position: Int): Unit {
            if (position < options.size) {
                val option: PickerOption = options[position]
                holder.bind(option)
            } else {
                holder.bindCustom(query)
            }
        }
        fun setQuery(query: String): Unit {
            this.query = query
            notifyDataSetChanged()
        }
        inner class ViewHolder(private val binding: ItemPickerOptionBinding) :
            RecyclerView.ViewHolder(binding.root) {
            fun bind(option: PickerOption): Unit {
                binding.pickerLabel.text = option.label
                val used: String = if (option.usageCount > 0) {
                    fragment.getString(R.string.picker_used_count, option.usageCount)
                } else ""
                binding.pickerSubtitle.text = listOfNotNull(option.subtitle, used.takeIf { it.isNotEmpty() }).joinToString(" · ")
                binding.root.setOnClickListener {
                    onPick(option, null)
                    dialog?.dismiss()
                }
            }
            fun bindCustom(value: String): Unit {
                binding.pickerLabel.text = fragment.getString(R.string.picker_use_custom, value)
                binding.pickerSubtitle.text = ""
                binding.root.setOnClickListener {
                    onPick(null, value)
                    dialog?.dismiss()
                }
            }
        }
    }
}
