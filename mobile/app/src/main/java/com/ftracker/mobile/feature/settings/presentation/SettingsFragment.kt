package com.ftracker.mobile.feature.settings.presentation

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.navigation.fragment.findNavController
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.R
import com.ftracker.mobile.core.notifications.CaptureHeartbeat
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.PermissionPrompts
import com.ftracker.mobile.core.ui.MoneyFormats
import com.ftracker.mobile.core.ui.components.ListRowModel
import com.ftracker.mobile.core.ui.components.ListRowTrailing
import com.ftracker.mobile.core.ui.components.TornPaperDrawable
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.DialogExportCsvBinding
import com.ftracker.mobile.databinding.FragmentSettingsBinding
import com.ftracker.mobile.databinding.SheetPhoneAppearanceBinding
import com.ftracker.mobile.databinding.SheetPhoneImportFinishedBinding
import com.ftracker.mobile.databinding.SheetPhoneLaptopBinding
import com.ftracker.mobile.databinding.SheetPhoneRemindersBinding
import com.ftracker.mobile.feature.accounts.presentation.CardDetailFragment
import com.ftracker.mobile.feature.settings.ThemePreference
import com.ftracker.mobile.feature.transactions.domain.CsvExportOptions
import com.ftracker.mobile.feature.transactions.domain.CsvImportResult
import com.ftracker.mobile.feature.transactions.domain.ExportPrivacy
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import java.nio.charset.StandardCharsets

class SettingsFragment : Fragment() {
    private var binding: FragmentSettingsBinding? = null
    private var laptopSheet: BottomSheetDialog? = null
    private var laptopSheetBinding: SheetPhoneLaptopBinding? = null
    private var exportOptions: CsvExportOptions = CsvExportOptions()
    private var exportStatements: Boolean = false
    private val viewModel: SettingsViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                return SettingsViewModel(requireActivity().application) as T
            }
        }
    }
    private val notificationPermissionLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            viewModel.onEvent(SettingsEvent.NotificationPermissionResult(isGranted = isGranted))
        }
    private val reminderNotificationPermissionLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                maybePromptExactAlarmForReminders()
            }
        }
    private val ledgerExportLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri != null) {
                exportLedger(uri)
            }
        }
    private val statementsExportLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri != null) {
                exportStatements(uri)
            }
        }
    private val importLauncher: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                importLedger(uri)
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: android.os.Bundle?
    ): View {
        binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: android.os.Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentSettingsBinding = binding!!
        viewBinding.backButton.setOnClickListener {
            HapticFeedbacks.performClick(it)
            if (!findNavController().navigateUp()) {
                findNavController().navigate(R.id.action_global_home)
            }
        }
        viewBinding.openAccountsRow.setOnClickListener {
            HapticFeedbacks.performClick(it)
            findNavController().navigate(R.id.action_global_accounts)
        }
        viewBinding.openNotificationAccessButton.setOnClickListener {
            HapticFeedbacks.performClick(it)
            showNotificationAccessSheet()
        }
        viewBinding.turnCaptureOnButton.setOnClickListener {
            HapticFeedbacks.performClick(it)
            showNotificationAccessSheet()
        }
        viewBinding.openBatterySettingsButton.setOnClickListener {
            HapticFeedbacks.performClick(it)
            showBatterySheet()
        }
        viewBinding.autoFileFamiliarSwitch.setOnCheckedChange { isEnabled ->
            // bind() detaches this listener, so only user taps reach it.
            HapticFeedbacks.performClick(viewBinding.autoFileFamiliarSwitch)
            viewModel.onEvent(SettingsEvent.SetFamiliarAutoFileEnabled(isEnabled = isEnabled))
        }
        viewBinding.openLaptopButton.setOnClickListener {
            HapticFeedbacks.performClick(it)
            showLaptopSheet(viewModel.uiState.value)
        }
        viewBinding.exportCsvButton.setOnClickListener {
            HapticFeedbacks.performClick(it)
            showExportSheet()
        }
        viewBinding.importCsvButton.setOnClickListener {
            HapticFeedbacks.performClick(it)
            showImportSheet()
        }
        viewBinding.dueRemindersRow.setOnClickListener {
            HapticFeedbacks.performClick(it)
            showRemindersSheet(viewModel.uiState.value)
        }
        viewBinding.appearanceRow.setOnClickListener {
            HapticFeedbacks.performClick(it)
            showAppearanceSheet(viewModel.uiState.value.themePreference)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state -> render(state) }
                }
                launch {
                    viewModel.effects.collect { effect -> handleEffect(effect) }
                }
            }
        }
    }

    override fun onResume(): Unit {
        super.onResume()
        viewModel.onEvent(SettingsEvent.RefreshCaptureStatus)
    }

    override fun onDestroyView(): Unit {
        laptopSheet?.dismiss()
        laptopSheet = null
        laptopSheetBinding = null
        binding = null
        super.onDestroyView()
    }

    private fun render(state: SettingsUiState): Unit {
        val viewBinding: FragmentSettingsBinding = binding ?: return
        viewBinding.readTodayCount.text = state.readTodayCount.toString()
        viewBinding.notUnderstoodCount.text = state.notUnderstoodTodayCount.toString()
        viewBinding.toCheckCount.text = state.toCheckCount.toString()
        val statusTitleRes: Int = when {
            !state.isListenerEnabled -> R.string.phone_capture_off
            state.isCaptureLikelyAlive -> R.string.phone_capture_on
            else -> R.string.phone_capture_paused
        }
        val statusDetailRes: Int = when {
            !state.isListenerEnabled -> R.string.phone_capture_off_detail
            state.isCaptureLikelyAlive -> R.string.phone_capture_on_detail
            else -> R.string.phone_capture_paused_detail
        }
        viewBinding.captureStatusText.setText(statusTitleRes)
        viewBinding.captureStatusDetail.setText(statusDetailRes)
        val isHealthy: Boolean = state.isListenerEnabled && state.isCaptureLikelyAlive
        val lastAlertAtEpochMs: Long? = state.lastAlertAtEpochMs
        if (isHealthy && lastAlertAtEpochMs != null) {
            val time: String = java.time.Instant.ofEpochMilli(lastAlertAtEpochMs)
                .atZone(ZoneId.of("Asia/Kolkata"))
                .format(DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.getDefault()))
            viewBinding.captureStatusDetail.text = getString(R.string.phone_capture_last_alert, time)
        }
        viewBinding.captureCard.setCardBackgroundColor(
            requireContext().getColor(if (isHealthy) R.color.c_surface_raised else R.color.c_status_warning_subtle)
        )
        viewBinding.captureStatusIcon.setImageResource(
            when {
                isHealthy -> R.drawable.ic_check
                !state.isListenerEnabled -> R.drawable.ic_screens_bell_off
                else -> R.drawable.ic_triangle_alert
            }
        )
        viewBinding.captureStatusIcon.imageTintList = requireContext().getColorStateList(
            if (isHealthy) R.color.c_money_credit else R.color.c_status_warning
        )
        viewBinding.captureStatusIcon.background = if (isHealthy) {
            requireContext().getDrawable(R.drawable.bg_screens_check_circle)
        } else {
            null
        }
        viewBinding.turnCaptureOnButton.isVisible = !state.isListenerEnabled
        viewBinding.openNotificationAccessButton.bind(
            ListRowModel(
                title = getString(R.string.phone_notification_access),
                subtitle = getString(
                    if (state.isListenerEnabled) {
                        R.string.phone_notification_access_on
                    } else {
                        R.string.phone_notification_access_off
                    }
                ),
                iconRes = if (state.isListenerEnabled) R.drawable.ic_bell else R.drawable.ic_screens_bell_off,
                trailing = ListRowTrailing.CHEVRON
            )
        )
        viewBinding.openBatterySettingsButton.bind(
            ListRowModel(
                title = getString(R.string.phone_battery),
                subtitle = getString(
                    if (state.isBatteryUnrestricted) {
                        R.string.phone_battery_unrestricted
                    } else {
                        R.string.phone_battery_limited
                    }
                ),
                iconRes = if (state.isBatteryUnrestricted) R.drawable.ic_settings else R.drawable.ic_triangle_alert,
                trailing = if (state.isBatteryUnrestricted) ListRowTrailing.CHEVRON else ListRowTrailing.VALUE,
                value = getString(R.string.screens_phone_fix)
            )
        )
        viewBinding.autoFileFamiliarSwitch.bind(
            ListRowModel(
                title = getString(R.string.phone_auto_approve),
                subtitle = getString(R.string.phone_auto_approve_detail),
                iconRes = R.drawable.ic_sparkles,
                trailing = ListRowTrailing.SWITCH,
                isChecked = state.isFamiliarAutoFileEnabled
            )
        )
        val laptopSubtitleRes: Int = when {
            state.isStopEnabled -> R.string.phone_laptop_on
            state.errorMessage != null -> R.string.phone_laptop_failed
            else -> R.string.phone_laptop_off
        }
        viewBinding.openLaptopButton.bind(
            ListRowModel(
                title = getString(R.string.phone_open_laptop),
                subtitle = getString(laptopSubtitleRes),
                iconRes = R.drawable.ic_monitor_smartphone,
                trailing = ListRowTrailing.CHEVRON
            )
        )
        viewBinding.dueRemindersRow.bind(
            ListRowModel(
                title = getString(R.string.phone_bill_reminders),
                subtitle = getString(R.string.phone_bill_reminders_detail),
                iconRes = R.drawable.ic_v3_calendar,
                trailing = ListRowTrailing.VALUE,
                value = getString(if (state.areDueRemindersEnabled) R.string.phone_toggle_on else R.string.phone_toggle_off)
            )
        )
        viewBinding.appearanceRow.bind(
            ListRowModel(
                title = getString(R.string.phone_appearance),
                subtitle = getString(themeLabelRes(state.themePreference)),
                iconRes = R.drawable.ic_screens_moon,
                trailing = ListRowTrailing.CHEVRON
            )
        )
        viewBinding.errorText.isVisible = !state.errorMessage.isNullOrBlank()
        viewBinding.errorText.text = state.errorMessage.orEmpty()
        laptopSheetBinding?.let { renderLaptopSheet(it, state) }
    }

    private fun showNotificationAccessSheet(): Unit {
        val (dialog: BottomSheetDialog, content: View) = createSheet(R.layout.sheet_phone_notification_access)
        content.findViewById<View>(R.id.openAndroidSettingsButton).setOnClickListener {
            CaptureHeartbeat.markListenerTrustSeen(requireContext())
            dialog.dismiss()
            openSystemSettings(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        }
        content.findViewById<View>(R.id.notNowButton).setOnClickListener { dialog.dismiss() }
        showSheet(dialog)
    }

    private fun showBatterySheet(): Unit {
        val (dialog: BottomSheetDialog, content: View) = createSheet(R.layout.sheet_phone_battery)
        content.findViewById<View>(R.id.openBatterySettingsButton).setOnClickListener {
            dialog.dismiss()
            openSystemSettings(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        }
        showSheet(dialog)
    }

    private fun showLaptopSheet(state: SettingsUiState): Unit {
        val dialog: BottomSheetDialog = BottomSheetDialog(requireContext())
        val sheetBinding: SheetPhoneLaptopBinding =
            SheetPhoneLaptopBinding.inflate(layoutInflater, null, false)
        dialog.setContentView(sheetBinding.root)
        laptopSheet = dialog
        laptopSheetBinding = sheetBinding
        sheetBinding.startSyncButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            viewModel.onEvent(SettingsEvent.StartSync)
        }
        sheetBinding.stopSyncButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            viewModel.onEvent(SettingsEvent.StopSync)
        }
        sheetBinding.copyPinButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            viewModel.onEvent(SettingsEvent.CopyPin)
        }
        sheetBinding.copyAddressButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            viewModel.onEvent(SettingsEvent.CopyAddress)
        }
        sheetBinding.openDashboardButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            viewModel.onEvent(SettingsEvent.OpenDashboard)
        }
        renderLaptopSheet(sheetBinding, state)
        showSheet(dialog)
    }

    private fun renderLaptopSheet(sheet: SheetPhoneLaptopBinding, state: SettingsUiState): Unit {
        val isActive: Boolean = state.pin != null && state.baseUrl != null
        val isError: Boolean = state.errorMessage != null
        sheet.laptopStatus.setText(
            when {
                isActive -> R.string.phone_laptop_on_subtitle
                isError -> R.string.phone_laptop_failed_subtitle
                else -> R.string.phone_laptop_off_subtitle
            }
        )
        sheet.laptopOffContent.isVisible = !isActive
        sheet.laptopConnectionContent.isVisible = isActive
        sheet.pinValue.text = state.pin.orEmpty()
        sheet.addressValue.text = state.baseUrl.orEmpty()
        sheet.startSyncButton.isVisible = !isActive
        sheet.startSyncButton.isEnabled = state.isStartEnabled
        sheet.startSyncButton.setText(if (isError) R.string.phone_laptop_try_again else R.string.phone_laptop_start)
        sheet.stopSyncButton.isVisible = state.isStopEnabled
        sheet.syncErrorTitle.isVisible = isError
        sheet.syncErrorBody.isVisible = isError
    }

    private fun showExportSheet(): Unit {
        val (dialog: BottomSheetDialog, content: View) = createSheet(R.layout.sheet_phone_export)
        val optionsBinding: DialogExportCsvBinding = DialogExportCsvBinding.bind(
            content.findViewById(R.id.exportOptions)
        )
        optionsBinding.includeStatementsCheck.isChecked = true
        content.findViewById<View>(R.id.chooseExportLocationButton).setOnClickListener {
            exportStatements = optionsBinding.includeStatementsCheck.isChecked
            exportOptions = CsvExportOptions(
                includeUnmatchedAlerts = optionsBinding.includeUnmatchedCheck.isChecked,
                includePending = optionsBinding.includePendingCheck.isChecked,
                privacy = if (optionsBinding.exportFullRadio.isChecked) ExportPrivacy.FULL else ExportPrivacy.MASKED
            )
            dialog.dismiss()
            if (exportOptions.privacy == ExportPrivacy.FULL) {
                showFullCopyWarning()
            } else {
                launchLedgerExport()
            }
        }
        content.findViewById<View>(R.id.closeExportButton).setOnClickListener { dialog.dismiss() }
        showSheet(dialog)
    }

    private fun showFullCopyWarning(): Unit {
        val (dialog: BottomSheetDialog, content: View) = createSheet(R.layout.sheet_phone_full_copy_warning)
        content.findViewById<View>(R.id.saveFullCopyButton).setOnClickListener {
            dialog.dismiss()
            launchLedgerExport()
        }
        content.findViewById<View>(R.id.hideIdentifiersInsteadButton).setOnClickListener {
            dialog.dismiss()
            exportOptions = exportOptions.copy(privacy = ExportPrivacy.MASKED)
            launchLedgerExport()
        }
        showSheet(dialog)
    }

    private fun launchLedgerExport(): Unit {
        val date: String = LocalDate.now(ZoneId.of("Asia/Kolkata"))
            .format(DateTimeFormatter.ISO_LOCAL_DATE)
        runCatching { ledgerExportLauncher.launch("ftracker-ledger-$date.csv") }
            .onFailure { showAnchoredSnackbar(R.string.phone_export_no_picker) }
    }

    private fun exportLedger(uri: Uri): Unit {
        viewLifecycleOwner.lifecycleScope.launch {
            val exported: Result<Int> = runCatching {
                withContext(Dispatchers.IO) {
                    val application: FtrackerApplication = requireActivity().application as FtrackerApplication
                    val output = requireContext().contentResolver.openOutputStream(uri)
                        ?: error("Unable to open export destination")
                    output.use { stream ->
                        OutputStreamWriter(stream, StandardCharsets.UTF_8).use { writer ->
                            application.transactionInboxRepository.exportLedgerCsv(exportOptions, writer)
                        }
                    }
                }
            }
            exported.onSuccess { count ->
                showAnchoredSnackbar(resources.getQuantityString(R.plurals.export_csv_success, count, count))
                if (exportStatements) {
                    launchStatementsExport()
                }
            }.onFailure {
                showAnchoredSnackbar(R.string.phone_export_failed)
            }
        }
    }

    private fun launchStatementsExport(): Unit {
        val date: String = LocalDate.now(ZoneId.of("Asia/Kolkata"))
            .format(DateTimeFormatter.ISO_LOCAL_DATE)
        runCatching { statementsExportLauncher.launch("ftracker-card-statements-$date.csv") }
            .onFailure { showAnchoredSnackbar(R.string.phone_export_no_picker) }
    }

    private fun exportStatements(uri: Uri): Unit {
        viewLifecycleOwner.lifecycleScope.launch {
            val exported: Result<Int> = runCatching {
                withContext(Dispatchers.IO) {
                    val application: FtrackerApplication = requireActivity().application as FtrackerApplication
                    val output = requireContext().contentResolver.openOutputStream(uri)
                        ?: error("Unable to open export destination")
                    output.use { stream ->
                        OutputStreamWriter(stream, StandardCharsets.UTF_8).use { writer ->
                            application.transactionInboxRepository.exportCardStatementsCsv(writer, exportOptions.privacy)
                        }
                    }
                }
            }
            exported.onSuccess { count ->
                showAnchoredSnackbar(getString(R.string.phone_export_statements_result, count))
            }.onFailure {
                showAnchoredSnackbar(R.string.phone_export_failed)
            }
        }
    }

    private fun showImportSheet(): Unit {
        val (dialog: BottomSheetDialog, content: View) = createSheet(R.layout.sheet_phone_import)
        content.findViewById<View>(R.id.chooseImportFileButton).setOnClickListener {
            dialog.dismiss()
            runCatching { importLauncher.launch(arrayOf("text/*", "application/*", "*/*")) }
                .onFailure { showAnchoredSnackbar(R.string.phone_import_no_picker) }
        }
        content.findViewById<View>(R.id.closeImportButton).setOnClickListener { dialog.dismiss() }
        showSheet(dialog)
    }

    private fun importLedger(uri: Uri): Unit {
        viewLifecycleOwner.lifecycleScope.launch {
            val imported: Result<CsvImportResult> = runCatching {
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
            imported.onSuccess { result -> showImportFinished(result) }
                .onFailure { showAnchoredSnackbar(R.string.phone_import_failed) }
        }
    }

    private fun showImportFinished(result: CsvImportResult): Unit {
        val (dialog: BottomSheetDialog, content: View) = createSheet(R.layout.sheet_phone_import_finished)
        val sheetBinding: SheetPhoneImportFinishedBinding =
            SheetPhoneImportFinishedBinding.bind(content)
        sheetBinding.importReceipt.background = TornPaperDrawable(requireContext())
        sheetBinding.importAddedCount.text = result.insertedCount.toString()
        sheetBinding.importSkippedCount.text = result.skippedCount.toString()
        sheetBinding.seeSpendsButton.setOnClickListener {
            dialog.dismiss()
            findNavController().navigate(R.id.action_global_spends)
        }
        showSheet(dialog)
    }

    private fun showRemindersSheet(state: SettingsUiState): Unit {
        val dialog: BottomSheetDialog = BottomSheetDialog(requireContext())
        val sheetBinding: SheetPhoneRemindersBinding =
            SheetPhoneRemindersBinding.inflate(layoutInflater, null, false)
        dialog.setContentView(sheetBinding.root)
        sheetBinding.dueRemindersSwitch.isChecked = state.areDueRemindersEnabled
        sheetBinding.dueRemindersSwitch.setOnCheckedChangeListener { switchView, isEnabled ->
            if (switchView.isPressed) {
                HapticFeedbacks.performClick(switchView)
                viewModel.onEvent(SettingsEvent.SetDueRemindersEnabled(isEnabled = isEnabled))
            }
        }
        sheetBinding.remindersDoneButton.setOnClickListener { dialog.dismiss() }
        renderUpcomingReminders(sheetBinding, state, dialog)
        showSheet(dialog)
    }

    private fun renderUpcomingReminders(
        sheet: SheetPhoneRemindersBinding,
        state: SettingsUiState,
        dialog: BottomSheetDialog
    ): Unit {
        sheet.upcomingRemindersList.removeAllViews()
        val items = state.upcomingDueItems.take(5)
        sheet.noUpcomingReminders.isVisible = items.isEmpty()
        items.forEach { dueItem ->
            val account = dueItem.account ?: return@forEach
            val dateFormat: DateTimeFormatter =
                DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.getDefault())
            // Same days as StatementDueScheduler and phone_reminders_when: 7 and 3 days before, and the day.
            val reminderDates: List<String> = listOf(7L, 3L, 0L)
                .map { daysBefore -> dueItem.statement.dueDateEpochMs - TimeUnit.DAYS.toMillis(daysBefore) }
                .filter { triggerAt -> triggerAt > System.currentTimeMillis() }
                .map { triggerAt ->
                    java.time.Instant.ofEpochMilli(triggerAt)
                        .atZone(ZoneId.of("Asia/Kolkata"))
                        .format(dateFormat)
                }
            val itemRow = com.ftracker.mobile.core.ui.components.ListRowView(requireContext())
            itemRow.bind(
                ListRowModel(
                    title = getString(
                        R.string.phone_reminder_row_title,
                        account.displayName,
                        MoneyFormats.formatAbsolute(dueItem.outstandingMinor, "INR")
                    ),
                    subtitle = if (reminderDates.isEmpty()) {
                        getString(R.string.phone_reminder_row_none)
                    } else {
                        reminderDates.joinToString(", ")
                    },
                    iconRes = R.drawable.ic_wallet,
                    trailing = ListRowTrailing.CHEVRON
                )
            )
            itemRow.setOnClickListener {
                dialog.dismiss()
                dialogOpenCard(account.id)
            }
            sheet.upcomingRemindersList.addView(
                itemRow,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
    }

    private fun dialogOpenCard(accountId: String): Unit {
        if (!isAdded) {
            return
        }
        findNavController().navigate(
            R.id.action_global_cardDetail,
            CardDetailFragment.args(accountId)
        )
    }

    private fun showAppearanceSheet(current: ThemePreference): Unit {
        val dialog: BottomSheetDialog = BottomSheetDialog(requireContext())
        val sheetBinding: SheetPhoneAppearanceBinding =
            SheetPhoneAppearanceBinding.inflate(layoutInflater, null, false)
        dialog.setContentView(sheetBinding.root)
        sheetBinding.appearanceOptions.check(
            when (current) {
                ThemePreference.DARK -> R.id.appearanceDark
                ThemePreference.LIGHT -> R.id.appearanceLight
                ThemePreference.SYSTEM -> R.id.appearancePhone
            }
        )
        sheetBinding.appearanceOptions.setOnCheckedChangeListener { _, checkedId ->
            val selected: ThemePreference? = when (checkedId) {
                R.id.appearanceDark -> ThemePreference.DARK
                R.id.appearanceLight -> ThemePreference.LIGHT
                R.id.appearancePhone -> ThemePreference.SYSTEM
                else -> null
            }
            if (selected != null) {
                viewModel.onEvent(SettingsEvent.SetTheme(preference = selected))
                selected.applyTo(requireContext())
            }
        }
        sheetBinding.appearanceDoneButton.setOnClickListener { dialog.dismiss() }
        showSheet(dialog)
    }

    private fun createSheet(layoutId: Int): Pair<BottomSheetDialog, View> {
        val content: View = layoutInflater.inflate(layoutId, null, false)
        val dialog: BottomSheetDialog = BottomSheetDialog(requireContext())
        dialog.setContentView(content)
        return dialog to content
    }

    private fun showSheet(dialog: BottomSheetDialog): Unit {
        dialog.setOnShowListener {
            dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
        dialog.show()
    }

    private fun handleEffect(effect: SettingsEffect): Unit {
        when (effect) {
            SettingsEffect.RequestNotificationPermission -> promptPostNotificationsForSync()
            SettingsEffect.RequestReminderPermissions -> promptReminderPermissions()
            is SettingsEffect.CopyText -> {
                val clipboard: ClipboardManager =
                    requireContext().getSystemService(ClipboardManager::class.java)
                clipboard.setPrimaryClip(ClipData.newPlainText("ftracker-sync", effect.value))
                showAnchoredSnackbar(effect.messageResId)
            }
            is SettingsEffect.OpenUrl -> openDashboard(effect.url)
            is SettingsEffect.ShowMessage -> showAnchoredSnackbar(effect.messageResId)
            is SettingsEffect.ShowTextMessage -> showAnchoredSnackbar(effect.message)
        }
    }

    private fun promptPostNotificationsForSync(): Unit {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            !PermissionPrompts.needsPostNotifications(requireContext())
        ) {
            viewModel.onEvent(SettingsEvent.NotificationPermissionResult(isGranted = true))
            return
        }
        PermissionPrompts.showRationale(
            fragment = this,
            titleResId = R.string.sync_notification_permission_title,
            bodyResId = R.string.sync_notification_permission_body,
            continueResId = R.string.sync_notification_permission_continue,
            cancelResId = R.string.sync_notification_permission_cancel,
            onContinue = {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            onCancel = {
                viewModel.onEvent(
                    SettingsEvent.NotificationPermissionResult(
                        isGranted = false,
                        showDeniedMessage = false
                    )
                )
            }
        )
    }

    private fun promptReminderPermissions(): Unit {
        if (PermissionPrompts.needsPostNotifications(requireContext())) {
            PermissionPrompts.showRationale(
                fragment = this,
                titleResId = R.string.reminder_notification_permission_title,
                bodyResId = R.string.reminder_notification_permission_body,
                continueResId = R.string.reminder_notification_permission_continue,
                cancelResId = R.string.reminder_notification_permission_cancel,
                onContinue = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        reminderNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        maybePromptExactAlarmForReminders()
                    }
                },
                onCancel = { maybePromptExactAlarmForReminders() }
            )
            return
        }
        maybePromptExactAlarmForReminders()
    }

    private fun maybePromptExactAlarmForReminders(): Unit {
        if (!isAdded || !PermissionPrompts.needsExactAlarms(requireContext())) {
            return
        }
        PermissionPrompts.showRationale(
            fragment = this,
            titleResId = R.string.exact_alarm_permission_title,
            bodyResId = R.string.exact_alarm_permission_body,
            continueResId = R.string.exact_alarm_permission_continue,
            cancelResId = R.string.exact_alarm_permission_cancel,
            onContinue = {
                startActivity(PermissionPrompts.createExactAlarmSettingsIntent(requireContext()))
            }
        )
    }

    private fun openDashboard(url: String): Unit {
        val intent: Intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        runCatching { startActivity(intent) }.onFailure {
            showAnchoredSnackbar(R.string.sync_open_dashboard_failed)
        }
    }

    private fun openSystemSettings(action: String): Unit {
        val intent: Intent = Intent(action)
        runCatching { startActivity(intent) }.onFailure {
            showAnchoredSnackbar(R.string.phone_open_settings_failed)
        }
    }

    @androidx.annotation.StringRes
    private fun themeLabelRes(preference: ThemePreference): Int {
        return when (preference) {
            ThemePreference.SYSTEM -> R.string.settings_theme_system
            ThemePreference.LIGHT -> R.string.settings_theme_light
            ThemePreference.DARK -> R.string.settings_theme_dark
        }
    }
}
