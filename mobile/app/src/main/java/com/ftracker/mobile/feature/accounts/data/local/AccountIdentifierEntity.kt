package com.ftracker.mobile.feature.accounts.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/** Extra identity for an account beyond accounts.lastDigits. Only ISSUER_ALIAS ("BANK:digits") is written today. */
@Entity(
    tableName = "account_identifiers",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["accountId"]),
        Index(value = ["idType", "value", "accountId"], unique = true)
    ]
)
data class AccountIdentifierEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val idType: String,
    val value: String,
    val source: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val deletedAtEpochMs: Long?
) {
    companion object {
        const val ISSUER_ALIAS: String = "ISSUER_ALIAS"
        const val SOURCE_MERGE: String = "MERGE"
        const val SOURCE_PARSER: String = "PARSER"
        const val SOURCE_USER: String = "USER"

        fun issuerAlias(accountId: String, bankCode: String, digits: String, source: String, nowEpochMs: Long): AccountIdentifierEntity =
            AccountIdentifierEntity(
                id = UUID.randomUUID().toString(),
                accountId = accountId,
                idType = ISSUER_ALIAS,
                value = "$bankCode:$digits",
                source = source,
                createdAtEpochMs = nowEpochMs,
                updatedAtEpochMs = nowEpochMs,
                deletedAtEpochMs = null
            )
    }
}
