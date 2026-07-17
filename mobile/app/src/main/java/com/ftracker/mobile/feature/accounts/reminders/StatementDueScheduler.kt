package com.ftracker.mobile.feature.accounts.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.ftracker.mobile.R
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity

/** ponytail: AlarmManager one-shots only; upgrade to WorkManager if reminders need reliability across Doze. */
object StatementDueScheduler {
    private const val CHANNEL_ID: String = "statement_due"
    private val REMINDER_OFFSETS_MS: LongArray = longArrayOf(
        7L * 24L * 60L * 60L * 1000L,
        3L * 24L * 60L * 60L * 1000L,
        0L
    )

    fun scheduleReminders(context: Context, statement: CardStatementEntity): Unit {
        if (!ReminderPreferences(context).areDueRemindersEnabled()) {
            return
        }
        ensureChannel(context)
        val alarmManager: AlarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val nowEpochMs: Long = System.currentTimeMillis()
        val canExact: Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        REMINDER_OFFSETS_MS.forEachIndexed { index, offsetMs ->
            val triggerAt: Long = statement.dueDateEpochMs - offsetMs
            if (triggerAt <= nowEpochMs) {
                return@forEachIndexed
            }
            val intent: Intent = Intent(context, StatementDueReceiver::class.java).apply {
                putExtra(EXTRA_STATEMENT_ID, statement.id)
                putExtra(EXTRA_ACCOUNT_ID, statement.accountId)
                putExtra(EXTRA_TOTAL_DUE_MINOR, statement.totalDueMinor)
                putExtra(EXTRA_DUE_DATE_EPOCH_MS, statement.dueDateEpochMs)
            }
            val pendingIntent: PendingIntent = PendingIntent.getBroadcast(
                context,
                (statement.id.hashCode() xor index),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            } else {
                // ponytail: inexact until user grants SCHEDULE_EXACT_ALARM via Accounts prompt
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            }
        }
    }

    private fun ensureChannel(context: Context): Unit {
        val manager: NotificationManager = context.getSystemService(NotificationManager::class.java)
            ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.statement_due_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        )
        manager.createNotificationChannel(channel)
    }

    const val EXTRA_STATEMENT_ID: String = "statement_id"
    const val EXTRA_ACCOUNT_ID: String = "account_id"
    const val EXTRA_TOTAL_DUE_MINOR: String = "total_due_minor"
    const val EXTRA_DUE_DATE_EPOCH_MS: String = "due_date_epoch_ms"
    const val CHANNEL_ID_PUBLIC: String = CHANNEL_ID
}

class StatementDueReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent): Unit {
        if (!ReminderPreferences(context).areDueRemindersEnabled()) {
            return
        }
        val totalDueMinor: Long = intent.getLongExtra(StatementDueScheduler.EXTRA_TOTAL_DUE_MINOR, 0L)
        val dueDateEpochMs: Long = intent.getLongExtra(StatementDueScheduler.EXTRA_DUE_DATE_EPOCH_MS, 0L)
        val manager: NotificationManager = context.getSystemService(NotificationManager::class.java)
            ?: return
        val notification = NotificationCompat.Builder(context, StatementDueScheduler.CHANNEL_ID_PUBLIC)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(context.getString(R.string.statement_due_notification_title))
            .setContentText(
                context.getString(
                    R.string.statement_due_notification_body,
                    String.format("%.2f", totalDueMinor / 100.0)
                )
            )
            .setAutoCancel(true)
            .build()
        manager.notify((dueDateEpochMs xor totalDueMinor).toInt(), notification)
    }
}
