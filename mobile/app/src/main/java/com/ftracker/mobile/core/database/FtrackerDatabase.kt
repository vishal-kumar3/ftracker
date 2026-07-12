package com.ftracker.mobile.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.ftracker.mobile.feature.transactions.data.local.CapturedAlertEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionInboxDao

@Database(
    entities = [CapturedAlertEntity::class, TransactionEntity::class],
    version = 1,
    exportSchema = true
)
abstract class FtrackerDatabase : RoomDatabase() {
    abstract fun transactionInboxDao(): TransactionInboxDao

    companion object {
        private const val DATABASE_NAME: String = "ftracker.db"

        fun create(context: Context): FtrackerDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                FtrackerDatabase::class.java,
                DATABASE_NAME
            ).build()
        }
    }
}
