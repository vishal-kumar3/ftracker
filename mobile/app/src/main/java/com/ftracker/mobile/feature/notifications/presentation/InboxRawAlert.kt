package com.ftracker.mobile.feature.notifications.presentation

import com.ftracker.mobile.feature.transactions.domain.TransactionInboxItem

object InboxRawAlert {
    fun format(
        item: TransactionInboxItem,
        unknownFallback: String,
        unparsedDetail: String
    ): String {
        val title: String = item.title.ifBlank { unknownFallback }
        val body: String = item.text.ifBlank { unknownFallback }
        val prefix: String = if (!item.hasParsedTransaction) {
            unparsedDetail + "\n"
        } else {
            ""
        }
        return "$prefix${item.sourcePackage}\n$title\n$body"
    }

    fun body(item: TransactionInboxItem, unknownFallback: String, unparsedDetail: String): String {
        val title: String = item.title.ifBlank { unknownFallback }
        val body: String = item.text.ifBlank { unknownFallback }
        val prefix: String = if (!item.hasParsedTransaction) unparsedDetail + "\n" else ""
        return "$prefix$title\n$body"
    }
}
