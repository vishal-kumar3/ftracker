package com.ftracker.mobile.core.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** In-app rationale before system permission / settings screens. */
object PermissionPrompts {
    fun needsPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return false
        }
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) != PackageManager.PERMISSION_GRANTED
    }

    fun needsExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return false
        }
        val alarmManager: AlarmManager = context.getSystemService(AlarmManager::class.java)
            ?: return false
        return !alarmManager.canScheduleExactAlarms()
    }

    fun createExactAlarmSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    }

    fun showRationale(
        fragment: Fragment,
        @StringRes titleResId: Int,
        @StringRes bodyResId: Int,
        @StringRes continueResId: Int,
        @StringRes cancelResId: Int,
        onContinue: () -> Unit,
        onCancel: (() -> Unit)? = null
    ): Unit {
        MaterialAlertDialogBuilder(fragment.requireContext())
            .setTitle(titleResId)
            .setMessage(bodyResId)
            .setNegativeButton(cancelResId) { _, _ -> onCancel?.invoke() }
            .setPositiveButton(continueResId) { _, _ -> onContinue() }
            .setOnCancelListener { onCancel?.invoke() }
            .show()
    }
}
