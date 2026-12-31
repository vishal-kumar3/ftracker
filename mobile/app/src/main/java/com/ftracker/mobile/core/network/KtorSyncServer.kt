package com.ftracker.mobile.core.network

import com.ftracker.mobile.feature.accounts.domain.AccountRepository
import com.ftracker.mobile.feature.budgets.domain.CategoryBudgetStore
import com.ftracker.mobile.feature.rules.domain.MerchantRuleStore
import com.ftracker.mobile.feature.transactions.domain.CategoryStore
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import java.time.Clock
import java.util.concurrent.atomic.AtomicReference

class KtorSyncServer(
    private val repository: TransactionInboxRepository,
    private val accountRepository: AccountRepository,
    private val syncPin: SyncPin,
    private val budgetStore: CategoryBudgetStore,
    private val ruleStore: MerchantRuleStore,
    private val categoryStore: CategoryStore,
    private val clock: Clock = Clock.systemUTC(),
    private val parity: SyncParityDependencies = SyncParityDependencies()
) {
    private val serverRef: AtomicReference<EmbeddedServer<*, *>?> = AtomicReference(null)

    fun start(): Unit {
        if (serverRef.get() != null) {
            return
        }
        val server: EmbeddedServer<*, *> = embeddedServer(
            factory = CIO,
            host = "0.0.0.0",
            port = PORT,
            module = {
                configureSyncApi(
                    repository = repository,
                    accountRepository = accountRepository,
                    syncPin = syncPin,
                    clock = clock,
                    budgetStore = budgetStore,
                    ruleStore = ruleStore,
                    categoryStore = categoryStore,
                    parity = parity
                )
            }
        )
        if (!serverRef.compareAndSet(null, server)) {
            server.stop(gracePeriodMillis = 0L, timeoutMillis = 0L)
            return
        }
        server.start(wait = false)
    }

    fun stop(): Unit {
        val server: EmbeddedServer<*, *> = serverRef.getAndSet(null) ?: return
        server.stop(gracePeriodMillis = STOP_GRACE_MS, timeoutMillis = STOP_TIMEOUT_MS)
    }

    fun isRunning(): Boolean {
        return serverRef.get() != null
    }

    companion object {
        const val PORT: Int = 8080
        private const val STOP_GRACE_MS: Long = 500L
        private const val STOP_TIMEOUT_MS: Long = 2_000L
    }
}
