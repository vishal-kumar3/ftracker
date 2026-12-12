package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.Dao
import androidx.room.Query

data class CounterpartyWithIdentifiers(
    val id: String,
    val kind: String,
    val displayName: String,
    val defaultCategoryId: String?,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?
)

@Dao
interface CounterpartyDao {
    @Query("""
        SELECT id, kind, displayName, defaultCategoryId, updatedAtEpochMs, deletedAtEpochMs
        FROM counterparties
        WHERE (updatedAtEpochMs > :afterUpdatedAtEpochMs
            OR (updatedAtEpochMs = :afterUpdatedAtEpochMs AND id > :afterId))
        ORDER BY updatedAtEpochMs ASC, id ASC
        LIMIT :limit
    """)
    suspend fun listCounterparties(
        afterUpdatedAtEpochMs: Long,
        afterId: String,
        limit: Int
    ): List<CounterpartyWithIdentifiers>

    @Query("""
        SELECT id, counterpartyId, idType, normalizedValue, source, confidence,
               lastSeenAtEpochMs, createdAtEpochMs, updatedAtEpochMs, deletedAtEpochMs
        FROM counterparty_identifiers
        WHERE counterpartyId = :counterpartyId AND deletedAtEpochMs IS NULL
        ORDER BY lastSeenAtEpochMs DESC
    """)
    suspend fun listIdentifiers(counterpartyId: String): List<CounterpartyIdentifierEntity>
}
