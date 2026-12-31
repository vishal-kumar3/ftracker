package com.ftracker.mobile.feature.transactions.presentation

import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.AccountCreateRequest
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.ftracker.mobile.feature.accounts.presentation.AccountSheets
import com.ftracker.mobile.feature.accounts.presentation.AccountsEvent
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

/** Opens the Accounts add sheet and hands the saved account back so Add/Edit can select it. */
internal fun addAccountFromSheet(
    fragment: Fragment,
    existingLooks: List<CardLook> = emptyList(),
    onAdded: (AccountEntity) -> Unit
): Unit {
    AccountSheets.showAddDialog(fragment, existingLooks = existingLooks) { event ->
        if (event !is AccountsEvent.CreateAccount) {
            return@showAddDialog
        }
        val app: FtrackerApplication = fragment.requireActivity().application as FtrackerApplication
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val account: AccountEntity? = runCatching { createAccount(app.accountRepository, event) }.getOrNull()
            if (account != null) {
                onAdded(account)
            } else {
                MaterialAlertDialogBuilder(fragment.requireContext())
                    .setMessage(R.string.addedit_add_account_failed)
                    .setPositiveButton(R.string.addedit_close, null)
                    .show()
            }
        }
    }
}

private suspend fun createAccount(repository: AccountRepository, event: AccountsEvent.CreateAccount): AccountEntity? {
    val accountId: String = UUID.randomUUID().toString()
    repository.createAccount(
        AccountCreateRequest(
            id = accountId,
            displayName = event.displayName,
            kind = event.kind,
            bankCode = event.bankCode,
            lastDigits = event.lastDigits,
            creditLimitMinor = event.creditLimitMinor,
            rewardBaseBps = event.rewardBaseBps,
            isApproved = true,
            statementDay = event.statementDay,
            colorHex = event.colorHex
        )
    )
    // Null when the repository refused it, e.g. the same bank and digits already exist.
    val account: AccountEntity = repository.observeAccounts().first().firstOrNull { row -> row.id == accountId }
        ?: return null
    if (event.utilizationTargetPercent != null && event.kind == "CREDIT_CARD") {
        repository.setUtilizationTarget(accountId, event.utilizationTargetPercent)
    }
    return account
}
