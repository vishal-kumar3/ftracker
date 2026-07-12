package com.ftracker.mobile

import android.app.Application
import android.util.Log
import com.ftracker.mobile.core.database.FtrackerDatabase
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
    val applicationScope: CoroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Durable write failed", throwable)
        }
    )

    private companion object {
        private const val TAG: String = "FtrackerApplication"
    }
}
