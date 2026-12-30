package com.ftracker.mobile.feature.onboarding.presentation

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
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
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.FragmentFirstRunBinding
import com.ftracker.mobile.databinding.SheetPhoneImportFinishedBinding
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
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
        val viewBinding: FragmentFirstRunBinding = binding!!
        viewBinding.welcomeGetStartedButton.setOnClickListener {
            HapticFeedbacks.performConfirm(it)
            showNotificationAccessSheet()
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
        val context = requireContext()
        val rows: MutableMap<String, AccountRowViews> = mutableMapOf()
        viewBinding.firstRunAccountList.removeAllViews()
        accounts.forEach { account ->
            val card: MaterialCardView = MaterialCardView(context).apply {
                setCardBackgroundColor(ContextCompat.getColor(context, R.color.c_surface_raised))
                radius = resources.getDimension(R.dimen.radius_tile)
                setStrokeColor(ContextCompat.getColor(context, R.color.c_border_subtle))
                strokeWidth = resources.getDimensionPixelSize(R.dimen.comp_stroke)
                cardElevation = 0f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = resources.getDimensionPixelSize(R.dimen.space_12)
                }
            }
            val content: LinearLayout = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(
                    resources.getDimensionPixelSize(R.dimen.space_16),
                    resources.getDimensionPixelSize(R.dimen.space_12),
                    resources.getDimensionPixelSize(R.dimen.space_16),
                    resources.getDimensionPixelSize(R.dimen.space_12)
                )
            }
            val header: LinearLayout = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            val checkBox: MaterialCheckBox = MaterialCheckBox(context).apply {
                minHeight = resources.getDimensionPixelSize(R.dimen.size_touch_min)
                text = account.displayName
                setTextAppearance(R.style.TextAppearance_Ftracker_Title_S)
                setTextColor(ContextCompat.getColor(context, R.color.c_text_primary))
                isChecked = account.id in viewModel.uiState.value.selectedAccountIds
                setOnCheckedChangeListener { _, isChecked ->
                    viewModel.onEvent(FirstRunEvent.ToggleAccount(account.id, isChecked))
                }
            }
            header.addView(
                checkBox,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            val notMine: MaterialButton = MaterialButton(
                context,
                null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                text = getString(R.string.phone_first_run_not_mine)
                setTextAppearance(R.style.TextAppearance_Ftracker_Label_M)
                minHeight = resources.getDimensionPixelSize(R.dimen.size_touch_min)
                setOnClickListener { button ->
                    HapticFeedbacks.performClick(button)
                    confirmReject(account)
                }
            }
            header.addView(
                notMine,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            content.addView(
                header,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            val identity: TextView = TextView(context).apply {
                text = getString(
                    R.string.phone_first_run_account_identity,
                    accountKindLabel(account.kind),
                    account.lastDigits.orEmpty()
                )
                setTextAppearance(R.style.TextAppearance_Ftracker_Body_S)
                setTextColor(ContextCompat.getColor(context, R.color.c_text_secondary))
                setPadding(
                    resources.getDimensionPixelSize(R.dimen.space_40),
                    0,
                    0,
                    resources.getDimensionPixelSize(R.dimen.space_8)
                )
            }
            content.addView(
                identity,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            var limitLayout: TextInputLayout? = null
            var limitInput: TextInputEditText? = null
            if (account.kind == "CREDIT_CARD") {
                limitLayout = TextInputLayout(context).apply {
                    boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
                    hint = getString(R.string.phone_first_run_credit_limit)
                    prefixText = getString(R.string.phone_inr_symbol)
                    setBoxStrokeColor(ContextCompat.getColor(context, R.color.c_border_strong))
                    setPadding(resources.getDimensionPixelSize(R.dimen.space_40), 0, 0, 0)
                }
                limitInput = TextInputEditText(context).apply {
                    inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                    setText(account.creditLimitMinor?.let { amount -> minorToInput(amount) }.orEmpty())
                    setTextColor(ContextCompat.getColor(context, R.color.c_text_primary))
                }
                limitLayout.addView(limitInput)
                content.addView(
                    limitLayout,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
            }
            card.addView(content)
            viewBinding.firstRunAccountList.addView(card)
            rows[account.id] = AccountRowViews(
                checkBox = checkBox,
                limitInput = limitInput,
                limitLayout = limitLayout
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
        binding?.welcomePage?.isVisible = false
        binding?.cardsPage?.isVisible = true
    }

    private fun showWelcome(): Unit {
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
        sheetBinding.importAddedCount.text = added.toString()
        sheetBinding.importSkippedCount.text = skipped.toString()
        sheetBinding.seeSpendsButton.setOnClickListener {
            dialog.dismiss()
            findNavController().navigate(R.id.action_global_spends)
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
}
