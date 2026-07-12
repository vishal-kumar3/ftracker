package com.ftracker.mobile.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ftracker.mobile.feature.transactions.data.local.CapturedAlertEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionEntity
import com.ftracker.mobile.feature.transactions.data.local.TransactionInboxDao

@Database(
    entities = [CapturedAlertEntity::class, TransactionEntity::class],
    version = 2,
    exportSchema = true
)
abstract class FtrackerDatabase : RoomDatabase() {
    abstract fun transactionInboxDao(): TransactionInboxDao

    companion object {
        private const val DATABASE_NAME: String = "ftracker.db"
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase): Unit {
                db.execSQL("ALTER TABLE transactions ADD COLUMN categoryId TEXT")
            }
        }

        fun create(context: Context): FtrackerDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                FtrackerDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(MIGRATION_1_2)
                .build()
        }
    }
}
