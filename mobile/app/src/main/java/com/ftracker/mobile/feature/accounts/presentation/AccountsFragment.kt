package com.ftracker.mobile.feature.accounts.presentation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ftracker.mobile.R
import com.ftracker.mobile.databinding.DialogEditAccountBinding
import com.ftracker.mobile.databinding.FragmentAccountsBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode

class AccountsFragment : Fragment() {
    private var binding: FragmentAccountsBinding? = null
    private val viewModel: AccountsViewModel by viewModels()
    private val adapter: AccountsAdapter = AccountsAdapter { account -> showEditDialog(account) }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentAccountsBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentAccountsBinding = binding!!
        viewBinding.accountsList.adapter = adapter
        viewBinding.accountsList.addItemDecoration(
            com.google.android.material.divider.MaterialDividerItemDecoration(
                requireContext(),
                com.google.android.material.divider.MaterialDividerItemDecoration.VERTICAL
            ).apply {
                isLastItemDecorated = false
            }
        )
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    adapter.submitList(state.accounts)
                    val isEmpty: Boolean = state.accounts.isEmpty()
                    binding?.emptyTitleText?.isVisible = isEmpty
                    binding?.emptyBodyText?.isVisible = isEmpty
                    binding?.accountsList?.isVisible = !isEmpty
                }
            }
        }
    }

    override fun onDestroyView(): Unit {
        binding = null
        super.onDestroyView()
    }

    private fun showEditDialog(account: AccountEntity): Unit {
        val dialogBinding: DialogEditAccountBinding = DialogEditAccountBinding.inflate(layoutInflater)
        dialogBinding.displayNameInput.setText(account.displayName)
        dialogBinding.creditLimitInput.setText(
            account.creditLimitMinor?.let { value ->
                BigDecimal(value).divide(MINOR_UNIT_MULTIPLIER).toPlainString()
            }.orEmpty()
        )
        dialogBinding.rewardBpsInput.setText(account.rewardBaseBps?.toString().orEmpty())
        dialogBinding.archivedSwitch.isChecked = account.isArchived
        val dialog: AlertDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.edit_account_title)
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.edit_save_account, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val displayName: String = dialogBinding.displayNameInput.text?.toString()?.trim().orEmpty()
                if (displayName.isBlank()) {
                    dialogBinding.displayNameInput.error = getString(R.string.edit_account_name_error)
                    return@setOnClickListener
                }
                val creditLimitMinor: Long? = parseOptionalAmountMinor(
                    dialogBinding.creditLimitInput.text?.toString().orEmpty()
                )
                val rewardBpsText: String = dialogBinding.rewardBpsInput.text?.toString()?.trim().orEmpty()
                val rewardBaseBps: Int? = if (rewardBpsText.isBlank()) {
                    null
                } else {
                    rewardBpsText.toIntOrNull()
                }
                if (rewardBpsText.isNotBlank() && rewardBaseBps == null) {
                    dialogBinding.rewardBpsInput.error = getString(R.string.edit_reward_bps_error)
                    return@setOnClickListener
                }
                viewModel.onEvent(
                    AccountsEvent.SaveAccount(
                        accountId = account.id,
                        displayName = displayName,
                        creditLimitMinor = creditLimitMinor,
                        rewardBaseBps = rewardBaseBps,
                        isArchived = dialogBinding.archivedSwitch.isChecked
                    )
                )
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun parseOptionalAmountMinor(value: String): Long? {
        val trimmed: String = value.trim()
        if (trimmed.isBlank()) {
            return null
        }
        val parsed: BigDecimal = trimmed.toBigDecimalOrNull() ?: return null
        if (parsed < BigDecimal.ZERO || parsed.scale() > 2) {
            return null
        }
        return parsed.multiply(MINOR_UNIT_MULTIPLIER)
            .setScale(0, RoundingMode.UNNECESSARY)
            .longValueExact()
    }

    private companion object {
        private val MINOR_UNIT_MULTIPLIER: BigDecimal = BigDecimal("100")
    }
}
