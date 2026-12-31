package com.ftracker.mobile.feature.transactions.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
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
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCounterparty(counterparty: CounterpartyEntity): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIdentifier(identifier: CounterpartyIdentifierEntity): Long
    @Query("SELECT * FROM counterparties WHERE id = :id AND deletedAtEpochMs IS NULL LIMIT 1")
    suspend fun findCounterparty(id: String): CounterpartyEntity?
    @Query("SELECT * FROM counterparties WHERE id = :id LIMIT 1")
    suspend fun findCounterpartyAnyState(id: String): CounterpartyEntity?
    @Query("""
        SELECT c.* FROM counterparties c
        JOIN counterparty_identifiers i ON i.counterpartyId = c.id
        WHERE i.idType = :idType AND i.normalizedValue = :value
          AND i.deletedAtEpochMs IS NULL AND c.deletedAtEpochMs IS NULL
        LIMIT 1
    """)
    suspend fun findByIdentifier(idType: String, value: String): CounterpartyEntity?
    @Query("UPDATE counterparties SET defaultCategoryId = :categoryId, updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now) WHERE id = :id")
    suspend fun setDefaultCategory(id: String, categoryId: String, now: Long): Int
    @Query("UPDATE counterparties SET isAutoApproveAllowed = :isAllowed, updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now) WHERE id = :id")
    suspend fun setAutoApproveAllowed(id: String, isAllowed: Boolean, now: Long): Int
    @Query("""
        UPDATE counterparties
        SET displayName = :displayName, updatedAtEpochMs = MAX(updatedAtEpochMs + 1, :now)
        WHERE id = :id AND deletedAtEpochMs IS NULL
    """)
    suspend fun renameCounterparty(id: String, displayName: String, now: Long): Int
    @Query("SELECT * FROM counterparties WHERE ownAccountId = :accountId AND kind = 'OWN_ACCOUNT' AND deletedAtEpochMs IS NULL LIMIT 1")
    suspend fun findByOwnAccount(accountId: String): CounterpartyEntity?
    @Query("SELECT * FROM counterparties WHERE ownAccountId = :accountId AND kind = 'OWN_ACCOUNT' LIMIT 1")
    suspend fun findByOwnAccountAnyState(accountId: String): CounterpartyEntity?
    @Query("UPDATE counterparties SET displayName=:label, ownAccountId=:accountId, deletedAtEpochMs=NULL, updatedAtEpochMs=:now WHERE id=:id")
    suspend fun restoreAndRefreshOwnAccount(id: String, accountId: String, label: String, now: Long): Int
    @Query("UPDATE counterparty_identifiers SET counterpartyId=:to, updatedAtEpochMs=:now WHERE counterpartyId=:from AND deletedAtEpochMs IS NULL")
    suspend fun moveIdentifiers(from: String, to: String, now: Long): Int
    @Query("UPDATE counterparty_identifiers SET counterpartyId=:to, updatedAtEpochMs=:now WHERE id IN (:ids)")
    suspend fun moveSome(ids: List<String>, to: String, now: Long): Int
    @Query("UPDATE counterparty_identifiers SET deletedAtEpochMs=:now, updatedAtEpochMs=:now WHERE id=:id")
    suspend fun forgetIdentifier(id: String, now: Long): Int
    @Query("UPDATE counterparties SET deletedAtEpochMs=:now, updatedAtEpochMs=:now WHERE id=:id")
    suspend fun softDelete(id: String, now: Long): Int
    @Query("UPDATE counterparties SET deletedAtEpochMs=NULL, updatedAtEpochMs=:now WHERE id=:id")
    suspend fun restore(id: String, now: Long): Int
    @Query("SELECT * FROM counterparty_identifiers WHERE idType=:idType AND normalizedValue=:value LIMIT 1")
    suspend fun findIdentifierAnyState(idType: String, value: String): CounterpartyIdentifierEntity?
    @Query("SELECT * FROM counterparty_identifiers WHERE id=:id LIMIT 1")
    suspend fun findIdentifier(id: String): CounterpartyIdentifierEntity?
    @Query("UPDATE counterparty_identifiers SET deletedAtEpochMs=NULL, updatedAtEpochMs=:now WHERE id=:id")
    suspend fun restoreIdentifier(id: String, now: Long): Int
    @Query("UPDATE counterparty_identifiers SET lastSeenAtEpochMs=:now, updatedAtEpochMs=:now WHERE id=:id AND deletedAtEpochMs IS NULL")
    suspend fun touchIdentifier(id: String, now: Long): Int
    @Query("UPDATE counterparty_identifiers SET counterpartyId=:counterpartyId, source=:source, deletedAtEpochMs=NULL, confidence=1.0, lastSeenAtEpochMs=:now, updatedAtEpochMs=:now WHERE id=:id")
    suspend fun restoreAndRepointIdentifier(id: String, counterpartyId: String, source: String, now: Long): Int
    @Query("SELECT * FROM counterparties WHERE deletedAtEpochMs IS NULL ORDER BY displayName COLLATE NOCASE ASC")
    suspend fun listLive(): List<CounterpartyEntity>
    @Query("UPDATE merchant_rules SET counterpartyId=:intoId, updatedAtEpochMs=:now WHERE counterpartyId=:fromId")
    suspend fun repointMerchantRules(fromId: String, intoId: String, now: Long): Int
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

    @Query("SELECT * FROM counterparty_identifiers WHERE deletedAtEpochMs IS NULL ORDER BY lastSeenAtEpochMs DESC")
    suspend fun listLiveIdentifiers(): List<CounterpartyIdentifierEntity>
}
