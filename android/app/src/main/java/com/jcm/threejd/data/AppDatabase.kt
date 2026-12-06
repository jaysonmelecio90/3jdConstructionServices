package com.jcm.threejd.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

/**
 * Version 1. Every schema change must bump the version and add an explicit Migration to
 * MIGRATIONS (schemas are exported to app/schemas). Destructive fallback is never enabled,
 * so an app update can never wipe the records or the unsent queue.
 */
@Database(
    entities = [
        ClientEntity::class, ProjectEntity::class, WorkerEntity::class, ProjectWorkerEntity::class,
        ExpenseEntity::class, MaterialEntity::class, IncomeEntity::class, PayrollEntity::class,
        AdvanceEntity::class, LoanEntity::class, LoanPaymentEntity::class, CompanyEntity::class,
        OutboxEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sync(): SyncDao
    abstract fun outbox(): OutboxDao
    abstract fun query(): QueryDao
    abstract fun entries(): EntryDao

    companion object {
        val MIGRATIONS = arrayOf<Migration>()

        /** One database file per signed-in account, so switching accounts never mixes data. */
        fun create(context: Context, name: String): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, name)
                .addMigrations(*MIGRATIONS)
                .build()
    }
}
