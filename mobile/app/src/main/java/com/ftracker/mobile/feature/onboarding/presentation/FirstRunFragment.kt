package com.ftracker.mobile.feature.onboarding.presentation

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.notifications.CaptureHeartbeat
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.applySystemBarInsets
import com.ftracker.mobile.core.ui.components.TornPaperDrawable
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.FragmentFirstRunBinding
import com.ftracker.mobile.databinding.ItemScreensFirstRunCardBinding
import com.ftracker.mobile.databinding.SheetPhoneImportFinishedBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStreamReader
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.charset.StandardCharsets

class FirstRunFragment : Fragment() {
    private var binding: FragmentFirstRunBinding? = null
    private var didRequestAccess: Boolean = false
    private var isShowingCards: Boolean = false
    private var accountRows: Map<String, AccountRowViews> = emptyMap()
    private var renderedAccountIds: List<String> = emptyList()
    private val viewModel: FirstRunViewModel by viewModels()
    private val importLauncher: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                importLedger(uri)
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentFirstRunBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        // The dock is hidden here, so this screen clears the gesture bar itself.
        view.applySystemBarInsets(applyTop = false)
        val viewBinding: FragmentFirstRunBinding = binding!!
        if (savedInstanceState != null) {
            didRequestAccess = savedInstanceState.getBoolean(KEY_DID_REQUEST_ACCESS)
            isShowingCards = savedInstanceState.getBoolean(KEY_SHOWING_CARDS)
        }
        // The view is rebuilt on rotation and on the way back from "Add another card".
        if (isShowingCards) {
            showCards()
        }
        viewBinding.welcomeGetStartedButton.setOnClickListener {
            HapticFeedbacks.performConfirm(it)
            if (hasNotificationAccess()) {
                showCardsAfterAccess()
            } else {
                showNotificationAccessSheet()
            }
        }
        viewBinding.welcomeCsvButton.setOnClickListener {
            HapticFeedbacks.performClick(it)
            runCatching { importLauncher.launch(arrayOf("text/*", "application/*", "*/*")) }
                .onFailure { showAnchoredSnackbar(R.string.phone_import_no_picker) }
        }
        viewBinding.welcomeSkipButton.setOnClickListener {
            HapticFeedbacks.performClick(it)
            navigateHome()
        }
        viewBinding.cardsBackButton.setOnClickListener {
            HapticFeedbacks.performClick(it)
            showWelcome()
        }
        viewBinding.addAnotherAccountButton.setOnClickListener {
            HapticFeedbacks.performClick(it)
            findNavController().navigate(R.id.action_global_accounts)
        }
        viewBinding.approveSelectedAccountsButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            viewModel.onEvent(
                FirstRunEvent.ApproveSelected(
                    creditLimitsMinor = accountRows.mapNotNull { (accountId, row) ->
                        row.limitInput?.let { input ->
                            accountId to parseAmountMinor(input.text?.toString().orEmpty())
                        }
                    }.toMap()
                )
            )
        }
        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed(): Unit {
                    if (binding?.cardsPage?.isVisible == true) {
                        showWelcome()
                    } else {
                        navigateHome()
                    }
                }
            }
        )
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state -> render(state) }
                }
                launch {
                    viewModel.effects.collect { effect ->
                        when (effect) {
                            FirstRunEffect.AccountsAdded -> navigateHome()
                            is FirstRunEffect.ShowMessage -> showAnchoredSnackbar(effect.messageResId)
                        }
                    }
                }
            }
        }
    }

    override fun onResume(): Unit {
        super.onResume()
        if (didRequestAccess && hasNotificationAccess()) {
            showCardsAfterAccess()
        }
    }

    private fun showCardsAfterAccess(): Unit {
        didRequestAccess = false
        viewModel.onEvent(FirstRunEvent.RefreshAccounts)
        viewLifecycleOwner.lifecycleScope.launch {
            val state = viewModel.uiState.first { current -> !current.isLoadingAccounts }
            if (state.accounts.isNotEmpty()) {
                showCards()
            } else {
                navigateHome()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle): Unit {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_DID_REQUEST_ACCESS, didRequestAccess)
        outState.putBoolean(KEY_SHOWING_CARDS, isShowingCards)
    }

    override fun onDestroyView(): Unit {
        binding = null
        accountRows = emptyMap()
        renderedAccountIds = emptyList()
        super.onDestroyView()
    }

    private fun render(state: FirstRunUiState): Unit {
        val viewBinding: FragmentFirstRunBinding = binding ?: return
        val currentIds: List<String> = state.accounts.map { account -> account.id }
        if (currentIds != renderedAccountIds) {
            renderAccounts(state.accounts)
            renderedAccountIds = currentIds
        }
        for ((accountId: String, row: AccountRowViews) in accountRows) {
            val isSelected: Boolean = accountId in state.selectedAccountIds
            if (row.checkBox.isChecked != isSelected) {
                row.checkBox.isChecked = isSelected
            }
            row.limitInput?.error = if (state.errorAccountId == accountId) {
                getString(R.string.phone_first_run_limit_required)
            } else {
                null
            }
        }
        viewBinding.firstRunEmptyText.isVisible = state.accounts.isEmpty() && !state.isLoadingAccounts
        viewBinding.firstRunAccountList.isVisible = state.accounts.isNotEmpty()
        viewBinding.approveSelectedAccountsButton.text =
            getString(R.string.phone_first_run_add_selected, state.selectedAccountIds.size)
        viewBinding.approveSelectedAccountsButton.isEnabled = !state.isSaving
    }

    private fun renderAccounts(accounts: List<AccountEntity>): Unit {
        val viewBinding: FragmentFirstRunBinding = binding ?: return
        val rows: MutableMap<String, AccountRowViews> = mutableMapOf()
        viewBinding.firstRunAccountList.removeAllViews()
        accounts.forEach { account ->
            val card: ItemScreensFirstRunCardBinding = ItemScreensFirstRunCardBinding.inflate(
                layoutInflater, viewBinding.firstRunAccountList, false
            )
            card.cardSwatch.setImageResource(
                when (CardLook.of(account.colorHex, account.id)) {
                    CardLook.INK -> R.drawable.art_card_ink
                    CardLook.PLUM -> R.drawable.art_card_plum
                    CardLook.EMBER -> R.drawable.art_card_ember
                    CardLook.TEAL -> R.drawable.art_card_teal
                }
            )
            card.cardName.text = account.displayName
            card.cardIdentity.text = getString(
                R.string.phone_first_run_account_identity,
                accountKindLabel(account.kind),
                account.lastDigits.orEmpty()
            )
            // Every row shares these view ids, so saved view state would copy one row onto all.
            card.cardCheck.isSaveEnabled = false
            card.cardLimitInput.isSaveEnabled = false
            card.cardCheck.contentDescription = account.displayName
            card.cardCheck.isChecked = account.id in viewModel.uiState.value.selectedAccountIds
            card.cardCheck.setOnCheckedChangeListener { _, isChecked ->
                viewModel.onEvent(FirstRunEvent.ToggleAccount(account.id, isChecked))
            }
            card.cardNotMine.setOnClickListener { button ->
                HapticFeedbacks.performClick(button)
                confirmReject(account)
            }
            val isCreditCard: Boolean = account.kind == "CREDIT_CARD"
            card.cardLimitLayout.isVisible = isCreditCard
            if (isCreditCard) {
                card.cardLimitInput.setText(account.creditLimitMinor?.let { amount -> minorToInput(amount) }.orEmpty())
            }
            viewBinding.firstRunAccountList.addView(card.root)
            rows[account.id] = AccountRowViews(
                checkBox = card.cardCheck,
                limitInput = card.cardLimitInput.takeIf { isCreditCard },
                limitLayout = card.cardLimitLayout.takeIf { isCreditCard }
            )
        }
        accountRows = rows
    }

    private fun showNotificationAccessSheet(): Unit {
        val content: View = layoutInflater.inflate(R.layout.sheet_phone_notification_access, null, false)
        val dialog: BottomSheetDialog = BottomSheetDialog(requireContext())
        dialog.setContentView(content)
        content.findViewById<View>(R.id.openAndroidSettingsButton).setOnClickListener {
            didRequestAccess = true
            CaptureHeartbeat.markListenerTrustSeen(requireContext())
            dialog.dismiss()
            runCatching {
                startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }.onFailure {
                showAnchoredSnackbar(R.string.phone_open_settings_failed)
            }
        }
        content.findViewById<View>(R.id.notNowButton).setOnClickListener { dialog.dismiss() }
        dialog.setOnShowListener { dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED }
        dialog.show()
    }

    private fun showCards(): Unit {
        isShowingCards = true
        binding?.welcomePage?.isVisible = false
        binding?.cardsPage?.isVisible = true
    }

    private fun showWelcome(): Unit {
        isShowingCards = false
        binding?.welcomePage?.isVisible = true
        binding?.cardsPage?.isVisible = false
    }

    private fun navigateHome(): Unit {
        if (!isAdded) {
            return
        }
        val navController = findNavController()
        if (!navController.popBackStack(R.id.homeFragment, false)) {
            navController.navigate(R.id.action_global_home)
        }
    }

    private fun hasNotificationAccess(): Boolean {
        return androidx.core.app.NotificationManagerCompat
            .getEnabledListenerPackages(requireContext())
            .contains(requireContext().packageName)
    }

    private fun confirmReject(account: AccountEntity): Unit {
        MaterialAlertDialogBuilder(requireContext())
            .setMessage(R.string.phone_first_run_remove_confirm)
            .setNegativeButton(R.string.edit_cancel, null)
            .setPositiveButton(R.string.phone_first_run_not_mine) { _, _ ->
                viewModel.onEvent(FirstRunEvent.RejectAccount(account.id))
            }
            .show()
    }

    private fun accountKindLabel(kind: String): String {
        return when (kind) {
            "CREDIT_CARD" -> getString(R.string.account_kind_credit_card)
            "DEBIT_CARD" -> getString(R.string.account_kind_debit_card)
            else -> getString(R.string.account_kind_bank)
        }
    }

    private fun minorToInput(amountMinor: Long): String {
        return BigDecimal(amountMinor).divide(BigDecimal(100)).setScale(2).toPlainString()
    }

    private fun parseAmountMinor(value: String): Long? {
        val normalized: String = value.trim().replace("₹", "").replace(",", "").replace(" ", "")
        if (normalized.isBlank()) {
            return null
        }
        return runCatching {
            BigDecimal(normalized).setScale(2, RoundingMode.UNNECESSARY)
                .movePointRight(2)
                .longValueExact()
                .takeIf { amount -> amount > 0L }
        }.getOrNull()
    }

    private fun importLedger(uri: android.net.Uri): Unit {
        viewLifecycleOwner.lifecycleScope.launch {
            val imported = runCatching {
                withContext(Dispatchers.IO) {
                    val application: FtrackerApplication = requireActivity().application as FtrackerApplication
                    val input = requireContext().contentResolver.openInputStream(uri)
                        ?: error("Unable to open import file")
                    input.use { stream ->
                        InputStreamReader(stream, StandardCharsets.UTF_8).use { reader ->
                            application.transactionInboxRepository.importLedgerCsv(reader)
                        }
                    }
                }
            }
            imported.onSuccess { result ->
                showImportFinished(result.insertedCount, result.skippedCount)
            }.onFailure {
                showAnchoredSnackbar(R.string.phone_first_run_import_failed)
            }
        }
    }

    private fun showImportFinished(added: Int, skipped: Int): Unit {
        val content: View = layoutInflater.inflate(R.layout.sheet_phone_import_finished, null, false)
        val dialog: BottomSheetDialog = BottomSheetDialog(requireContext())
        val sheetBinding: SheetPhoneImportFinishedBinding = SheetPhoneImportFinishedBinding.bind(content)
        sheetBinding.importReceipt.background = TornPaperDrawable(requireContext())
        sheetBinding.importAddedCount.text = added.toString()
        sheetBinding.importSkippedCount.text = skipped.toString()
        sheetBinding.seeSpendsButton.setOnClickListener {
            dialog.dismiss()
            // Leave first run behind so Back from Spends goes Home, not to the welcome page.
            val navController = findNavController()
            navigateHome()
            navController.navigate(R.id.action_global_spends)
        }
        dialog.setContentView(content)
        dialog.setOnShowListener { dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED }
        dialog.show()
    }

    private data class AccountRowViews(
        val checkBox: MaterialCheckBox,
        val limitInput: TextInputEditText?,
        val limitLayout: TextInputLayout?
    )

    private companion object {
        const val KEY_DID_REQUEST_ACCESS: String = "did_request_access"
        const val KEY_SHOWING_CARDS: String = "showing_cards"
    }
}
