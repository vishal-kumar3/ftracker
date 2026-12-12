package com.ftracker.mobile.core.notifications

import com.ftracker.mobile.core.transactions.TransactionAlertInput

/**
 * A Gmail-style group summary ("3 new messages") carries one subject line per email in
 * EXTRA_TEXT_LINES. Joined, they read as one alert with the wrong amount, so each line is
 * its own input.
 *
 * - While any email of the group is showing on its own, the summary is skipped: those
 *   notifications carry the full text, and splitting too would store each email twice.
 * - The summary title ("3 new messages") changes on every re-post, so it is dropped.
 * - The source id is the summary key, the bundle's epoch (first post time seen for this key
 *   since the summary was last removed), and how many identical lines came before. A re-post
 *   of the growing bundle refreshes the same alerts; a later bundle under the same key gets a
 *   new epoch, so a repeated subject ("₹60 spent") is stored again, not dropped.
 */
object NotificationBundle {
    fun shouldSplit(isGroupSummary: Boolean, lineCount: Int, hasActiveChildren: Boolean): Boolean {
        return isGroupSummary && lineCount > 0 && !hasActiveChildren
    }

    // ponytail: every line takes the summary's post time (the summary has no per-line time), so
    // an older line can land on a later day. Upgrade: read each email's own notification.
    fun split(
        key: String,
        epoch: Long,
        sourcePackage: String,
        lines: List<String>,
        postedAtEpochMs: Long,
        subText: String? = null
    ): List<TransactionAlertInput> {
        val seen: MutableMap<String, Int> = mutableMapOf()
        return lines.map { line -> line.trim() }
            .filter { line -> line.isNotEmpty() }
            .map { line ->
                val occurrence: Int = seen.getOrDefault(line, 0)
                seen[line] = occurrence + 1
                TransactionAlertInput(
                    sourceId = "$key#$epoch#line$occurrence",
                    sourcePackage = sourcePackage,
                    title = "",
                    text = line,
                    postedAtEpochMs = postedAtEpochMs,
                    isBundleLine = true,
                    subText = subText,
                    isGroupSummary = true
                )
            }
    }
}

/**
 * Bundle lifetimes per summary key, cleared when the summary is removed.
 * ponytail: in memory only. If the process dies while a bundle is showing, its next re-post
 * starts a new epoch and its lines are stored again (visible in Inbox, never dropped).
 * Upgrade: persist the epoch per key.
 */
class BundleEpochs {
    private val epochs: MutableMap<String, Long> = mutableMapOf()

    @Synchronized
    fun epochFor(key: String, postedAtEpochMs: Long): Long {
        return epochs.getOrPut(key) { postedAtEpochMs }
    }

    @Synchronized
    fun clear(key: String): Unit {
        epochs.remove(key)
    }
}
