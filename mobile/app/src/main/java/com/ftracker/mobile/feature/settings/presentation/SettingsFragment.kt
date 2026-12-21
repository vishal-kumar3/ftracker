package com.ftracker.mobile.feature.settings.presentation

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.ftracker.mobile.R
import com.ftracker.mobile.core.notifications.CaptureHeartbeat
import com.ftracker.mobile.core.ui.HapticFeedbacks
import com.ftracker.mobile.core.ui.PermissionPrompts
import com.ftracker.mobile.core.ui.showAnchoredSnackbar
import com.ftracker.mobile.databinding.FragmentSettingsBinding
import com.ftracker.mobile.feature.settings.ThemePreference
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class SettingsFragment : Fragment() {
    private var binding: FragmentSettingsBinding? = null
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

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding!!.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?): Unit {
        super.onViewCreated(view, savedInstanceState)
        val viewBinding: FragmentSettingsBinding = binding!!
        viewBinding.startSyncButton.setOnClickListener { button ->
            HapticFeedbacks.performConfirm(button)
            viewModel.onEvent(SettingsEvent.StartSync)
        }
        viewBinding.stopSyncButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            viewModel.onEvent(SettingsEvent.StopSync)
        }
        viewBinding.copyAddressButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            viewModel.onEvent(SettingsEvent.CopyAddress)
        }
        viewBinding.copyPinButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            viewModel.onEvent(SettingsEvent.CopyPin)
        }
        viewBinding.openDashboardButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            viewModel.onEvent(SettingsEvent.OpenDashboard)
        }
        viewBinding.appearanceRow.setOnClickListener { row ->
            HapticFeedbacks.performClick(row)
            showThemeDialog(viewModel.uiState.value.themePreference)
        }
        ViewCompat.setAccessibilityDelegate(
            viewBinding.appearanceRow,
            object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(
                    host: View,
                    info: AccessibilityNodeInfoCompat
                ): Unit {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = Button::class.java.name
                }
            }
        )
        viewBinding.openBudgetsButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            findNavController().navigate(R.id.action_settings_to_budgets)
        }
        viewBinding.openRulesButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            findNavController().navigate(R.id.action_settings_to_rules)
        }
        viewBinding.openCounterpartiesButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            findNavController().navigate(R.id.action_settings_to_counterparties)
        }
        viewBinding.openNotificationAccessButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            PermissionPrompts.showRationale(
                fragment = this,
                titleResId = R.string.listener_trust_title,
                bodyResId = R.string.listener_trust_body,
                continueResId = R.string.listener_trust_continue,
                cancelResId = R.string.listener_trust_cancel,
                onContinue = {
                    CaptureHeartbeat.markListenerTrustSeen(requireContext())
                    openSystemSettings(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                }
            )
        }
        viewBinding.openBatterySettingsButton.setOnClickListener { button ->
            HapticFeedbacks.performClick(button)
            openSystemSettings(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        }
        viewBinding.dueRemindersSwitch.setOnCheckedChangeListener { switchView, isChecked ->
            if (switchView.isPressed) {
                HapticFeedbacks.performClick(switchView)
                viewModel.onEvent(SettingsEvent.SetDueRemindersEnabled(isEnabled = isChecked))
            }
        }
        viewBinding.autoFileFamiliarSwitch.setOnCheckedChangeListener { switchView, isChecked ->
            if (switchView.isPressed) {
                HapticFeedbacks.performClick(switchView)
                viewModel.onEvent(SettingsEvent.SetFamiliarAutoFileEnabled(isEnabled = isChecked))
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state ->
                        render(state)
                    }
                }
                launch {
                    viewModel.effects.collect { effect ->
                        handleEffect(effect)
                    }
                }
            }
        }
    }

    override fun onDestroyView(): Unit {
        binding = null
        super.onDestroyView()
    }

    private fun render(state: SettingsUiState): Unit {
        val viewBinding: FragmentSettingsBinding = binding ?: return
        viewBinding.syncStatusText.setText(state.statusLabelResId)
        viewBinding.startSyncButton.isEnabled = state.isStartEnabled
        viewBinding.stopSyncButton.isEnabled = state.isStopEnabled
        viewBinding.stopSyncButton.isVisible = state.isStopEnabled
        val hasConnectionDetails: Boolean =
            state.pin != null || state.baseUrl != null || !state.serviceName.isNullOrBlank()
        viewBinding.connectionCard.isVisible = hasConnectionDetails
        viewBinding.pinLabel.isVisible = state.pin != null
        viewBinding.pinValue.isVisible = state.pin != null
        viewBinding.pinValue.text = state.pin.orEmpty()
        viewBinding.addressLabel.isVisible = state.baseUrl != null
        viewBinding.addressValue.isVisible = state.baseUrl != null
        viewBinding.copyAddressButton.isVisible = state.baseUrl != null
        viewBinding.copyPinButton.isVisible = state.pin != null
        viewBinding.openDashboardButton.isVisible = state.baseUrl != null
        viewBinding.addressValue.text = state.baseUrl.orEmpty()
        viewBinding.serviceNameLabel.isVisible = !state.serviceName.isNullOrBlank()
        viewBinding.serviceNameValue.isVisible = !state.serviceName.isNullOrBlank()
        viewBinding.serviceNameValue.text = state.serviceName.orEmpty()
        if (viewBinding.dueRemindersSwitch.isChecked != state.areDueRemindersEnabled) {
            viewBinding.dueRemindersSwitch.isChecked = state.areDueRemindersEnabled
        }
        if (viewBinding.autoFileFamiliarSwitch.isChecked != state.isFamiliarAutoFileEnabled) {
            viewBinding.autoFileFamiliarSwitch.isChecked = state.isFamiliarAutoFileEnabled
        }
        viewBinding.errorText.isVisible = !state.errorMessage.isNullOrBlank()
        viewBinding.errorText.text = state.errorMessage.orEmpty()
        val themeLabel: String = getString(themeLabelRes(state.themePreference))
        viewBinding.appearanceValue.text = themeLabel
        viewBinding.appearanceRow.contentDescription = getString(
            R.string.settings_appearance_row_cd,
            themeLabel
        )
    }

    private fun showThemeDialog(current: ThemePreference): Unit {
        val options: Array<ThemePreference> = ThemePreference.entries.toTypedArray()
        val labels: Array<String> = Array(options.size) { index ->
            getString(themeLabelRes(options[index]))
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.settings_appearance_title)
            .setSingleChoiceItems(labels, options.indexOf(current)) { dialog, which ->
                val selected: ThemePreference = options[which]
                dialog.dismiss()
                viewModel.onEvent(SettingsEvent.SetTheme(preference = selected))
                selected.applyTo(requireContext())
            }
            .show()
    }

    @StringRes
    private fun themeLabelRes(preference: ThemePreference): Int {
        return when (preference) {
            ThemePreference.SYSTEM -> R.string.settings_theme_system
            ThemePreference.LIGHT -> R.string.settings_theme_light
            ThemePreference.DARK -> R.string.settings_theme_dark
        }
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
            showAnchoredSnackbar(R.string.settings_open_system_settings_failed)
        }
    }
}
