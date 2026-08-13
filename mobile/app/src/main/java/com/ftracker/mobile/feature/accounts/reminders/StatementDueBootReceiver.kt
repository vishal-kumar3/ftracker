package com.ftracker.mobile.feature.accounts.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ftracker.mobile.FtrackerApplication
import kotlinx.coroutines.launch

class StatementDueBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent): Unit {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) {
            return
        }
        val pendingResult: PendingResult = goAsync()
        val app: FtrackerApplication = context.applicationContext as FtrackerApplication
        app.applicationScope.launch {
            try {
                StatementDueScheduler.rescheduleOpenStatements(
                    context = app,
                    statements = app.accountRepository.listOpenStatements()
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
