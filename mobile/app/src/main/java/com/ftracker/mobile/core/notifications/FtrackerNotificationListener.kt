package com.ftracker.mobile.core.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.core.transactions.RegexTransactionParser
import com.ftracker.mobile.core.transactions.TransactionAlertInput
import com.ftracker.mobile.core.transactions.TransactionParseResult
import kotlinx.coroutines.launch

class FtrackerNotificationListener : NotificationListenerService() {
    private val transactionParser: RegexTransactionParser = RegexTransactionParser()

    override fun onNotificationPosted(statusBarNotification: StatusBarNotification): Unit {
        if (statusBarNotification.packageName == packageName) {
            return
        }
        val extras = statusBarNotification.notification.extras
        val title: String = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text: String = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val input: TransactionAlertInput = TransactionAlertInput(
            sourceId = statusBarNotification.key,
            sourcePackage = statusBarNotification.packageName,
            title = title,
            text = text,
            postedAtEpochMs = statusBarNotification.postTime
        )
        val result: TransactionParseResult = transactionParser.parseResult(input)
        if (!result.isFinancialCandidate) {
            return
        }
        val application: FtrackerApplication = applicationContext as FtrackerApplication
        application.applicationScope.launch {
            application.transactionInboxRepository.capture(input, result)
        }
    }
}
