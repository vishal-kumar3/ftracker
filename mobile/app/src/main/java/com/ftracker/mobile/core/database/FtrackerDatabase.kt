package com.ftracker.mobile.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ftracker.mobile.feature.accounts.data.local.AccountDao
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.transactions.data.local.CapturedAlertEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionInboxDao

@Database(
    entities = [
        CapturedAlertEntity::class,
        TransactionEntity::class,
        AccountEntity::class,
        CardStatementEntity::class
    ],
    version = 5,
    exportSchema = true
)
abstract class FtrackerDatabase : RoomDatabase() {
    abstract fun transactionInboxDao(): TransactionInboxDao
    abstract fun accountDao(): AccountDao

    companion object {
        private const val DATABASE_NAME: String = "ftracker.db"
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL("ALTER TABLE transactions ADD COLUMN categoryId TEXT")
            }
        }
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS accounts (
                        id TEXT NOT NULL PRIMARY KEY,
                        displayName TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        bankCode TEXT,
                        lastDigits TEXT,
                        currencyCode TEXT NOT NULL,
                        creditLimitMinor INTEGER,
                        rewardBaseBps INTEGER,
                        rewardCategoryJson TEXT,
                        colorHex TEXT,
                        isArchived INTEGER NOT NULL,
                        createdAtEpochMs INTEGER NOT NULL,
                        updatedAtEpochMs INTEGER NOT NULL,
                        deletedAtEpochMs INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_accounts_bankCode_lastDigits_kind ON accounts(bankCode, lastDigits, kind)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_accounts_updatedAtEpochMs ON accounts(updatedAtEpochMs)"
                )
                db.execSQL("ALTER TABLE transactions ADD COLUMN accountId TEXT")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_transactions_accountId ON transactions(accountId)"
                )
            }
        }
        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL("ALTER TABLE transactions ADD COLUMN transferCounterpartyAccountId TEXT")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_transactions_transferCounterpartyAccountId ON transactions(transferCounterpartyAccountId)"
                )
            }
        }
        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS card_statements (
                        id TEXT NOT NULL PRIMARY KEY,
                        accountId TEXT NOT NULL,
                        sourceAlertId TEXT,
                        totalDueMinor INTEGER NOT NULL,
                        minimumDueMinor INTEGER,
                        dueDateEpochMs INTEGER NOT NULL,
                        statementDateEpochMs INTEGER,
                        paidMinor INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        createdAtEpochMs INTEGER NOT NULL,
                        updatedAtEpochMs INTEGER NOT NULL,
                        deletedAtEpochMs INTEGER,
                        FOREIGN KEY(accountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_card_statements_accountId_dueDateEpochMs ON card_statements(accountId, dueDateEpochMs)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_card_statements_sourceAlertId ON card_statements(sourceAlertId)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_card_statements_updatedAtEpochMs ON card_statements(updatedAtEpochMs)"
                )
            }
        }

        fun create(context: Context): FtrackerDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                FtrackerDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .build()
        }
    }
}
