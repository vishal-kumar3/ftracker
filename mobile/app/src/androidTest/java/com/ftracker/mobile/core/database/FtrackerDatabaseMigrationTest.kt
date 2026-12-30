package com.ftracker.mobile.core.database

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ftracker.mobile.feature.transactions.domain.CategoryUsage
import com.ftracker.mobile.feature.transactions.domain.LedgerCategories
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import kotlinx.coroutines.test.runTest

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

    @Test
    @Throws(IOException::class)
    fun migrate2To6AddsAccountsStatementsAndTransferFields(): Unit {
        helper.createDatabase(TEST_DB_V2, 2).apply {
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
                    isReviewed, possibleDuplicateOfId, categoryId
                ) VALUES (
                    'tx-1', 'alert-1', 'HDFC', 'DEBIT', 100, 'INR', 'UPI',
                    'ACCOUNT', '1234', 'TEST', 'REF', NULL,
                    1.0, 1, 1, 1, NULL,
                    1, NULL, NULL
                )
                """.trimIndent()
            )
            close()
        }
        helper.runMigrationsAndValidate(
            TEST_DB_V2,
            6,
            true,
            FtrackerDatabase.MIGRATION_2_3,
            FtrackerDatabase.MIGRATION_3_4,
            FtrackerDatabase.MIGRATION_4_5,
            FtrackerDatabase.MIGRATION_5_6
        ).use { db ->
            db.query("SELECT accountId, transferCounterpartyAccountId FROM transactions WHERE id = 'tx-1'")
                .use { cursor ->
                    assert(cursor.moveToFirst())
                    assert(cursor.isNull(0))
                    assert(cursor.isNull(1))
                }
            db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='accounts'").use { cursor ->
                assert(cursor.moveToFirst())
            }
            db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='card_statements'")
                .use { cursor ->
                    assert(cursor.moveToFirst())
                }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate6To7AddsIsApproved(): Unit {
        helper.createDatabase(TEST_DB_V6, 6).apply {
            execSQL(
                """
                INSERT INTO accounts (
                    id, displayName, kind, bankCode, lastDigits, currencyCode,
                    creditLimitMinor, rewardBaseBps, rewardCategoryJson, colorHex,
                    isArchived, createdAtEpochMs, updatedAtEpochMs, deletedAtEpochMs
                ) VALUES (
                    'acc-1', 'HDFC ••••1234', 'CREDIT_CARD', 'HDFC', '1234', 'INR',
                    NULL, NULL, NULL, NULL,
                    0, 1, 1, NULL
                )
                """.trimIndent()
            )
            close()
        }
        helper.runMigrationsAndValidate(
            TEST_DB_V6,
            7,
            true,
            FtrackerDatabase.MIGRATION_6_7
        ).use { db ->
            db.query("SELECT isApproved FROM accounts WHERE id = 'acc-1'").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.getInt(0) == 1)
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate7To8AddsDismissedAtEpochMs(): Unit {
        helper.createDatabase(TEST_DB_V7, 7).apply {
            execSQL(
                """
                INSERT INTO captured_alerts (
                    id, fingerprint, notificationKey, sourcePackage, title, text, normalizedText,
                    postedAtEpochMs, firstSeenAtEpochMs, lastSeenAtEpochMs, parserVersion, hasParsedTransaction
                ) VALUES (
                    'alert-1', 'fp-1', 'key-1', 'com.bank', 'HDFCBK', 'text', 'text',
                    1, 1, 1, 1, 0
                )
                """.trimIndent()
            )
            close()
        }
        helper.runMigrationsAndValidate(
            TEST_DB_V7,
            8,
            true,
            FtrackerDatabase.MIGRATION_7_8
        ).use { db ->
            db.query("SELECT dismissedAtEpochMs FROM captured_alerts WHERE id = 'alert-1'").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.isNull(0))
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate8To9CreatesCategoryBudgets(): Unit {
        helper.createDatabase(TEST_DB_V8, 8).close()
        helper.runMigrationsAndValidate(
            TEST_DB_V8,
            9,
            true,
            FtrackerDatabase.MIGRATION_8_9
        ).use { db ->
            db.execSQL(
                """
                INSERT INTO category_budgets (categoryId, amountMinor, updatedAtEpochMs)
                VALUES ('dining', 500000, 1)
                """.trimIndent()
            )
            db.query("SELECT amountMinor FROM category_budgets WHERE categoryId = 'dining'").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.getLong(0) == 500000L)
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate9To10CreatesMerchantRules(): Unit {
        helper.createDatabase(TEST_DB_V9, 9).close()
        helper.runMigrationsAndValidate(
            TEST_DB_V9,
            10,
            true,
            FtrackerDatabase.MIGRATION_9_10
        ).use { db ->
            db.execSQL(
                """
                INSERT INTO merchant_rules (id, merchantContains, categoryId, position, updatedAtEpochMs)
                VALUES ('rule-1', 'dominos', 'dining', 0, 1)
                """.trimIndent()
            )
            db.query("SELECT merchantContains FROM merchant_rules WHERE id = 'rule-1'").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.getString(0) == "dominos")
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate10To11AddsNoteAndTagsJson(): Unit {
        helper.createDatabase(TEST_DB_V10, 10).close()
        helper.runMigrationsAndValidate(
            TEST_DB_V10,
            11,
            true,
            FtrackerDatabase.MIGRATION_10_11
        ).use { db ->
            db.query("PRAGMA table_info(transactions)").use { cursor ->
                val names: MutableSet<String> = mutableSetOf()
                while (cursor.moveToNext()) {
                    names.add(cursor.getString(1))
                }
                assert(names.contains("note"))
                assert(names.contains("tagsJson"))
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate11To12CreatesLedgerCategories(): Unit {
        helper.createDatabase(TEST_DB_V11, 11).close()
        helper.runMigrationsAndValidate(
            TEST_DB_V11,
            12,
            true,
            FtrackerDatabase.MIGRATION_11_12
        ).use { db ->
            db.query("SELECT id FROM ledger_categories ORDER BY position ASC").use { cursor ->
                val ids: MutableList<String> = mutableListOf()
                while (cursor.moveToNext()) {
                    ids.add(cursor.getString(0))
                }
                assert(ids == LedgerCategories.IDS)
            }
        }
    }

    @Test
    fun migrate12To13AddsTimeUnknown(): Unit {
        helper.createDatabase(TEST_DB_V12, 12).close()
        helper.runMigrationsAndValidate(
            TEST_DB_V12,
            13,
            true,
            FtrackerDatabase.MIGRATION_12_13
        ).use { db ->
            db.query("PRAGMA table_info(transactions)").use { cursor ->
                var found: Boolean = false
                while (cursor.moveToNext()) {
                    if (cursor.getString(cursor.getColumnIndexOrThrow("name")) == "isTimeUnknown") {
                        found = true
                    }
                }
                assert(found)
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate13To14ClearsReviewedDuplicateFlags(): Unit {
        helper.createDatabase(TEST_DB_V13, 13).apply {
            execSQL(
                """
                INSERT INTO captured_alerts (
                    id, fingerprint, notificationKey, sourcePackage, title, text, normalizedText,
                    postedAtEpochMs, firstSeenAtEpochMs, lastSeenAtEpochMs, parserVersion, hasParsedTransaction
                ) VALUES ('alert-1', 'fp-1', 'key-1', 'com.bank', 'BANK', 'text', 'text', 1, 1, 1, 1, 1)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO transactions (
                    id, sourceAlertId, sourceBankCode, type, amountMinor, currencyCode, channel,
                    instrumentType, instrumentLastDigits, merchantName, reference, availableBalanceMinor,
                    confidence, occurredAtEpochMs, createdAtEpochMs, updatedAtEpochMs, deletedAtEpochMs,
                    isReviewed, possibleDuplicateOfId, categoryId, accountId, transferCounterpartyAccountId,
                    note, tagsJson, isTimeUnknown
                ) VALUES (
                    'tx-1', 'alert-1', 'HDFC', 'DEBIT', 100, 'INR', 'UPI', 'ACCOUNT', '1234',
                    'TEST', 'REF123', NULL, 1.0, 1, 1, 1, NULL, 1, 'tx-0', NULL, NULL, NULL, NULL, NULL, 0
                )
                """.trimIndent()
            )
            close()
        }
        helper.runMigrationsAndValidate(
            TEST_DB_V13,
            14,
            true,
            FtrackerDatabase.MIGRATION_13_14
        ).use { db ->
            db.query("SELECT possibleDuplicateOfId, updatedAtEpochMs FROM transactions WHERE id = 'tx-1'")
                .use { cursor ->
                    assert(cursor.moveToFirst())
                    assert(cursor.isNull(0))
                    assert(cursor.getLong(1) > 1L)
                }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate14To15AddsNullCategoryEmoji(): Unit {
        helper.createDatabase(TEST_DB_V14, 14).apply {
            execSQL(
                """
                INSERT INTO ledger_categories (id, label, position, isBuiltIn, updatedAtEpochMs)
                VALUES ('pets', 'Pets', 13, 0, 5)
                """.trimIndent()
            )
            close()
        }
        helper.runMigrationsAndValidate(
            TEST_DB_V14,
            15,
            true,
            FtrackerDatabase.MIGRATION_14_15
        ).use { db ->
            db.query("SELECT label, emoji FROM ledger_categories WHERE id = 'pets'").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.getString(0) == "Pets")
                assert(cursor.isNull(1))
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate15To16AddsNullStatementDay(): Unit {
        helper.createDatabase(TEST_DB_V15, 15).apply {
            execSQL(
                """
                INSERT INTO accounts (id, displayName, kind, bankCode, lastDigits, currencyCode, creditLimitMinor,
                    rewardBaseBps, rewardCategoryJson, colorHex, isArchived, isApproved, createdAtEpochMs,
                    updatedAtEpochMs, deletedAtEpochMs)
                VALUES ('acc-1', 'HDFC ••••1234', 'CREDIT_CARD', 'HDFC', '1234', 'INR', 10000000,
                    100, '{"dining":500}', NULL, 0, 1, 1, 1, NULL)
                """.trimIndent()
            )
            close()
        }
        helper.runMigrationsAndValidate(TEST_DB_V15, 16, true, FtrackerDatabase.MIGRATION_15_16).use { db ->
            db.query("SELECT rewardCategoryJson, statementDay FROM accounts WHERE id = 'acc-1'").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.getString(0) == "{\"dining\":500}")
                assert(cursor.isNull(1))
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate16To17AddsPointValueAndRewardEntries(): Unit {
        helper.createDatabase(TEST_DB_V16, 16).apply {
            execSQL(
                """
                INSERT INTO accounts (id, displayName, kind, bankCode, lastDigits, currencyCode, creditLimitMinor,
                    rewardBaseBps, rewardCategoryJson, colorHex, isArchived, isApproved, createdAtEpochMs,
                    updatedAtEpochMs, deletedAtEpochMs, statementDay)
                VALUES ('acc-1', 'HDFC ••••1234', 'CREDIT_CARD', 'HDFC', '1234', 'INR', 10000000,
                    100, NULL, NULL, 0, 1, 1, 1, NULL, 4)
                """.trimIndent()
            )
            close()
        }
        helper.runMigrationsAndValidate(TEST_DB_V16, 17, true, FtrackerDatabase.MIGRATION_16_17).use { db ->
            db.execSQL(
                "INSERT INTO reward_entries (id, accountId, kind, points, occurredAtEpochMs, note, createdAtEpochMs, updatedAtEpochMs, deletedAtEpochMs) VALUES ('r1', 'acc-1', 'EARNED', 120, 5, NULL, 5, 5, NULL)"
            )
            db.query("SELECT statementDay, pointValueMilliRupees FROM accounts WHERE id = 'acc-1'").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.getInt(0) == 4)
                assert(cursor.isNull(1))
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate19To20KeepsExistingAccountsUnmerged(): Unit {
        val name = "migration-test-v19"
        helper.createDatabase(name, 19).apply {
            execSQL("INSERT INTO accounts (id, displayName, kind, currencyCode, isArchived, isApproved, createdAtEpochMs, updatedAtEpochMs) VALUES ('old','Sample','BANK','INR',0,1,1,1)")
            close()
        }
        helper.runMigrationsAndValidate(name, 20, true, FtrackerDatabase.MIGRATION_19_20).use { db ->
            db.query("SELECT mergedIntoAccountId FROM accounts WHERE id='old'").use {
                org.junit.Assert.assertTrue(it.moveToFirst() && it.isNull(0))
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate20To21DefaultsUtilizationTargetTo30(): Unit {
        val name = "migration-test-v20-utilization"
        helper.createDatabase(name, 20).apply {
            execSQL("INSERT INTO accounts (id, displayName, kind, currencyCode, creditLimitMinor, isArchived, isApproved, createdAtEpochMs, updatedAtEpochMs) VALUES ('card','Test Card','CREDIT_CARD','INR',10000000,0,1,1,1)")
            close()
        }
        helper.runMigrationsAndValidate(name, 21, true, FtrackerDatabase.MIGRATION_20_21).use { db ->
            db.query("SELECT utilizationTargetPercent, updatedAtEpochMs FROM accounts WHERE id='card'").use {
                org.junit.Assert.assertTrue(it.moveToFirst())
                org.junit.Assert.assertEquals(30, it.getInt(0))
                org.junit.Assert.assertEquals(1L, it.getLong(1))
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate21To22AddsCaptureMetadataAndFacts(): Unit {
        val name: String = "migration-test-v21-capture"
        helper.createDatabase(name, 21).apply {
            execSQL(
                """
                INSERT INTO captured_alerts (
                    id, fingerprint, notificationKey, sourcePackage, title, text, normalizedText,
                    postedAtEpochMs, firstSeenAtEpochMs, lastSeenAtEpochMs, parserVersion,
                    hasParsedTransaction, dismissedAtEpochMs
                ) VALUES
                    ('noise-alert', 'noise-fp', 'noise-key', 'com.bank', 'BANK', 'otp', 'otp',
                     1, 1, 1, 300, 0, 2),
                    ('normal-alert', 'normal-fp', 'normal-key', 'com.bank', 'BANK', 'spent', 'spent',
                     1, 1, 1, 1, 0, NULL)
                """.trimIndent()
            )
            close()
        }
        helper.runMigrationsAndValidate(name, 22, true, FtrackerDatabase.MIGRATION_21_22).use { db ->
            db.query("SELECT isNoise, isGroupSummary, channelKind, senderId FROM captured_alerts WHERE id='noise-alert'")
                .use { cursor ->
                    assert(cursor.moveToFirst())
                    assert(cursor.getInt(0) == 1)
                    assert(cursor.getInt(1) == 0)
                    assert(cursor.isNull(2))
                    assert(cursor.isNull(3))
                }
            db.query("SELECT isNoise FROM captured_alerts WHERE id='normal-alert'")
                .use { cursor ->
                    assert(cursor.moveToFirst())
                    assert(cursor.getInt(0) == 0)
                }
            db.query("SELECT COUNT(*) FROM transaction_facts")
                .use { cursor ->
                    assert(cursor.moveToFirst())
                    assert(cursor.getInt(0) == 0)
                }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate24To25CreatesUserAlertTemplates(): Unit {
        val name: String = "migration-test-v24-user-templates"
        helper.createDatabase(name, 24).apply {
            execSQL(
                """
                INSERT INTO merchant_rules (id, merchantContains, categoryId, position, updatedAtEpochMs, counterpartyId)
                VALUES ('rule-1', 'Test', 'dining', 0, 1, NULL)
                """.trimIndent()
            )
            close()
        }
        helper.runMigrationsAndValidate(name, 25, true, FtrackerDatabase.MIGRATION_24_25).use { db ->
            db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='user_alert_templates'")
                .use { cursor ->
                    assert(cursor.moveToFirst())
                }
            db.execSQL(
                """
                INSERT INTO user_alert_templates (
                    id, sender, template, createdAtEpochMs, updatedAtEpochMs, deletedAtEpochMs
                ) VALUES (
                    'tpl-1', 'Test Bank',
                    'Test Bank Mystery rail: Rs {AMOUNT} {DIRECTION} for {PAYEE}. Mask {ACCOUNT}. Date {DATE}. Ref {REF}',
                    1, 1, NULL
                )
                """.trimIndent()
            )
            db.query("SELECT sender, template, deletedAtEpochMs FROM user_alert_templates WHERE id='tpl-1'")
                .use { cursor ->
                    assert(cursor.moveToFirst())
                    assert(cursor.getString(0) == "Test Bank")
                    assert(cursor.getString(1).contains("{AMOUNT}"))
                    assert(cursor.isNull(2))
                }
            db.query("PRAGMA table_info(user_alert_templates)").use { cursor ->
                val columns: MutableSet<String> = mutableSetOf()
                while (cursor.moveToNext()) {
                    columns.add(cursor.getString(1))
                }
                assert(!columns.contains("rawAlert"))
                assert(!columns.contains("amountMinor"))
                assert(!columns.contains("vpa"))
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate25To26KeepsPartPaymentsAsHandRecordsAndDefaultsOptIns(): Unit {
        val name: String = "migration-test-v25-hand-payments"
        helper.createDatabase(name, 25).apply {
            execSQL(
                """
                INSERT INTO accounts (id, displayName, kind, currencyCode, isArchived, isApproved, createdAtEpochMs,
                    updatedAtEpochMs, utilizationTargetPercent)
                VALUES ('acc-1', 'Test card', 'CREDIT_CARD', 'INR', 0, 1, 1, 1, 30)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO counterparties (id, kind, displayName, createdAtEpochMs, updatedAtEpochMs)
                VALUES ('cp-1', 'MERCHANT', 'Test Cafe', 1, 1)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO card_statements (id, accountId, totalDueMinor, dueDateEpochMs, paidMinor, status,
                    createdAtEpochMs, updatedAtEpochMs)
                VALUES ('st-part', 'acc-1', 10000, 100, 2500, 'PARTIAL', 1, 7),
                    ('st-paid', 'acc-1', 10000, 100, 10000, 'PAID', 1, 7)
                """.trimIndent()
            )
            // Another bill's detected repayment must never be matched to st-part's hand record.
            execSQL("INSERT INTO statement_payments (statementId, transactionId, amountMinor) VALUES ('st-paid', 'txn-a', 10000)")
            close()
        }
        helper.runMigrationsAndValidate(name, 26, true, FtrackerDatabase.MIGRATION_25_26).use { db ->
            db.query("SELECT excludedTransactionIds FROM statement_hand_payments").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.getString(0) == "txn-a")
            }
            db.query("SELECT statementId, amountMinor, recordedAtEpochMs, matchedMinor FROM statement_hand_payments")
                .use { cursor ->
                    assert(cursor.count == 1)
                    assert(cursor.moveToFirst())
                    assert(cursor.getString(0) == "st-part")
                    assert(cursor.getLong(1) == 2_500L)
                    assert(cursor.getLong(2) == 7L)
                    assert(cursor.getLong(3) == 0L)
                }
            db.query("SELECT isOwnAccount FROM accounts").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.getInt(0) == 1)
            }
            db.query("SELECT isAutoApproveAllowed FROM counterparties").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.getInt(0) == 1)
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate23To24AddsCounterpartyIdToMerchantRules(): Unit {
        val name: String = "migration-test-v23-counterparty-rule"
        helper.createDatabase(name, 23).apply {
            execSQL(
                """
                INSERT INTO merchant_rules (id, merchantContains, categoryId, position, updatedAtEpochMs)
                VALUES ('rule-1', 'Test', 'dining', 0, 1)
                """.trimIndent()
            )
            close()
        }
        helper.runMigrationsAndValidate(name, 24, true, FtrackerDatabase.MIGRATION_23_24).use { db ->
            db.query("SELECT merchantContains, counterpartyId FROM merchant_rules WHERE id='rule-1'")
                .use { cursor ->
                    assert(cursor.moveToFirst())
                    assert(cursor.getString(0) == "Test")
                    assert(cursor.isNull(1))
                }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate22To23BackfillsIssuerAliasForMergedCards(): Unit {
        val name: String = "migration-test-v22-identifiers"
        helper.createDatabase(name, 22).apply {
            execSQL(
                """
                INSERT INTO accounts (
                    id, displayName, kind, bankCode, lastDigits, currencyCode,
                    creditLimitMinor, rewardBaseBps, rewardCategoryJson, colorHex,
                    isArchived, isApproved, createdAtEpochMs, updatedAtEpochMs, deletedAtEpochMs,
                    statementDay, pointValueMilliRupees, mergedIntoAccountId, utilizationTargetPercent
                ) VALUES
                    ('target', 'HDFC ••••1357', 'CREDIT_CARD', 'HDFC', '1357', 'INR',
                     10000000, NULL, NULL, NULL, 0, 1, 1, 1, NULL, NULL, NULL, NULL, 30),
                    ('src', 'SLICE ••••1357', 'CREDIT_CARD', 'SLICE', '1357', 'INR',
                     NULL, NULL, NULL, NULL, 0, 0, 1, 5, 2, NULL, NULL, 'target', 30)
                """.trimIndent()
            )
            close()
        }
        helper.runMigrationsAndValidate(name, 23, true, FtrackerDatabase.MIGRATION_22_23).use { db ->
            db.query("SELECT accountId, value, source FROM account_identifiers").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.getString(0) == "target")
                assert(cursor.getString(1) == "SLICE:1357")
                assert(cursor.getString(2) == "MERGE")
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate18To19CreatesStatementPayments(): Unit {
        helper.createDatabase(TEST_DB_V18, 18).apply {
            execSQL(
                """
                INSERT INTO accounts (id, displayName, kind, bankCode, lastDigits, currencyCode, creditLimitMinor,
                    rewardBaseBps, rewardCategoryJson, colorHex, isArchived, isApproved, createdAtEpochMs,
                    updatedAtEpochMs, deletedAtEpochMs, statementDay, pointValueMilliRupees)
                VALUES ('acc-1', 'HDFC ••••1234', 'CREDIT_CARD', 'HDFC', '1234', 'INR', 10000000,
                    NULL, NULL, NULL, 0, 1, 1, 1, NULL, NULL, NULL)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO card_statements (id, accountId, sourceAlertId, totalDueMinor, minimumDueMinor,
                    dueDateEpochMs, statementDateEpochMs, paidMinor, status, createdAtEpochMs, updatedAtEpochMs,
                    deletedAtEpochMs)
                VALUES ('st-1', 'acc-1', NULL, 500000, NULL, 9, 1, 200000, 'PARTIAL', 1, 1, NULL)
                """.trimIndent()
            )
            close()
        }
        helper.runMigrationsAndValidate(TEST_DB_V18, 19, true, FtrackerDatabase.MIGRATION_18_19).use { db ->
            db.query("SELECT paidMinor, status FROM card_statements WHERE id = 'st-1'").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.getLong(0) == 200000L)
                assert(cursor.getString(1) == "PARTIAL")
            }
            db.query("SELECT COUNT(*) FROM statement_payments").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.getInt(0) == 0)
            }
        }
    }

    @Test
    @Throws(IOException::class)
    fun migrate17To18CreatesStatementSummaries(): Unit {
        helper.createDatabase(TEST_DB_V17, 17).apply {
            execSQL(
                """
                INSERT INTO accounts (id, displayName, kind, bankCode, lastDigits, currencyCode, creditLimitMinor,
                    rewardBaseBps, rewardCategoryJson, colorHex, isArchived, isApproved, createdAtEpochMs,
                    updatedAtEpochMs, deletedAtEpochMs, statementDay, pointValueMilliRupees)
                VALUES ('acc-1', 'SLICE ••••1234', 'CREDIT_CARD', 'SLICE', '1234', 'INR', 10000000,
                    NULL, NULL, NULL, 0, 1, 1, 1, NULL, NULL, 250)
                """.trimIndent()
            )
            close()
        }
        helper.runMigrationsAndValidate(TEST_DB_V17, 18, true, FtrackerDatabase.MIGRATION_17_18).use { db ->
            db.execSQL(
                """
                INSERT INTO statement_summaries (id, accountId, sourceBankCode, periodStartEpochMs, periodEndEpochMs,
                    cashbackMinor, pointsEarned, pointsLabel, interestMinor, feesMinor, gstMinor, rewardEntryId,
                    createdAtEpochMs, updatedAtEpochMs)
                VALUES ('s1', 'acc-1', 'SLICE', 1, 2, 2500, 120, 'monies', NULL, 1000, 180, NULL, 3, 3)
                """.trimIndent()
            )
            db.query("SELECT pointValueMilliRupees FROM accounts WHERE id = 'acc-1'").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.getInt(0) == 250)
            }
            db.query("SELECT interestMinor, gstMinor FROM statement_summaries WHERE id = 's1'").use { cursor ->
                assert(cursor.moveToFirst())
                assert(cursor.isNull(0))
                assert(cursor.getLong(1) == 180L)
            }
        }
    }

    @Test
    fun categoryUsageSinceCountsReviewedLiveRowsInWindow(): Unit = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database: FtrackerDatabase = Room.inMemoryDatabaseBuilder(context, FtrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val db = database.openHelper.writableDatabase
        fun insert(id: String, categoryId: String?, occurredAt: Long, isReviewed: Int, deletedAt: Long?, type: String = "DEBIT"): Unit {
            db.execSQL(
                """
                INSERT INTO captured_alerts (
                    id, fingerprint, notificationKey, sourcePackage, title, text, normalizedText,
                    postedAtEpochMs, firstSeenAtEpochMs, lastSeenAtEpochMs, parserVersion, hasParsedTransaction,
                    isGroupSummary, isNoise, alertKind, isTruncated
                ) VALUES ('alert-$id', 'fp-$id', 'key-$id', 'com.bank', 'BANK', 'text', 'text', 1, 1, 1, 1, 1, 0, 0, 'TRANSACTION', 0)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO transactions (
                    id, sourceAlertId, sourceBankCode, type, amountMinor, currencyCode, channel,
                    instrumentType, instrumentLastDigits, merchantName, reference, availableBalanceMinor,
                    confidence, occurredAtEpochMs, createdAtEpochMs, updatedAtEpochMs, deletedAtEpochMs,
                    isReviewed, possibleDuplicateOfId, categoryId, accountId, transferCounterpartyAccountId,
                    note, tagsJson, isTimeUnknown
                ) VALUES (
                    ?, ?, 'HDFC', ?, 100, 'INR', 'UPI', 'ACCOUNT', '1234', 'TEST', NULL, NULL,
                    1.0, ?, 1, 1, ?, ?, NULL, ?, NULL, NULL, NULL, NULL, 0
                )
                """.trimIndent(),
                arrayOf<Any?>(id, "alert-$id", type, occurredAt, deletedAt, isReviewed, categoryId)
            )
        }
        insert("t1", "dining", occurredAt = 2_000L, isReviewed = 1, deletedAt = null)
        insert("t2", "dining", occurredAt = 3_000L, isReviewed = 1, deletedAt = null)
        insert("t3", "dining", occurredAt = 4_000L, isReviewed = 0, deletedAt = null)
        insert("t4", "dining", occurredAt = 5_000L, isReviewed = 1, deletedAt = 6_000L)
        insert("t5", "groceries", occurredAt = 500L, isReviewed = 1, deletedAt = null)
        insert("t6", null, occurredAt = 2_000L, isReviewed = 1, deletedAt = null)
        insert("t7", "dining", occurredAt = 3_500L, isReviewed = 1, deletedAt = null, type = "CREDIT")
        val actual = database.ledgerCategoryDao().categoryUsageSince(1_000L)
        assert(actual == listOf(CategoryUsage("dining", uses = 2, lastUsedAtEpochMs = 3_000L)))
        database.close()
    }

    @Test
    fun emptyOpenSeedsBuiltInCategories(): Unit = runTest {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database: FtrackerDatabase = Room.inMemoryDatabaseBuilder(context, FtrackerDatabase::class.java)
            .addCallback(FtrackerDatabase.SEED_CATEGORIES_CALLBACK)
            .allowMainThreadQueries()
            .build()
        val ids: List<String> = database.ledgerCategoryDao().listAll().map { row -> row.id }
        assert(ids == LedgerCategories.IDS)
        database.close()
    }

    companion object {
        private const val TEST_DB: String = "migration-test"
        private const val TEST_DB_V2: String = "migration-test-v2"
        private const val TEST_DB_V6: String = "migration-test-v6"
        private const val TEST_DB_V7: String = "migration-test-v7"
        private const val TEST_DB_V8: String = "migration-test-v8"
        private const val TEST_DB_V9: String = "migration-test-v9"
        private const val TEST_DB_V10: String = "migration-test-v10"
        private const val TEST_DB_V11: String = "migration-test-v11"
        private const val TEST_DB_V12: String = "migration-test-v12"
        private const val TEST_DB_V13: String = "migration-test-v13"
        private const val TEST_DB_V14: String = "migration-test-v14"
        private const val TEST_DB_V15: String = "migration-test-v15"
        private const val TEST_DB_V16: String = "migration-test-v16"
        private const val TEST_DB_V17: String = "migration-test-v17"
        private const val TEST_DB_V18: String = "migration-test-v18"
    }
}
