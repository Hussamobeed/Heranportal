package com.saba.portal.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SavedAccountEntity::class,
        DistributorSummaryEntity::class,
        CustodyBatchEntity::class,
        CustodyPlanEntity::class,
        VoucherItemEntity::class,
        GroceryShopEntity::class,
        GroceryPriceEntity::class,
        LedgerMovementEntity::class,
        GroceryOrderEntity::class,
        RemittanceEntity::class,
        ExpenseEntity::class,
        IncentiveEntity::class,
        OutboxOpEntity::class,
        RouterProfileEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class PortalDatabase : RoomDatabase() {
    abstract fun portalDao(): PortalDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE grocery_shops ADD COLUMN notifyChannel TEXT NOT NULL DEFAULT 'none'")
            }
        }

        @Volatile
        private var INSTANCE: PortalDatabase? = null

        fun getDatabase(context: Context): PortalDatabase =
            INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(
                    context.applicationContext,
                    PortalDatabase::class.java,
                    "saba_portal_db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
    }
}
