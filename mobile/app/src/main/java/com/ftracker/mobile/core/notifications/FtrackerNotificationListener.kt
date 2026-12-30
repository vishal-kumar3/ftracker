package com.ftracker.mobile.core.notifications

import android.app.Notification
import android.content.pm.ApplicationInfo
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
    private val bundleEpochs: BundleEpochs = BundleEpochs()

    override fun onListenerConnected(): Unit {
        CaptureHeartbeat.markConnected(this)
        val notifications: Array<out StatusBarNotification> =
            runCatching { activeNotifications }.getOrNull() ?: emptyArray()
        for (notification: StatusBarNotification in notifications) {
            runCatching { onNotificationPosted(notification) }
        }
    }

    override fun onListenerDisconnected(): Unit {
        CaptureHeartbeat.markDisconnected(this)
    }

    override fun onNotificationPosted(statusBarNotification: StatusBarNotification): Unit {
        if (statusBarNotification.packageName == packageName) {
            return
        }
        if (statusBarNotification.packageName == SHELL_PACKAGE && !isDebuggable()) {
            return
        }
        val notification: Notification = statusBarNotification.notification
        val extras: Bundle = notification.extras
        val bundleLines: List<String> = readTextLines(extras)
        val isGroupSummary: Boolean = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0
        val subText: String? = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim()?.takeIf {
            value -> value.isNotEmpty()
        }
        val hasChildren: Boolean = isGroupSummary && hasActiveChildren(statusBarNotification)
        if (hasChildren && bundleLines.isNotEmpty()) {
            return
        }
        val inputs: List<TransactionAlertInput> = if (
            NotificationBundle.shouldSplit(isGroupSummary, bundleLines.size, hasChildren)
        ) {
            NotificationBundle.split(
                key = statusBarNotification.key,
                epoch = bundleEpochs.epochFor(statusBarNotification.key, statusBarNotification.postTime),
                sourcePackage = statusBarNotification.packageName,
                lines = bundleLines,
                postedAtEpochMs = statusBarNotification.postTime,
                subText = subText
            )
        } else {
            listOf(
                TransactionAlertInput(
                    sourceId = statusBarNotification.key,
                    sourcePackage = statusBarNotification.packageName,
                    title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                    text = extractNotificationBody(extras),
                    postedAtEpochMs = statusBarNotification.postTime,
                    subText = subText,
                    isGroupSummary = isGroupSummary
                )
            )
        }
        val application: FtrackerApplication = applicationContext as FtrackerApplication
        for (input in inputs) {
            val result: TransactionParseResult = transactionParser.parseResult(input)
            if (result.isCapturable) {
                application.applicationScope.launch {
                    application.transactionInboxRepository.capture(input, result)
                }
            }
        }
    }

    override fun onNotificationRemoved(statusBarNotification: StatusBarNotification): Unit {
        if (statusBarNotification.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) {
            bundleEpochs.clear(statusBarNotification.key)
        }
    }

    // Another notification of the same group (one email) is showing on its own.
    private fun hasActiveChildren(summary: StatusBarNotification): Boolean {
        val active: Array<StatusBarNotification> = runCatching { activeNotifications }.getOrNull() ?: return false
        return active.any { other ->
            other.key != summary.key &&
                other.groupKey == summary.groupKey &&
                other.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0
        }
    }

    // adb test posts (`cmd notification post`) come from the shell; keep them out of a release ledger.
    private fun isDebuggable(): Boolean {
        return applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    }

    private fun readTextLines(extras: Bundle): List<String> {
        return extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { line -> line?.toString()?.trim()?.takeIf { value -> value.isNotEmpty() } }
            .orEmpty()
    }

    private fun extractNotificationBody(extras: Bundle): String {
        val candidates: MutableList<String> = mutableListOf()
        extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()?.takeIf { value ->
            value.isNotEmpty()
        }?.let { value -> candidates.add(value) }
        val joinedLines: String = readTextLines(extras).joinToString("\n")
        if (joinedLines.isNotEmpty()) {
            candidates.add(joinedLines)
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

    private companion object {
        const val SHELL_PACKAGE: String = "com.android.shell"
    }
}
