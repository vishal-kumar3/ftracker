package com.ftracker.mobile.core.database

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class FtrackerDatabaseMigrationTest {
    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        FtrackerDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    @Throws(IOException::class)
    fun migrate1To2AddsNullableCategoryId(): Unit {
        helper.createDatabase(TEST_DB, 1).apply {
            execSQL(
                """
                INSERT INTO captured_alerts (
                    id, fingerprint, notificationKey, sourcePackage, title, text, normalizedText,
                    postedAtEpochMs, firstSeenAtEpochMs, lastSeenAtEpochMs, parserVersion, hasParsedTransaction
                ) VALUES (
                    'alert-1', 'fp-1', 'key-1', 'com.bank', 'HDFCBK', 'text', 'text',
                    1, 1, 1, 1, 1
                )
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO transactions (
                    id, sourceAlertId, sourceBankCode, type, amountMinor, currencyCode, channel,
                    instrumentType, instrumentLastDigits, merchantName, reference, availableBalanceMinor,
                    confidence, occurredAtEpochMs, createdAtEpochMs, updatedAtEpochMs, deletedAtEpochMs,
                    isReviewed, possibleDuplicateOfId
                ) VALUES (
                    'tx-1', 'alert-1', 'HDFC', 'DEBIT', 100, 'INR', 'UPI',
                    'BANK_ACCOUNT', '1234', 'TEST', 'REF', NULL,
                    1.0, 1, 1, 1, NULL,
                    1, NULL
                )
                """.trimIndent()
            )
            close()
        }
        helper.runMigrationsAndValidate(TEST_DB, 2, true, FtrackerDatabase.MIGRATION_1_2).use { db ->
            db.query("SELECT categoryId FROM transactions WHERE id = 'tx-1'").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.isNull(0))
            }
        }
        val migrated = Room.databaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            FtrackerDatabase::class.java,
            TEST_DB
        )
            .addMigrations(FtrackerDatabase.MIGRATION_1_2)
            .build()
        migrated.close()
    }

    companion object {
        private const val TEST_DB: String = "migration-test"
    }
}
