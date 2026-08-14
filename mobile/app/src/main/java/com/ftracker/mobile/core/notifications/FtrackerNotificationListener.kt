package com.ftracker.mobile.core.notifications

import android.app.Notification
import android.os.Bundle
import android.os.Parcelable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.ftracker.mobile.FtrackerApplication
import com.ftracker.mobile.core.transactions.RegexTransactionParser
import com.ftracker.mobile.core.transactions.TransactionAlertInput
import com.ftracker.mobile.core.transactions.TransactionParseResult
import kotlinx.coroutines.launch

class FtrackerNotificationListener : NotificationListenerService() {
    private val transactionParser: RegexTransactionParser = RegexTransactionParser()

    override fun onListenerConnected(): Unit {
        CaptureHeartbeat.markConnected(this)
    }

    override fun onListenerDisconnected(): Unit {
        CaptureHeartbeat.markDisconnected(this)
    }

    override fun onNotificationPosted(statusBarNotification: StatusBarNotification): Unit {
        if (statusBarNotification.packageName == packageName) {
            return
        }
        val extras: Bundle = statusBarNotification.notification.extras
        val title: String = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text: String = extractNotificationBody(extras)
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

    private fun extractNotificationBody(extras: Bundle): String {
        val candidates: MutableList<String> = mutableListOf()
        extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()?.takeIf { value ->
            value.isNotEmpty()
        }?.let { value -> candidates.add(value) }
        val textLines: Array<CharSequence>? = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        if (textLines != null && textLines.isNotEmpty()) {
            val joined: String = textLines.mapNotNull { line ->
                line.toString().trim().takeIf { value -> value.isNotEmpty() }
            }.joinToString("\n")
            if (joined.isNotEmpty()) {
                candidates.add(joined)
            }
        }
        @Suppress("DEPRECATION")
        val messages: Array<Parcelable>? = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (messages != null && messages.isNotEmpty()) {
            val lastText: String? = messages.mapNotNull { parcelable ->
                (parcelable as? Bundle)?.getCharSequence("text")?.toString()?.trim()
                    ?.takeIf { value -> value.isNotEmpty() }
            }.lastOrNull()
            if (lastText != null) {
                candidates.add(lastText)
            }
        }
        extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()?.takeIf { value ->
            value.isNotEmpty()
        }?.let { value -> candidates.add(value) }
        return candidates.maxByOrNull { value -> value.length }.orEmpty()
    }
}
