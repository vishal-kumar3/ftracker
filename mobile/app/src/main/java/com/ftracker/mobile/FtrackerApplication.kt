package com.ftracker.mobile

import android.app.Application
import android.util.Log
import com.ftracker.mobile.core.database.FtrackerDatabase
import com.ftracker.mobile.core.network.AndroidNsdServiceRegistrar
import com.ftracker.mobile.core.network.ConnectivityWifiAddressResolver
import com.ftracker.mobile.core.network.InMemorySyncSessionStore
import com.ftracker.mobile.core.network.KtorSyncServer
import com.ftracker.mobile.core.network.NsdServiceRegistrar
import com.ftracker.mobile.core.network.SyncPin
import com.ftracker.mobile.core.network.SyncParityDependencies
import com.ftracker.mobile.core.network.SyncPhoneSettings
import com.ftracker.mobile.feature.accounts.reminders.ReminderPreferences
import com.ftracker.mobile.core.network.SyncSessionStore
import com.ftracker.mobile.core.network.WifiAddressResolver
import com.ftracker.mobile.feature.accounts.data.RoomAccountRepository
import com.ftracker.mobile.feature.accounts.data.local.AccountEntity
import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.accounts.domain.CardLook
import com.ftracker.mobile.feature.accounts.reminders.StatementDueScheduler
import com.ftracker.mobile.feature.budgets.data.RoomCategoryBudgetStore
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetStore
import com.ftracker.mobile.feature.rules.data.RoomMerchantRuleStore
import com.ftracker.mobile.feature.rules.domain.MerchantRuleStore
import com.ftracker.mobile.feature.settings.AutoFilePreferences
import com.ftracker.mobile.feature.home.data.TodayIdLog
import com.ftracker.mobile.feature.settings.ThemePreferences
import com.ftracker.mobile.feature.transactions.data.RoomCategoryStore
import com.ftracker.mobile.feature.transactions.data.RoomTransactionInboxRepository
import com.ftracker.mobile.feature.transactions.domain.CategoryStore
import com.ftracker.mobile.feature.transactions.domain.CategoryUsageSource
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import com.ftracker.mobile.feature.transactions.data.CounterpartyLearner
import com.ftracker.mobile.feature.pickers.data.PickerOptionsRepository
import com.ftracker.mobile.feature.counterparties.data.RoomCounterpartyRepository
import com.ftracker.mobile.feature.counterparties.domain.CounterpartyRepository
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Clock

class FtrackerApplication : Application() {
    private val database: FtrackerDatabase by lazy {
        FtrackerDatabase.create(this)
    }
    val accountRepository: AccountRepository by lazy {
        RoomAccountRepository(
            database = database,
            clock = Clock.systemUTC()
        )
    }
    val transactionInboxRepository: TransactionInboxRepository by lazy {
        RoomTransactionInboxRepository(
            database = database,
            clock = Clock.systemUTC(),
            onStatementCaptured = { statement ->
                StatementDueScheduler.scheduleReminders(this, statement)
            },
            ruleStore = merchantRuleStore,
            isFamiliarAutoFileEnabled = { AutoFilePreferences(this).isFamiliarAutoFileEnabled() },
            onUserApproved = { id -> TodayIdLog(this, TodayIdLog.APPROVED_PREFS).record(listOf(id)) },
            onUserRemoved = { ids -> TodayIdLog(this, TodayIdLog.REMOVED_PREFS).record(ids) },
            userRemovedIds = { TodayIdLog(this, TodayIdLog.REMOVED_PREFS).idsToday() }
        )
    }
    val categoryBudgetStore: CategoryBudgetStore by lazy {
        RoomCategoryBudgetStore(database.categoryBudgetDao())
    }
    val merchantRuleStore: MerchantRuleStore by lazy {
        RoomMerchantRuleStore(database.merchantRuleDao())
    }
    val categoryStore: CategoryStore by lazy {
        RoomCategoryStore(database.ledgerCategoryDao())
    }
    val categoryUsageSource: CategoryUsageSource by lazy {
        CategoryUsageSource { sinceEpochMs: Long -> database.ledgerCategoryDao().categoryUsageSince(sinceEpochMs) }
    }
    val pickerOptionsRepository: PickerOptionsRepository by lazy {
        PickerOptionsRepository(database.pickerDao())
    }
    val counterpartyRepository: CounterpartyRepository by lazy {
        RoomCounterpartyRepository(database = database, clock = Clock.systemUTC())
    }
    val syncSessionStore: SyncSessionStore by lazy {
        InMemorySyncSessionStore()
    }
    val syncPin: SyncPin by lazy {
        SyncPin(clock = Clock.systemUTC())
    }
    val wifiAddressResolver: WifiAddressResolver by lazy {
        ConnectivityWifiAddressResolver()
    }
    val nsdServiceRegistrar: NsdServiceRegistrar by lazy {
        AndroidNsdServiceRegistrar(this)
    }
    val syncServer: KtorSyncServer by lazy {
        KtorSyncServer(
            repository = transactionInboxRepository,
            accountRepository = accountRepository,
            syncPin = syncPin,
            budgetStore = categoryBudgetStore,
            ruleStore = merchantRuleStore,
            categoryStore = categoryStore,
            clock = Clock.systemUTC(),
            parity = SyncParityDependencies(
                counterparties = counterpartyRepository,
                settings = syncPhoneSettings(),
                categoryUsage = categoryUsageSource,
                unlinkedVpas = { pickerOptionsRepository.unlinkedVpas() }
            )
        )
    }

    private fun syncPhoneSettings(): SyncPhoneSettings = object : SyncPhoneSettings {
        override var isFamiliarAutoFileEnabled: Boolean
            get() = AutoFilePreferences(this@FtrackerApplication).isFamiliarAutoFileEnabled()
            set(value) = AutoFilePreferences(this@FtrackerApplication).setFamiliarAutoFileEnabled(value)
        override var areDueRemindersEnabled: Boolean
            get() = ReminderPreferences(this@FtrackerApplication).areDueRemindersEnabled()
            set(value) = ReminderPreferences(this@FtrackerApplication).setDueRemindersEnabled(value)
    }
    val applicationScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Durable write failed", throwable)
        }
    )

    override fun onCreate(): Unit {
        super.onCreate()
        ThemePreferences(this).get().applyTo(this)
        applicationScope.launch {
            accountRepository.backfillAccountsFromTransactions()
            val now: Long = System.currentTimeMillis()
            val learner: CounterpartyLearner = CounterpartyLearner(
                database.counterpartyDao(),
                database.transactionInboxDao(),
                database
            )
            for (account in database.accountDao().listActiveAccounts()) {
                if (account.isApproved && account.deletedAtEpochMs == null) {
                    learner.ensureOwnAccount(account, now)
                }
            }
            fillMissingCardLooks()
            accountRepository.refreshOverdueStatuses()
            transactionInboxRepository.reparseUnmatchedAlerts()
            transactionInboxRepository.backfillCaptureMetadata()
            StatementDueScheduler.rescheduleOpenStatements(
                context = this@FtrackerApplication,
                statements = accountRepository.listOpenStatements()
            )
        }
    }

    /** Accounts from before covers were saved get a distinct one once, instead of hashing into duplicates. */
    private suspend fun fillMissingCardLooks(): Unit {
        val accounts: List<AccountEntity> = database.accountDao().listActiveAccounts().sortedBy { it.createdAtEpochMs }
        val used: MutableList<CardLook> = accounts.mapNotNull { account ->
            account.colorHex?.let { hex -> CardLook.of(hex, account.id) }
        }.toMutableList()
        for (account in accounts.filter { it.colorHex == null }) {
            val look: CardLook = CardLook.leastUsed(used)
            database.accountDao().fillMissingLook(account.id, look.hex)
            used.add(look)
        }
    }

    private companion object {
        private const val TAG: String = "FtrackerApplication"
    }
}
