package com.ftracker.mobile.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ftracker.mobile.feature.accounts.data.local.AccountDao
import com.ftracker.mobile.feature.accounts.data.local.AccountIdentifierEntity
import com.ftracker.mobile.feature.accounts.data.local.RewardEntryEntity
import com.ftracker.mobile.feature.accounts.data.local.StatementSummaryEntity
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.data.local.CardStatementEntity
import com.ftracker.mobile.feature.accounts.data.local.StatementPaymentEntity
import com.ftracker.mobile.feature.budgets.data.local.CategoryBudgetDao
import com.ftracker.mobile.feature.budgets.data.local.CategoryBudgetEntity
import com.ftracker.mobile.feature.rules.data.local.MerchantRuleDao
import com.ftracker.mobile.feature.rules.data.local.MerchantRuleEntity
import com.ftracker.mobile.feature.transactions.data.local.CapturedAlertEntity
import com.ftracker.mobile.feature.transactions.data.local.LedgerCategoryDao
import com.ftracker.mobile.feature.transactions.data.local.LedgerCategoryEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionInboxDao
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyDao
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyEntity
import com.ftracker.mobile.feature.transactions.data.local.CounterpartyIdentifierEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionFactEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionFactDao
import com.ftracker.mobile.feature.transactions.data.local.UserAlertTemplateDao
import com.ftracker.mobile.feature.transactions.data.local.UserAlertTemplateEntity
import com.ftracker.mobile.feature.accounts.data.local.StatementHandPaymentEntity
import com.ftracker.mobile.feature.pickers.data.PickerDao

@Database(
    entities = [
        CapturedAlertEntity::class,
        TransactionEntity::class,
        AccountEntity::class,
        CardStatementEntity::class,
        CategoryBudgetEntity::class,
        MerchantRuleEntity::class,
        LedgerCategoryEntity::class,
        RewardEntryEntity::class,
        StatementSummaryEntity::class,
        StatementPaymentEntity::class,
        StatementHandPaymentEntity::class,
        CounterpartyEntity::class,
        CounterpartyIdentifierEntity::class,
        TransactionFactEntity::class,
        AccountIdentifierEntity::class,
        UserAlertTemplateEntity::class
    ],
    version = 26,
    exportSchema = true
)
abstract class FtrackerDatabase : RoomDatabase() {
    abstract fun transactionInboxDao(): TransactionInboxDao
    abstract fun accountDao(): AccountDao
    abstract fun categoryBudgetDao(): CategoryBudgetDao
    abstract fun merchantRuleDao(): MerchantRuleDao
    abstract fun ledgerCategoryDao(): LedgerCategoryDao
    abstract fun counterpartyDao(): CounterpartyDao
    abstract fun transactionFactDao(): TransactionFactDao
    abstract fun pickerDao(): PickerDao
    abstract fun userAlertTemplateDao(): UserAlertTemplateDao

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
        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS transactions_new (
                        id TEXT NOT NULL PRIMARY KEY,
                        sourceAlertId TEXT NOT NULL,
                        sourceBankCode TEXT,
                        type TEXT NOT NULL,
                        amountMinor INTEGER NOT NULL,
                        currencyCode TEXT NOT NULL,
                        channel TEXT NOT NULL,
                        instrumentType TEXT NOT NULL,
                        instrumentLastDigits TEXT,
                        merchantName TEXT,
                        reference TEXT,
                        availableBalanceMinor INTEGER,
                        confidence REAL NOT NULL,
                        occurredAtEpochMs INTEGER NOT NULL,
                        createdAtEpochMs INTEGER NOT NULL,
                        updatedAtEpochMs INTEGER NOT NULL,
                        deletedAtEpochMs INTEGER,
                        isReviewed INTEGER NOT NULL,
                        possibleDuplicateOfId TEXT,
                        categoryId TEXT,
                        accountId TEXT,
                        transferCounterpartyAccountId TEXT,
                        FOREIGN KEY(sourceAlertId) REFERENCES captured_alerts(id)
                            ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(accountId) REFERENCES accounts(id)
                            ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(transferCounterpartyAccountId) REFERENCES accounts(id)
                            ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO transactions_new (
                        id, sourceAlertId, sourceBankCode, type, amountMinor, currencyCode, channel,
                        instrumentType, instrumentLastDigits, merchantName, reference, availableBalanceMinor,
                        confidence, occurredAtEpochMs, createdAtEpochMs, updatedAtEpochMs, deletedAtEpochMs,
                        isReviewed, possibleDuplicateOfId, categoryId, accountId, transferCounterpartyAccountId
                    )
                    SELECT
                        id, sourceAlertId, sourceBankCode, type, amountMinor, currencyCode, channel,
                        instrumentType, instrumentLastDigits, merchantName, reference, availableBalanceMinor,
                        confidence, occurredAtEpochMs, createdAtEpochMs, updatedAtEpochMs, deletedAtEpochMs,
                        isReviewed, possibleDuplicateOfId, categoryId, accountId, transferCounterpartyAccountId
                    FROM transactions
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE transactions")
                db.execSQL("ALTER TABLE transactions_new RENAME TO transactions")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_transactions_sourceAlertId ON transactions(sourceAlertId)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_transactions_reference ON transactions(reference)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_transactions_occurredAtEpochMs ON transactions(occurredAtEpochMs)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_transactions_updatedAtEpochMs ON transactions(updatedAtEpochMs)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_transactions_deletedAtEpochMs ON transactions(deletedAtEpochMs)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_transactions_accountId ON transactions(accountId)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_transactions_transferCounterpartyAccountId ON transactions(transferCounterpartyAccountId)"
                )
            }
        }
        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL(
                    "ALTER TABLE accounts ADD COLUMN isApproved INTEGER NOT NULL DEFAULT 1"
                )
            }
        }
        val MIGRATION_7_8: Migration = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL(
                    "ALTER TABLE captured_alerts ADD COLUMN dismissedAtEpochMs INTEGER"
                )
            }
        }
        val MIGRATION_8_9: Migration = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS category_budgets (
                        categoryId TEXT NOT NULL PRIMARY KEY,
                        amountMinor INTEGER NOT NULL,
                        updatedAtEpochMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }
        val MIGRATION_9_10: Migration = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS merchant_rules (
                        id TEXT NOT NULL PRIMARY KEY,
                        merchantContains TEXT NOT NULL,
                        categoryId TEXT NOT NULL,
                        position INTEGER NOT NULL,
                        updatedAtEpochMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }
        val MIGRATION_10_11: Migration = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL("ALTER TABLE transactions ADD COLUMN note TEXT")
                db.execSQL("ALTER TABLE transactions ADD COLUMN tagsJson TEXT")
            }
        }
        val MIGRATION_11_12: Migration = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ledger_categories (
                        id TEXT NOT NULL PRIMARY KEY,
                        label TEXT NOT NULL,
                        position INTEGER NOT NULL,
                        isBuiltIn INTEGER NOT NULL,
                        updatedAtEpochMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                seedBuiltInLedgerCategories(db)
            }
        }
        val MIGRATION_12_13: Migration = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL("ALTER TABLE transactions ADD COLUMN isTimeUnknown INTEGER NOT NULL DEFAULT 0")
                // ponytail: infer legacy date-only rows from IST midnight; a real midnight is rare.
                db.execSQL(
                    """
                    UPDATE transactions SET isTimeUnknown = 1
                    WHERE (occurredAtEpochMs + 19800000) % 86400000 = 0
                      AND EXISTS (
                        SELECT 1 FROM captured_alerts a
                        WHERE a.id = transactions.sourceAlertId
                          AND (a.sourcePackage LIKE 'statement.import.%'
                               OR a.postedAtEpochMs != transactions.occurredAtEpochMs)
                      )
                    """.trimIndent()
                )
                val junkAccounts: String = """
                    SELECT id FROM accounts
                    WHERE lastDigits IS NULL AND isApproved = 0 AND deletedAtEpochMs IS NULL
                      AND id NOT IN (SELECT accountId FROM card_statements)
                """.trimIndent()
                db.execSQL("UPDATE transactions SET accountId = NULL WHERE accountId IN ($junkAccounts)")
                db.execSQL(
                    """
                    UPDATE accounts
                    SET deletedAtEpochMs = CAST(strftime('%s','now') AS INTEGER) * 1000,
                        updatedAtEpochMs = CAST(strftime('%s','now') AS INTEGER) * 1000
                    WHERE id IN ($junkAccounts)
                    """.trimIndent()
                )
            }
        }
        val MIGRATION_13_14: Migration = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL(
                    """
                    UPDATE transactions
                    SET possibleDuplicateOfId = NULL,
                        updatedAtEpochMs = CAST(strftime('%s','now') AS INTEGER) * 1000
                    WHERE isReviewed = 1
                      AND deletedAtEpochMs IS NULL
                      AND possibleDuplicateOfId IS NOT NULL
                    """.trimIndent()
                )
            }
        }
        val MIGRATION_14_15: Migration = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL("ALTER TABLE ledger_categories ADD COLUMN emoji TEXT")
            }
        }
        val MIGRATION_15_16: Migration = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL("ALTER TABLE accounts ADD COLUMN statementDay INTEGER")
            }
        }
        val MIGRATION_16_17: Migration = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL("ALTER TABLE accounts ADD COLUMN pointValueMilliRupees INTEGER")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS reward_entries (
                        id TEXT NOT NULL PRIMARY KEY,
                        accountId TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        points INTEGER NOT NULL,
                        occurredAtEpochMs INTEGER NOT NULL,
                        note TEXT,
                        createdAtEpochMs INTEGER NOT NULL,
                        updatedAtEpochMs INTEGER NOT NULL,
                        deletedAtEpochMs INTEGER,
                        FOREIGN KEY(accountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_reward_entries_accountId_occurredAtEpochMs ON reward_entries (accountId, occurredAtEpochMs)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_reward_entries_updatedAtEpochMs ON reward_entries (updatedAtEpochMs)")
            }
        }
        val MIGRATION_17_18: Migration = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS statement_summaries (
                        id TEXT NOT NULL PRIMARY KEY,
                        accountId TEXT NOT NULL,
                        sourceBankCode TEXT NOT NULL,
                        periodStartEpochMs INTEGER NOT NULL,
                        periodEndEpochMs INTEGER NOT NULL,
                        cashbackMinor INTEGER,
                        pointsEarned INTEGER,
                        pointsLabel TEXT,
                        interestMinor INTEGER,
                        feesMinor INTEGER,
                        gstMinor INTEGER,
                        rewardEntryId TEXT,
                        createdAtEpochMs INTEGER NOT NULL,
                        updatedAtEpochMs INTEGER NOT NULL,
                        FOREIGN KEY(accountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_statement_summaries_accountId_periodEndEpochMs ON statement_summaries (accountId, periodEndEpochMs)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_statement_summaries_updatedAtEpochMs ON statement_summaries (updatedAtEpochMs)")
            }
        }
        val MIGRATION_18_19: Migration = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS statement_payments (
                        statementId TEXT NOT NULL,
                        transactionId TEXT NOT NULL,
                        amountMinor INTEGER NOT NULL,
                        PRIMARY KEY(statementId, transactionId),
                        FOREIGN KEY(statementId) REFERENCES card_statements(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(transactionId) REFERENCES transactions(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_statement_payments_transactionId ON statement_payments (transactionId)")
            }
        }
        val MIGRATION_19_20: Migration = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL("ALTER TABLE accounts ADD COLUMN mergedIntoAccountId TEXT")
            }
        }
        /** Utilization target per card (0 = off); existing rows get the default 30 from the column default. */
        val MIGRATION_20_21: Migration = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL("ALTER TABLE accounts ADD COLUMN utilizationTargetPercent INTEGER NOT NULL DEFAULT 30")
            }
        }
        val MIGRATION_21_22: Migration = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL("ALTER TABLE captured_alerts ADD COLUMN channelKind TEXT")
                db.execSQL("ALTER TABLE captured_alerts ADD COLUMN senderId TEXT")
                db.execSQL("ALTER TABLE captured_alerts ADD COLUMN subText TEXT")
                db.execSQL("ALTER TABLE captured_alerts ADD COLUMN isGroupSummary INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE captured_alerts ADD COLUMN matchedPatternId TEXT")
                db.execSQL("ALTER TABLE captured_alerts ADD COLUMN parseReasons TEXT")
                db.execSQL("ALTER TABLE captured_alerts ADD COLUMN isNoise INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE captured_alerts ADD COLUMN noiseReason TEXT")
                db.execSQL("ALTER TABLE captured_alerts ADD COLUMN alertKind TEXT NOT NULL DEFAULT 'TRANSACTION'")
                db.execSQL("ALTER TABLE captured_alerts ADD COLUMN isTruncated INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE captured_alerts SET isNoise = 1 WHERE parserVersion >= 300 AND parserVersion < 400")
                db.execSQL("ALTER TABLE transactions ADD COLUMN counterpartyId TEXT")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS transaction_facts (
                        id TEXT NOT NULL PRIMARY KEY,
                        sourceAlertId TEXT NOT NULL,
                        merchantRaw TEXT,
                        payerName TEXT,
                        payeeVpa TEXT,
                        payeeAccountMask TEXT,
                        payeeIfsc TEXT,
                        payerVpa TEXT,
                        payerAccountMask TEXT,
                        referenceKind TEXT,
                        utr TEXT,
                        rrn TEXT,
                        orderId TEXT,
                        gatewayDescriptor TEXT,
                        fieldSourceJson TEXT,
                        FOREIGN KEY(sourceAlertId) REFERENCES captured_alerts(id)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_transaction_facts_sourceAlertId ON transaction_facts(sourceAlertId)")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS counterparties (
                        id TEXT NOT NULL PRIMARY KEY,
                        kind TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        defaultCategoryId TEXT,
                        ownAccountId TEXT,
                        createdAtEpochMs INTEGER NOT NULL,
                        updatedAtEpochMs INTEGER NOT NULL,
                        deletedAtEpochMs INTEGER
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_counterparties_displayName ON counterparties(displayName)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_counterparties_updatedAtEpochMs ON counterparties(updatedAtEpochMs)")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS counterparty_identifiers (
                        id TEXT NOT NULL PRIMARY KEY,
                        counterpartyId TEXT NOT NULL,
                        idType TEXT NOT NULL,
                        normalizedValue TEXT NOT NULL,
                        source TEXT NOT NULL,
                        confidence REAL NOT NULL,
                        lastSeenAtEpochMs INTEGER NOT NULL,
                        createdAtEpochMs INTEGER NOT NULL,
                        updatedAtEpochMs INTEGER NOT NULL,
                        deletedAtEpochMs INTEGER,
                        FOREIGN KEY(counterpartyId) REFERENCES counterparties(id)
                            ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_counterparty_identifiers_counterpartyId ON counterparty_identifiers(counterpartyId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_counterparty_identifiers_idType_normalizedValue ON counterparty_identifiers(idType, normalizedValue)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_counterparty_identifiers_lastSeenAtEpochMs ON counterparty_identifiers(lastSeenAtEpochMs)")
            }
        }
        val MIGRATION_22_23: Migration = object : Migration(22, 23) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS account_identifiers (
                        id TEXT NOT NULL PRIMARY KEY,
                        accountId TEXT NOT NULL,
                        idType TEXT NOT NULL,
                        value TEXT NOT NULL,
                        source TEXT NOT NULL,
                        createdAtEpochMs INTEGER NOT NULL,
                        updatedAtEpochMs INTEGER NOT NULL,
                        deletedAtEpochMs INTEGER,
                        FOREIGN KEY(accountId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_account_identifiers_accountId ON account_identifiers(accountId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_account_identifiers_idType_value_accountId ON account_identifiers(idType, value, accountId)")
                db.execSQL("""
                    INSERT OR IGNORE INTO account_identifiers (id, accountId, idType, value, source, createdAtEpochMs, updatedAtEpochMs, deletedAtEpochMs)
                    SELECT lower(hex(randomblob(16))), m.mergedIntoAccountId, 'ISSUER_ALIAS', m.bankCode || ':' || m.lastDigits, 'MERGE', m.updatedAtEpochMs, m.updatedAtEpochMs, NULL
                    FROM accounts m JOIN accounts t ON t.id = m.mergedIntoAccountId
                    WHERE m.mergedIntoAccountId IS NOT NULL AND m.bankCode IS NOT NULL AND m.lastDigits IS NOT NULL
                """.trimIndent())
            }
        }
        val MIGRATION_23_24: Migration = object : Migration(23, 24) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL("ALTER TABLE merchant_rules ADD COLUMN counterpartyId TEXT")
            }
        }
        val MIGRATION_24_25: Migration = object : Migration(24, 25) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS user_alert_templates (
                        id TEXT NOT NULL PRIMARY KEY,
                        sender TEXT NOT NULL,
                        template TEXT NOT NULL,
                        createdAtEpochMs INTEGER NOT NULL,
                        updatedAtEpochMs INTEGER NOT NULL,
                        deletedAtEpochMs INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_user_alert_templates_sender ON user_alert_templates(sender)"
                )
            }
        }
        val MIGRATION_25_26: Migration = object : Migration(25, 26) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL("ALTER TABLE counterparties ADD COLUMN isAutoApproveAllowed INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE accounts ADD COLUMN isOwnAccount INTEGER NOT NULL DEFAULT 1")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS statement_hand_payments (
                        id TEXT NOT NULL,
                        statementId TEXT NOT NULL,
                        amountMinor INTEGER NOT NULL,
                        recordedAtEpochMs INTEGER NOT NULL,
                        excludedTransactionIds TEXT NOT NULL,
                        matchedMinor INTEGER NOT NULL,
                        PRIMARY KEY(id),
                        FOREIGN KEY(statementId) REFERENCES card_statements(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_statement_hand_payments_statementId " +
                        "ON statement_hand_payments(statementId)"
                )
                // A part payment recorded before v26 sits above its linked sum: keep it as a hand record.
                db.execSQL(
                    """
                    INSERT INTO statement_hand_payments
                        (id, statementId, amountMinor, recordedAtEpochMs, excludedTransactionIds, matchedMinor)
                    SELECT 'v26-' || s.id, s.id, s.paidMinor - COALESCE(SUM(p.amountMinor), 0), s.updatedAtEpochMs,
                        COALESCE((
                            SELECT group_concat(q.transactionId) FROM statement_payments q
                            JOIN card_statements t ON t.id = q.statementId WHERE t.accountId = s.accountId
                        ), ''), 0
                    FROM card_statements s LEFT JOIN statement_payments p ON p.statementId = s.id
                    WHERE s.deletedAtEpochMs IS NULL AND s.paidMinor < s.totalDueMinor
                    GROUP BY s.id
                    HAVING s.paidMinor > COALESCE(SUM(p.amountMinor), 0)
                    """.trimIndent()
                )
            }
        }
        val SEED_CATEGORIES_CALLBACK: RoomDatabase.Callback = object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase): Unit {
                seedBuiltInLedgerCategories(db)
            }
            override fun onOpen(db: SupportSQLiteDatabase): Unit {
                // ponytail: INSERT OR IGNORE backfills new built-ins; a user-deleted
                // built-in returns on next open. Upgrade: tombstone deleted built-in ids.
                seedBuiltInLedgerCategories(db)
            }
        }

        fun create(context: Context): FtrackerDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                FtrackerDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                    MIGRATION_11_12,
                    MIGRATION_12_13,
                    MIGRATION_13_14,
                    MIGRATION_14_15,
                    MIGRATION_15_16,
                    MIGRATION_16_17,
                    MIGRATION_17_18,
                    MIGRATION_18_19,
                    MIGRATION_19_20,
                    MIGRATION_20_21,
                    MIGRATION_21_22,
                    MIGRATION_22_23,
                    MIGRATION_23_24,
                    MIGRATION_24_25,
                    MIGRATION_25_26
                )
                .addCallback(SEED_CATEGORIES_CALLBACK)
                .build()
        }

        fun seedBuiltInLedgerCategories(db: SupportSQLiteDatabase): Unit {
            val rows: List<Pair<String, String>> = listOf(
                "dining" to "Dining",
                "groceries" to "Groceries",
                "transport" to "Transport",
                "shopping" to "Shopping",
                "bills" to "Bills",
                "health" to "Health",
                "entertainment" to "Entertainment",
                "transfer" to "Transfer",
                "income" to "Income",
                "other" to "Other",
                "refund" to "Refund",
                "cashback" to "Cashback",
                "repayment" to "Repayment"
            )
            rows.forEachIndexed { index, row ->
                val bindArgs: Array<Any> = arrayOf(row.first, row.second, index)
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO ledger_categories
                    (id, label, position, isBuiltIn, updatedAtEpochMs)
                    VALUES (?, ?, ?, 1, 0)
                    """.trimIndent(),
                    bindArgs
                )
            }
        }
    }
}
