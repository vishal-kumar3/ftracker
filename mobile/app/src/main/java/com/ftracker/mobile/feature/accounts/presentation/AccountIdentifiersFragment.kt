package com.ftracker.mobile.feature.accounts.presentation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.RecyclerView
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.FragmentAccountIdentifiersBinding
import com.ftracker.mobile.databinding.ItemAccountIdentifierBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.AccountIdentifierEntity
import com.ftracker.mobile.feature.accounts.domain.BankCodes
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch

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
        viewBinding.accountIdentifiersAddAlias.setOnClickListener { showAddAlias(app) }
        viewLifecycleOwner.lifecycleScope.launch { refresh(app) }
    }

    private suspend fun refresh(app: FtrackerApplication): Unit {
        val account: AccountEntity? = app.accountRepository.listActiveAccounts()
            .firstOrNull { it.id == accountId }
        val digits: String = account?.lastDigits.orEmpty()
        val derived: String = listOfNotNull(
            digits.takeIf { it.length >= 4 }?.let { "${getString(R.string.account_identifiers_derived_last4)} ••$it" },
            digits.takeIf { it.length >= 3 }?.let { "${getString(R.string.account_identifiers_derived_mask3)} XXX${it.takeLast(3)}" }
        ).joinToString("\n")
        binding?.accountIdentifiersDerived?.text = derived
        adapter.submit(app.accountRepository.listIdentifiers(accountId))
    }

    private fun showAddAlias(app: FtrackerApplication): Unit {
        val bankInput = TextInputEditText(requireContext()).apply {
            hint = getString(R.string.picker_bank_hint)
        }
        val digitsInput = TextInputEditText(requireContext()).apply {
            hint = getString(R.string.picker_digits_hint)
        }
        val layout = android.widget.LinearLayout(requireContext()).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(
                resources.getDimensionPixelSize(R.dimen.screen_padding),
                resources.getDimensionPixelSize(R.dimen.content_spacing),
                resources.getDimensionPixelSize(R.dimen.screen_padding),
                0
            )
            addView(bankInput)
            addView(digitsInput)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.account_identifiers_add_alias)
            .setView(layout)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.edit_save) { _, _ ->
                val bank: String = bankInput.text?.toString().orEmpty().trim().uppercase()
                val digits: String = digitsInput.text?.toString().orEmpty().trim()
                if (!BankCodes.isKnown(bank) || !digits.matches(Regex("""\d{3,4}"""))) {
                    showAnchoredSnackbar(R.string.notification_action_failed)
                    return@setPositiveButton
                }
                viewLifecycleOwner.lifecycleScope.launch {
                    if (app.accountRepository.addIssuerAlias(accountId, bank, digits)) {
                        refresh(app)
                    }
                }
            }
            .show()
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
                binding.accountIdentifierValue.text = item.value
                binding.accountIdentifierSource.text = item.source
                binding.accountIdentifierDelete.setOnClickListener { onDelete(item) }
            }
        }
    }

    companion object {
        const val ARG_ACCOUNT_ID: String = "accountId"
    }
}
