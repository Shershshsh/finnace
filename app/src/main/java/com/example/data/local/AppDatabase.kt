package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AccountEntity::class,
        CategoryEntity::class,
        TransactionEntity::class,
        CreditCardEntity::class,
        DepositEntity::class,
        SavingsMovementEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun transactionDao(): TransactionDao
    abstract fun creditCardDao(): CreditCardDao
    abstract fun depositDao(): DepositDao
    abstract fun savingsMovementDao(): SavingsMovementDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN prevCardAccountId INTEGER")
                db.execSQL("ALTER TABLE transactions ADD COLUMN prevCardGraceChanged INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE transactions ADD COLUMN prevCardGraceStartEpochDay INTEGER")
                db.execSQL("ALTER TABLE transactions ADD COLUMN prevCardMinPayChanged INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE transactions ADD COLUMN prevCardMinPayEpochDay INTEGER")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE deposits ADD COLUMN productType TEXT NOT NULL DEFAULT 'DEPOSIT'")
                db.execSQL("ALTER TABLE deposits ADD COLUMN payoutDay INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE deposits ADD COLUMN promoRateBps INTEGER")
                db.execSQL("ALTER TABLE deposits ADD COLUMN promoEndEpochDay INTEGER")
                db.execSQL("ALTER TABLE deposits ADD COLUMN capitalizationEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS savings_movements (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        depositId INTEGER NOT NULL,
                        amountDeltaKopecks INTEGER NOT NULL,
                        epochDay INTEGER NOT NULL,
                        note TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE deposits ADD COLUMN plannedEndEpochDay INTEGER")
                db.execSQL("ALTER TABLE deposits ADD COLUMN excludeFromLiquidityBuffer INTEGER NOT NULL DEFAULT 0")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "balance_finance.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
