package com.ftracker.mobile.feature.pickers.data

import com.ftracker.mobile.feature.pickers.domain.PickerOption
import com.ftracker.mobile.feature.pickers.domain.PickerOrdering
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import kotlinx.coroutines.flow.Flow

class PickerOptionsRepository(private val dao: PickerDao) {
    suspend fun accounts(): List<PickerOption> {
        val options: List<PickerOption> = dao.listAccounts().map { row ->
            PickerOption(
                id = row.id,
                label = row.displayName,
                subtitle = row.lastDigits?.let { digits -> "••$digits" },
                usageCount = row.usageCount,
                lastUsedAt = row.lastUsedAt,
                searchKeys = listOfNotNull(row.lastDigits) +
                    row.identifierValues?.split('|').orEmpty()
            )
        }
        return options.sortedWith(PickerOrdering.byFrequencyThenRecent)
    }

    suspend fun merchants(): List<PickerOption> {
        val merged: MutableMap<String, PickerOption> = mutableMapOf()
        for (row in dao.listMerchants()) {
            val key: String = row.label.trim().lowercase()
            if (key.isEmpty()) continue
            val existing: PickerOption? = merged[key]
            merged[key] = PickerOption(
                id = existing?.id ?: row.id,
                label = existing?.label ?: row.label.trim(),
                subtitle = null,
                usageCount = (existing?.usageCount ?: 0) + row.usageCount,
                lastUsedAt = if (row.source == "COUNTERPARTY") {
                    existing?.lastUsedAt
                } else {
                    maxOfNullable(existing?.lastUsedAt, row.lastUsedAt)
                },
                searchKeys = existing?.searchKeys.orEmpty()
            )
        }
        return merged.values.toList().sortedWith(PickerOrdering.byFrequencyThenRecent)
    }

    suspend fun counterparties(): List<PickerOption> {
        val options: List<PickerOption> = dao.listCounterparties().map { row ->
            PickerOption(
                id = row.id,
                label = row.label.trim(),
                subtitle = counterpartySubtitle(row.kind, row.vpaCount),
                usageCount = row.usageCount,
                lastUsedAt = row.lastUsedAt
            )
        }
        return options.sortedWith(PickerOrdering.byFrequencyThenRecent)
    }

    fun observeTransactionsForPeriod(startEpochMs: Long, endEpochMs: Long): Flow<List<TransactionEntity>> =
        dao.observeTransactionsForPeriod(startEpochMs, endEpochMs)

    suspend fun unlinkedVpas(): List<UnlinkedVpaPickerRow> = dao.listUnlinkedVpas()

    private fun counterpartySubtitle(kind: String, vpaCount: Int): String {
        val kindLabel: String = when (kind) {
            "PERSON" -> "Person"
            "MERCHANT" -> "Merchant"
            "ISSUER" -> "Issuer"
            "BILLER" -> "Biller"
            "WALLET" -> "Wallet"
            else -> kind.lowercase().replaceFirstChar { ch -> ch.uppercaseChar() }
        }
        if (vpaCount <= 0) {
            return kindLabel
        }
        val vpaLabel: String = if (vpaCount == 1) "1 UPI ID" else "$vpaCount UPI IDs"
        return "$kindLabel · $vpaLabel"
    }

    private fun maxOfNullable(first: Long?, second: Long?): Long? =
        when {
            first == null -> second
            second == null -> first
            else -> maxOf(first, second)
        }
}
