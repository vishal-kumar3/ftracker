package com.ftracker.mobile.core.notifications

import com.ftracker.mobile.core.transactions.TransactionAlertInput

/**
 * A Gmail-style group summary ("3 new messages") carries one subject line per email in
 * EXTRA_TEXT_LINES. Joined, they read as one alert with the wrong amount, so each line is
 * its own input. The summary title ("3 new messages") changes on every re-post, so it is
 * dropped, and the source id is the summary key plus how many identical lines came before:
 * a re-post with one more line refreshes the existing alerts instead of storing them again.
 */
object NotificationBundle {
    fun split(
        key: String,
        sourcePackage: String,
        lines: List<String>,
        postedAtEpochMs: Long
    ): List<TransactionAlertInput> {
        val seen: MutableMap<String, Int> = mutableMapOf()
        return lines.map { line -> line.trim() }
            .filter { line -> line.isNotEmpty() }
            .map { line ->
                val occurrence: Int = seen.getOrDefault(line, 0)
                seen[line] = occurrence + 1
                TransactionAlertInput(
                    sourceId = "$key#line$occurrence",
                    sourcePackage = sourcePackage,
                    title = "",
                    text = line,
                    postedAtEpochMs = postedAtEpochMs
                )
            }
    }
}
