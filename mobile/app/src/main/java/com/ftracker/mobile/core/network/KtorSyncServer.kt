package com.ftracker.mobile.core.network

import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import java.net.Inet4Address
import java.time.Clock
import java.util.concurrent.atomic.AtomicReference

class KtorSyncServer(
    private val repository: TransactionInboxRepository,
    private val accountRepository: com.ftracker.mobile.feature.accounts.domain.AccountRepository,
    private val syncPin: SyncPin,
    private val clock: Clock = Clock.systemUTC()
) {
    private val serverRef: AtomicReference<EmbeddedServer<*, *>?> = AtomicReference(null)

    fun start(address: Inet4Address): Unit {
        if (serverRef.get() != null) {
            return
        }
        val host: String = address.hostAddress
            ?: throw IllegalStateException("Wi-Fi address has no host")
        val server: EmbeddedServer<*, *> = embeddedServer(
            factory = CIO,
            host = host,
            port = PORT,
            module = {
                configureSyncApi(
                    repository = repository,
                    accountRepository = accountRepository,
                    syncPin = syncPin,
                    clock = clock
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
