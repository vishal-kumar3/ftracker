package com.ftracker.mobile.feature.counterparties.presentation

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.ItemLinkVpaOptionBinding
import com.ftracker.mobile.databinding.SheetLinkVpaAddBinding
import com.ftracker.mobile.databinding.SheetLinkVpaBinding
import com.ftracker.mobile.feature.pickers.domain.PickerOption
import com.ftracker.mobile.feature.pickers.domain.PickerOrdering
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.launch

object LinkVpaSheet {
    private const val OWN_ID_PREFIX: String = "own:"

    /** "Who is this UPI ID": pick an existing name, or make a new one from the alert or the search text. */
    fun show(fragment: Fragment, vpa: String, onLinked: () -> Unit = {}): Unit {
        val app: FtrackerApplication = fragment.requireActivity().application as FtrackerApplication
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val options: List<PickerOption> = app.pickerOptionsRepository.counterparties()
            val pastCount: Int = app.counterpartyRepository.countPastByVpa(vpa)
            val seenAs: String? = app.counterpartyRepository.seenAsName(vpa)
            val ownRows: List<OptionRow> = app.accountRepository.listActiveAccounts()
                .filter { account ->
                    account.isOwnAccount && account.isApproved && !account.isArchived &&
                        account.deletedAtEpochMs == null && account.kind in setOf("BANK", "DEBIT_CARD")
                }
                .map { account ->
                    OptionRow(
                        id = OWN_ID_PREFIX + account.id,
                        label = fragment.getString(R.string.organise_link_me, account.displayName),
                        subtitle = fragment.getString(R.string.organise_link_me_hint)
                    )
                }
            val name: String? = seenAs?.trim()?.takeIf { it.isNotEmpty() }
            present(fragment, app, vpa, options, ownRows, pastCount, name, onLinked)
        }
    }

    /** The merchant page variant: the name is known, the UPI ID is typed. */
    fun showAdd(fragment: Fragment, name: String, onLink: (vpa: String, applyToPast: Boolean) -> Unit): Unit {
        val sheet: BottomSheetDialog = newSheet(fragment)
        val binding: SheetLinkVpaAddBinding = SheetLinkVpaAddBinding.inflate(fragment.layoutInflater)
        sheet.setContentView(binding.root)
        binding.linkVpaAddConfirm.text = fragment.getString(R.string.organise_link_to, name)
        binding.linkVpaAddConfirm.isEnabled = false
        binding.linkVpaAddInput.doAfterTextChanged { text ->
            binding.linkVpaAddConfirm.isEnabled = !text?.toString().isNullOrBlank()
        }
        binding.linkVpaAddConfirm.setOnClickListener {
            val vpa: String = binding.linkVpaAddInput.text?.toString().orEmpty().trim()
            sheet.dismiss()
            onLink(vpa, binding.linkVpaAddApplyPast.isChecked)
        }
        binding.linkVpaAddNotNow.setOnClickListener { sheet.dismiss() }
        binding.linkVpaAddClose.setOnClickListener { sheet.dismiss() }
        sheet.show()
    }

    private fun newSheet(fragment: Fragment): BottomSheetDialog {
        val sheet: BottomSheetDialog =
            BottomSheetDialog(fragment.requireContext(), R.style.ThemeOverlay_Ftracker_BottomSheetDialog)
        sheet.behavior.skipCollapsed = true
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        return sheet
    }

    private fun present(
        fragment: Fragment,
        app: FtrackerApplication,
        vpa: String,
        options: List<PickerOption>,
        ownRows: List<OptionRow>,
        pastCount: Int,
        seenAs: String?,
        onLinked: () -> Unit
    ): Unit {
        val sheet: BottomSheetDialog = newSheet(fragment)
        val binding: SheetLinkVpaBinding = SheetLinkVpaBinding.inflate(fragment.layoutInflater)
        sheet.setContentView(binding.root)
        binding.linkVpaTitle.text = fragment.getString(R.string.link_vpa_title, vpa)
        binding.linkVpaBody.text = if (pastCount > 0 && seenAs != null) {
            fragment.resources.getQuantityString(R.plurals.organise_link_seen, pastCount, pastCount, seenAs)
        } else {
            fragment.getString(R.string.link_vpa_body_plain)
        }
        val known: PickerOption? = options.firstOrNull { it.label.equals(seenAs, ignoreCase = true) }
        // Nothing is preselected unless the alert names someone, so a stray tap cannot link the wrong name.
        var selectedId: String? = known?.id
        var isNewSelected: Boolean = known == null && seenAs != null
        var newName: String? = seenAs
        var shown: List<PickerOption> = options
        val adapter = OptionAdapter { row ->
            selectedId = row.id
            isNewSelected = row.id == null
        }
        val ownLabelPrefix: String = fragment.getString(R.string.organise_link_me, "")
        fun render(): Unit {
            val query: String = binding.linkVpaSearch.text?.toString().orEmpty().trim()
            newName = query.ifEmpty { seenAs }
            val hasExactMatch: Boolean = options.any { it.label.equals(newName, ignoreCase = true) }
            val newRow: OptionRow? = if (hasExactMatch) null else newRow(fragment, newName, query.isEmpty())
            if (newRow == null) {
                isNewSelected = false
            }
            val shownOwnRows: List<OptionRow> = ownRows.filter { it.label.contains(query, ignoreCase = true) }
            val rows: List<OptionRow> = listOfNotNull(newRow) + shownOwnRows +
                shown.map { OptionRow(it.id, it.label, it.subtitle) }
            adapter.submit(rows, selectedId, isNewSelected)
            val ownRow: OptionRow? = shownOwnRows.firstOrNull { !isNewSelected && it.id == selectedId }
            val target: String? = if (isNewSelected) {
                newName
            } else {
                ownRow?.label?.substringAfter(ownLabelPrefix) ?: shown.firstOrNull { it.id == selectedId }?.label
            }
            binding.linkVpaApplyPast.text = fragment.resources.getQuantityString(
                if (ownRow == null) R.plurals.organise_link_past_count else R.plurals.organise_link_past_moves,
                pastCount,
                pastCount
            )
            binding.linkVpaConfirm.isEnabled = target != null
            binding.linkVpaConfirm.text = if (target == null) {
                fragment.getString(R.string.link_vpa_link)
            } else {
                fragment.getString(R.string.organise_link_to, target)
            }
            binding.linkVpaKindGroup.isVisible = isNewSelected && newName != null
        }
        adapter.onChanged = { render() }
        binding.linkVpaOptions.adapter = adapter
        binding.linkVpaSearch.doAfterTextChanged { text ->
            shown = PickerOrdering.filter(options, text?.toString().orEmpty())
            if (shown.none { it.id == selectedId } && selectedId?.startsWith(OWN_ID_PREFIX) != true) {
                selectedId = null
                isNewSelected = !text.isNullOrBlank() || seenAs != null
            }
            render()
        }
        binding.linkVpaApplyPast.isVisible = pastCount > 0
        binding.linkVpaApplyPast.isChecked = pastCount > 0
        binding.linkVpaConfirm.setOnClickListener {
            val createName: String? = if (isNewSelected) newName else null
            val existingId: String? = if (isNewSelected) null else selectedId
            binding.linkVpaConfirm.isEnabled = false
            fragment.viewLifecycleOwner.lifecycleScope.launch {
                val ownRow: OptionRow? = ownRows.firstOrNull { it.id == existingId }
                if (ownRow != null) {
                    val accountId: String = ownRow.id.orEmpty().removePrefix(OWN_ID_PREFIX)
                    app.transactionInboxRepository.linkOwnVpa(accountId, vpa, binding.linkVpaApplyPast.isChecked)
                    sheet.dismiss()
                    fragment.showAnchoredSnackbar(fragment.getString(R.string.link_vpa_linked, ownRow.label))
                    onLinked()
                    return@launch
                }
                val kind: String = if (binding.linkVpaKindPerson.isChecked) "PERSON" else "MERCHANT"
                val counterpartyId: String = existingId
                    ?: createName?.let { app.counterpartyRepository.create(it, kind) }
                    ?: return@launch
                app.transactionInboxRepository.linkVpa(counterpartyId, vpa, binding.linkVpaApplyPast.isChecked)
                val name: String = app.counterpartyRepository.find(counterpartyId)?.displayName ?: vpa
                sheet.dismiss()
                fragment.showAnchoredSnackbar(fragment.getString(R.string.link_vpa_linked, name))
                onLinked()
            }
        }
        binding.linkVpaNotNow.setOnClickListener { sheet.dismiss() }
        binding.linkVpaClose.setOnClickListener { sheet.dismiss() }
        render()
        sheet.show()
    }

    private fun newRow(fragment: Fragment, name: String?, isSuggestion: Boolean): OptionRow {
        if (name == null) {
            return OptionRow(
                id = null,
                label = fragment.getString(R.string.organise_link_new_empty),
                subtitle = fragment.getString(R.string.organise_link_new_empty_hint)
            )
        }
        return OptionRow(
            id = null,
            label = fragment.getString(R.string.organise_link_new_named, name),
            subtitle = fragment.getString(
                if (isSuggestion) R.string.organise_link_suggested else R.string.organise_link_new_typed
            )
        )
    }

    /** A null id is the "New" row. */
    private data class OptionRow(val id: String?, val label: String, val subtitle: String?)

    private class OptionAdapter(
        private val onSelect: (OptionRow) -> Unit
    ) : RecyclerView.Adapter<OptionAdapter.Holder>() {
        var onChanged: () -> Unit = {}
        private var rows: List<OptionRow> = emptyList()
        private var selectedId: String? = null
        private var isNewSelected: Boolean = false
        fun submit(rows: List<OptionRow>, selectedId: String?, isNewSelected: Boolean): Unit {
            this.rows = rows
            this.selectedId = selectedId
            this.isNewSelected = isNewSelected
            notifyDataSetChanged()
        }
        override fun getItemCount(): Int = rows.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemLinkVpaOptionBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        override fun onBindViewHolder(holder: Holder, position: Int): Unit {
            val row: OptionRow = rows[position]
            val isSelected: Boolean = if (row.id == null) isNewSelected else !isNewSelected && row.id == selectedId
            holder.binding.linkVpaOptionAvatar.text =
                if (row.id == null) "+" else row.label.take(1).uppercase()
            holder.binding.linkVpaOptionLabel.text = row.label
            holder.binding.linkVpaOptionSubtitle.isVisible = !row.subtitle.isNullOrBlank()
            holder.binding.linkVpaOptionSubtitle.text = row.subtitle
            holder.binding.linkVpaOptionRadio.isChecked = isSelected
            holder.binding.linkVpaOptionRow.isSelected = isSelected
            holder.binding.linkVpaOptionRow.setOnClickListener {
                onSelect(row)
                onChanged()
            }
        }
        class Holder(val binding: ItemLinkVpaOptionBinding) : RecyclerView.ViewHolder(binding.root)
    }
}
