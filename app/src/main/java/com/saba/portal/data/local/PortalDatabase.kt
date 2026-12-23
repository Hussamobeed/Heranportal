package com.saba.portal.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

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
    version = 1,
    exportSchema = false
)
abstract class PortalDatabase : RoomDatabase() {
    abstract fun portalDao(): PortalDao

    companion object {
        @Volatile
        private var INSTANCE: PortalDatabase? = null

        fun getDatabase(context: Context): PortalDatabase =
            INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(
                    context.applicationContext,
                    PortalDatabase::class.java,
                    "saba_portal_db"
                ).build().also { INSTANCE = it }
            }
    }
}
