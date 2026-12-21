package com.ftracker.mobile.feature.counterparties.presentation

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.DialogLinkVpaNewBinding
import com.ftracker.mobile.databinding.ItemLinkVpaOptionBinding
import com.ftracker.mobile.databinding.SheetLinkVpaBinding
import com.ftracker.mobile.feature.pickers.domain.PickerOption
import com.ftracker.mobile.feature.pickers.domain.PickerOrdering
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

object LinkVpaSheet {
    fun show(fragment: Fragment, vpa: String, onLinked: () -> Unit = {}): Unit {
        val app: FtrackerApplication = fragment.requireActivity().application as FtrackerApplication
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val options: List<PickerOption> = app.pickerOptionsRepository.counterparties()
            val pastCount: Int = app.counterpartyRepository.countPastByVpa(vpa)
            val seenAs: String? = app.counterpartyRepository.seenAsName(vpa)
            present(fragment, app, vpa, options, pastCount, seenAs, onLinked)
        }
    }
    private fun present(
        fragment: Fragment,
        app: FtrackerApplication,
        vpa: String,
        options: List<PickerOption>,
        pastCount: Int,
        seenAs: String?,
        onLinked: () -> Unit
    ): Unit {
        val sheet: BottomSheetDialog =
            BottomSheetDialog(fragment.requireContext(), R.style.ThemeOverlay_Ftracker_BottomSheetDialog)
        val binding: SheetLinkVpaBinding = SheetLinkVpaBinding.inflate(fragment.layoutInflater)
        sheet.setContentView(binding.root)
        binding.linkVpaTitle.text = fragment.getString(R.string.link_vpa_title, vpa)
        binding.linkVpaBody.text = if (pastCount > 0 && !seenAs.isNullOrBlank()) {
            fragment.resources.getQuantityString(R.plurals.link_vpa_seen, pastCount, pastCount, seenAs)
        } else {
            fragment.getString(R.string.link_vpa_body_plain)
        }
        var selectedId: String? = options.firstOrNull()?.id
        val adapter: OptionAdapter = OptionAdapter(options, selectedId) { id -> selectedId = id }
        binding.linkVpaOptions.adapter = adapter
        binding.linkVpaSearch.doAfterTextChanged { text ->
            val query: String = text?.toString().orEmpty()
            val filtered: List<PickerOption> = PickerOrdering.filter(options, query)
            if (filtered.none { option -> option.id == selectedId }) {
                selectedId = filtered.firstOrNull()?.id
            }
            adapter.submit(filtered, selectedId)
        }
        binding.linkVpaApplyPast.isChecked = pastCount > 0
        binding.linkVpaApplyPast.text =
            fragment.resources.getQuantityString(R.plurals.link_vpa_apply, pastCount, pastCount)
        binding.linkVpaApplyPast.isEnabled = pastCount > 0
        binding.linkVpaNew.setOnClickListener {
            promptNewName(fragment) { name, kind ->
                fragment.viewLifecycleOwner.lifecycleScope.launch {
                    val created: String = app.counterpartyRepository.create(name, kind) ?: return@launch
                    selectedId = created
                    linkSelected(fragment, app, created, vpa, binding.linkVpaApplyPast.isChecked, sheet, onLinked)
                }
            }
        }
        binding.linkVpaConfirm.setOnClickListener {
            val counterpartyId: String = selectedId ?: return@setOnClickListener
            fragment.viewLifecycleOwner.lifecycleScope.launch {
                linkSelected(
                    fragment, app, counterpartyId, vpa, binding.linkVpaApplyPast.isChecked, sheet, onLinked
                )
            }
        }
        binding.linkVpaNotNow.setOnClickListener { sheet.dismiss() }
        sheet.show()
    }
    private suspend fun linkSelected(
        fragment: Fragment,
        app: FtrackerApplication,
        counterpartyId: String,
        vpa: String,
        applyToPast: Boolean,
        sheet: BottomSheetDialog,
        onLinked: () -> Unit
    ): Unit {
        app.transactionInboxRepository.linkVpa(counterpartyId, vpa, applyToPast)
        val name: String = app.counterpartyRepository.find(counterpartyId)?.displayName ?: vpa
        sheet.dismiss()
        fragment.showAnchoredSnackbar(fragment.getString(R.string.link_vpa_linked, name))
        onLinked()
    }
    private fun promptNewName(fragment: Fragment, onName: (String, String) -> Unit): Unit {
        val dialogBinding: DialogLinkVpaNewBinding =
            DialogLinkVpaNewBinding.inflate(fragment.layoutInflater)
        MaterialAlertDialogBuilder(fragment.requireContext())
            .setTitle(R.string.link_vpa_new)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.link_vpa_link) { _, _ ->
                val name: String = dialogBinding.linkVpaNewName.text?.toString().orEmpty().trim()
                if (name.isEmpty()) {
                    return@setPositiveButton
                }
                val kind: String = if (dialogBinding.linkVpaKindMerchant.isChecked) {
                    "MERCHANT"
                } else {
                    "PERSON"
                }
                onName(name, kind)
            }
            .show()
    }
    private class OptionAdapter(
        options: List<PickerOption>,
        selectedId: String?,
        private val onSelect: (String) -> Unit
    ) : RecyclerView.Adapter<OptionAdapter.Holder>() {
        private var options: List<PickerOption> = options
        private var selected: String? = selectedId
        fun submit(options: List<PickerOption>, selectedId: String?): Unit {
            this.options = options
            selected = selectedId
            notifyDataSetChanged()
        }
        override fun getItemCount(): Int = options.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemLinkVpaOptionBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        override fun onBindViewHolder(holder: Holder, position: Int): Unit {
            val option: PickerOption = options[position]
            val subtitle: String = option.subtitle.orEmpty()
            holder.binding.linkVpaOptionLabel.text = if (subtitle.isBlank()) {
                option.label
            } else {
                "${option.label} · $subtitle"
            }
            val isSelected: Boolean = option.id == selected
            holder.binding.linkVpaOptionLabel.setBackgroundResource(
                if (isSelected) R.drawable.bg_counterparty_chip else R.drawable.bg_counterparty_chip_neutral
            )
            holder.binding.linkVpaOptionLabel.setOnClickListener {
                selected = option.id
                option.id?.let(onSelect)
                notifyDataSetChanged()
            }
        }
        class Holder(val binding: ItemLinkVpaOptionBinding) : RecyclerView.ViewHolder(binding.root)
    }
}
