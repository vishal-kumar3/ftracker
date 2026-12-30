package com.ftracker.mobile.feature.accounts.presentation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.databinding.FragmentAccountIdentifiersBinding
import com.ftracker.mobile.databinding.ItemAccountIdentifierBinding
import com.ftracker.mobile.databinding.SheetAddAccountIdentifierBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.AccountIdentifierEntity
import com.ftracker.mobile.feature.accounts.domain.BankCodes
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

class AccountIdentifiersFragment : Fragment() {
    private var binding: FragmentAccountIdentifiersBinding? = null
    private val accountId: String
        get() = requireArguments().getString(ARG_ACCOUNT_ID).orEmpty()
    private val adapter: IdentifierAdapter = IdentifierAdapter()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, saved: Bundle?): View {
        binding = FragmentAccountIdentifiersBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedState: Bundle?): Unit {
        super.onViewCreated(view, savedState)
        val app: FtrackerApplication = requireActivity().application as FtrackerApplication
        val viewBinding: FragmentAccountIdentifiersBinding = binding!!
        viewBinding.accountIdentifiersToolbar.setNavigationOnClickListener { findNavController().popBackStack() }
        viewBinding.accountIdentifiersList.adapter = adapter
        adapter.onDelete = { identifier ->
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.accounts_identifiers_remove_confirm_title)
                .setMessage(R.string.accounts_identifiers_remove_confirm_message)
                .setNegativeButton(R.string.edit_cancel, null)
                .setPositiveButton(R.string.accounts_identifiers_remove) { _, _ ->
                    viewLifecycleOwner.lifecycleScope.launch {
                        if (app.accountRepository.softDeleteIdentifier(identifier.id)) {
                            refresh(app)
                            showAnchoredSnackbar(
                                R.string.account_identifiers_deleted,
                                actionLabelRes = R.string.action_undo,
                                onAction = {
                                    viewLifecycleOwner.lifecycleScope.launch {
                                        app.accountRepository.restoreIdentifier(identifier.id)
                                        refresh(app)
                                    }
                                }
                            )
                        }
                    }
                }
                .show()
        }
        viewBinding.accountIdentifiersAddAlias.setOnClickListener { showAddAlias(app) }
        viewLifecycleOwner.lifecycleScope.launch { refresh(app) }
    }

    private suspend fun refresh(app: FtrackerApplication): Unit {
        val account: AccountEntity? = app.accountRepository.listActiveAccounts()
            .firstOrNull { it.id == accountId }
        val name: String = account?.displayName.orEmpty()
        val digits: String = account?.lastDigits.orEmpty()
        val derived: String = listOfNotNull(
            digits.takeIf { it.length >= 4 }?.let { getString(R.string.accounts_identifiers_ends_in, it.takeLast(4)) },
            digits.takeIf { it.length >= 3 }?.let {
                "XXX${it.takeLast(3)} · ${getString(R.string.accounts_identifiers_mask3)}"
            }
        ).joinToString("\n")
        binding?.accountIdentifiersToolbar?.title = getString(R.string.accounts_identifiers_title)
        binding?.accountIdentifiersToolbar?.subtitle = name
        binding?.accountIdentifiersExample?.text = getString(
            R.string.accounts_identifiers_example,
            name,
            digits.takeLast(4).ifBlank { "••••" }
        )
        binding?.accountIdentifiersDerived?.text = derived
        binding?.accountIdentifiersDerived?.isVisible = derived.isNotBlank()
        val aliases: List<AccountIdentifierEntity> =
            app.accountRepository.listIdentifiers(accountId).filter { row -> row.source != AccountIdentifierEntity.SOURCE_PARSER }
        binding?.accountIdentifiersAddedTitle?.isVisible = aliases.isNotEmpty()
        adapter.submit(aliases)
    }

    private fun showAddAlias(app: FtrackerApplication): Unit {
        val accountName: String = binding?.accountIdentifiersToolbar?.subtitle?.toString().orEmpty()
        val sheetBinding: SheetAddAccountIdentifierBinding =
            SheetAddAccountIdentifierBinding.inflate(layoutInflater)
        sheetBinding.addIdentifierSheetHeader.bind(getString(R.string.accounts_identifiers_add_number))
        sheetBinding.addIdentifierHelper.text = getString(
            R.string.accounts_identifiers_add_number_helper,
            accountName
        )
        val sheet: BottomSheetDialog = BottomSheetDialog(
            requireContext(),
            R.style.ThemeOverlay_Ftracker_BottomSheetDialog
        )
        sheet.setContentView(sheetBinding.root)
        sheet.setOnShowListener {
            sheet.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let { frame ->
                BottomSheetBehavior.from(frame).apply {
                    skipCollapsed = true
                    state = BottomSheetBehavior.STATE_EXPANDED
                }
            }
        }
        sheetBinding.addIdentifierSheetHeader.setOnCloseClick { sheet.dismiss() }
        sheetBinding.aliasDigitsInput.doAfterTextChanged { text ->
            val digits: String = text?.toString()?.trim().orEmpty()
            sheetBinding.addIdentifierSave.text = if (digits.isBlank()) {
                getString(R.string.accounts_identifiers_add_number_empty)
            } else {
                getString(R.string.accounts_identifiers_add_number_button, digits.takeLast(4))
            }
        }
        sheetBinding.addIdentifierSave.setText(R.string.accounts_identifiers_add_number_empty)
        sheetBinding.addIdentifierSave.setOnClickListener { button ->
            val bank: String = sheetBinding.aliasBankInput.text?.toString().orEmpty().trim().uppercase()
            val digits: String = sheetBinding.aliasDigitsInput.text?.toString().orEmpty().trim()
            if (!BankCodes.isKnown(bank)) {
                sheetBinding.aliasBankInput.error = getString(R.string.accounts_bank_error)
                return@setOnClickListener
            }
            if (!digits.matches(Regex("""\d{3,4}"""))) {
                sheetBinding.aliasDigitsInput.error = getString(R.string.accounts_identifiers_digits_error)
                return@setOnClickListener
            }
            viewLifecycleOwner.lifecycleScope.launch {
                if (app.accountRepository.addIssuerAlias(accountId, bank, digits)) {
                    HapticFeedbacks.performConfirm(button)
                    sheet.dismiss()
                    refresh(app)
                }
            }
        }
        sheet.show()
    }

    private class IdentifierAdapter : RecyclerView.Adapter<IdentifierAdapter.Holder>() {
        private var items: List<AccountIdentifierEntity> = emptyList()
        var onDelete: ((AccountIdentifierEntity) -> Unit)? = null
        fun submit(items: List<AccountIdentifierEntity>): Unit {
            this.items = items
            notifyDataSetChanged()
        }
        override fun getItemCount(): Int = items.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemAccountIdentifierBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        override fun onBindViewHolder(holder: Holder, position: Int): Unit =
            holder.bind(items[position]) { item ->
                onDelete?.invoke(item)
            }

        class Holder(private val binding: ItemAccountIdentifierBinding) :
            RecyclerView.ViewHolder(binding.root) {
            fun bind(item: AccountIdentifierEntity, onDelete: (AccountIdentifierEntity) -> Unit): Unit {
                val parts: List<String> = item.value.split(":", limit = 2)
                val bank: String = parts.getOrNull(0).orEmpty()
                val digits: String = parts.getOrNull(1).orEmpty()
                binding.accountIdentifierValue.text = binding.root.context.getString(
                    R.string.accounts_identifiers_alias_format,
                    bank,
                    digits
                )
                val date: String = DateFormat.getDateInstance(DateFormat.MEDIUM)
                    .format(Date(item.createdAtEpochMs))
                binding.accountIdentifierSource.text = binding.root.context.getString(
                    R.string.accounts_identifiers_added_date,
                    date
                )
                binding.accountIdentifierDelete.contentDescription =
                    binding.root.context.getString(R.string.accounts_identifiers_remove_content_description)
                binding.accountIdentifierDelete.setOnClickListener { onDelete(item) }
            }
        }
    }

    companion object {
        const val ARG_ACCOUNT_ID: String = "accountId"
    }
}
