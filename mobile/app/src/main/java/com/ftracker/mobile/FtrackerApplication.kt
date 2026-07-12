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
import com.ftracker.mobile.core.network.SyncSessionStore
import com.ftracker.mobile.core.network.WifiAddressResolver
import com.ftracker.mobile.feature.transactions.data.RoomTransactionInboxRepository
import com.ftracker.mobile.feature.transactions.domain.TransactionInboxRepository
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.time.Clock

class FtrackerApplication : Application() {
    private val database: FtrackerDatabase by lazy {
        FtrackerDatabase.create(this)
    }
    val transactionInboxRepository: TransactionInboxRepository by lazy {
        RoomTransactionInboxRepository(
            database = database,
            clock = Clock.systemUTC()
        )
    }
    val syncSessionStore: SyncSessionStore by lazy {
        InMemorySyncSessionStore()
    }
    val syncPin: SyncPin by lazy {
        SyncPin(clock = Clock.systemUTC())
    }
    val wifiAddressResolver: WifiAddressResolver by lazy {
        ConnectivityWifiAddressResolver(this)
    }
    val nsdServiceRegistrar: NsdServiceRegistrar by lazy {
        AndroidNsdServiceRegistrar(this)
    }
    val syncServer: KtorSyncServer by lazy {
        KtorSyncServer(
            repository = transactionInboxRepository,
            syncPin = syncPin,
            clock = Clock.systemUTC()
        )
    }
    val applicationScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Durable write failed", throwable)
        }
    )

    private companion object {
        private const val TAG: String = "FtrackerApplication"
    }
}
