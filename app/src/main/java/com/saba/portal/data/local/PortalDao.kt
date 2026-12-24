package com.saba.portal.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PortalDao {

    @Query("SELECT * FROM saved_accounts ORDER BY isActive DESC, lastSyncAt DESC")
    fun observeSavedAccounts(): Flow<List<SavedAccountEntity>>

    @Query("SELECT * FROM saved_accounts WHERE isActive = 1 LIMIT 1")
    fun observeActiveAccount(): Flow<SavedAccountEntity?>

    @Query("SELECT * FROM saved_accounts WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveAccount(): SavedAccountEntity?

    @Query("UPDATE saved_accounts SET isActive = 0")
    suspend fun deactivateAllAccounts()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(account: SavedAccountEntity)

    @Query("DELETE FROM saved_accounts WHERE accountKey = :accountKey")
    suspend fun deleteAccount(accountKey: String)

    @Query("SELECT * FROM distributor_summary WHERE accountKey = :accountKey LIMIT 1")
    fun observeDistributorSummary(accountKey: String): Flow<DistributorSummaryEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDistributorSummary(summary: DistributorSummaryEntity)

    @Query("SELECT * FROM custody_batches WHERE accountKey = :accountKey ORDER BY custodyNumber DESC")
    fun observeCustodies(accountKey: String): Flow<List<CustodyBatchEntity>>

    @Query("DELETE FROM custody_batches WHERE accountKey = :accountKey")
    suspend fun clearCustodies(accountKey: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustodies(items: List<CustodyBatchEntity>)

    @Query("SELECT * FROM custody_plans WHERE accountKey = :accountKey ORDER BY planName ASC")
    fun observeCustodyPlans(accountKey: String): Flow<List<CustodyPlanEntity>>

    @Query("DELETE FROM custody_plans WHERE accountKey = :accountKey")
    suspend fun clearCustodyPlans(accountKey: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustodyPlans(items: List<CustodyPlanEntity>)

    @Query("SELECT * FROM vouchers WHERE accountKey = :accountKey ORDER BY updatedAt DESC, username ASC")
    fun observeVouchers(accountKey: String): Flow<List<VoucherItemEntity>>

    @Query("SELECT * FROM vouchers WHERE accountKey = :accountKey AND status = 'available' AND planName = :planName ORDER BY serialNumber ASC, username ASC LIMIT :limit")
    suspend fun takeAvailableVouchers(accountKey: String, planName: String, limit: Int): List<VoucherItemEntity>

    @Query("SELECT * FROM vouchers WHERE accountKey = :accountKey AND (username = :query OR serialNumber = :query) LIMIT 1")
    suspend fun findLocalVoucher(accountKey: String, query: String): VoucherItemEntity?

    @Query("UPDATE vouchers SET status = :status, deliveredToShopId = :shopId, updatedAt = :updatedAt WHERE id IN (:ids)")
    suspend fun updateVoucherStatus(ids: List<String>, status: String, shopId: String?, updatedAt: Long)

    @Query("DELETE FROM vouchers WHERE accountKey = :accountKey AND status = 'available'")
    suspend fun clearSyncedAvailableVouchers(accountKey: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVouchers(items: List<VoucherItemEntity>)

    @Query("SELECT * FROM grocery_shops WHERE accountKey = :accountKey ORDER BY active DESC, name ASC")
    fun observeShops(accountKey: String): Flow<List<GroceryShopEntity>>

    @Query("SELECT * FROM grocery_shops WHERE accountKey = :accountKey AND id = :shopId LIMIT 1")
    suspend fun getShop(accountKey: String, shopId: String): GroceryShopEntity?

    @Query("SELECT * FROM grocery_shops WHERE accountKey = :accountKey AND id = :shopId LIMIT 1")
    fun observeShop(accountKey: String, shopId: String): Flow<GroceryShopEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShops(items: List<GroceryShopEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShop(item: GroceryShopEntity)

    @Query("DELETE FROM grocery_shops WHERE accountKey = :accountKey AND syncState = 'synced'")
    suspend fun clearSyncedShops(accountKey: String)

    @Query("SELECT * FROM grocery_prices WHERE accountKey = :accountKey AND groceryId = :groceryId ORDER BY planName ASC")
    fun observePricesForGrocery(accountKey: String, groceryId: String): Flow<List<GroceryPriceEntity>>

    @Query("SELECT * FROM grocery_prices WHERE accountKey = :accountKey")
    fun observeAllPrices(accountKey: String): Flow<List<GroceryPriceEntity>>

    @Query("DELETE FROM grocery_prices WHERE accountKey = :accountKey")
    suspend fun clearPrices(accountKey: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPrices(items: List<GroceryPriceEntity>)

    @Query("SELECT * FROM ledger_movements WHERE accountKey = :accountKey ORDER BY occurredAt DESC")
    fun observeMovements(accountKey: String): Flow<List<LedgerMovementEntity>>

    @Query("SELECT * FROM ledger_movements WHERE accountKey = :accountKey AND groceryId = :shopId ORDER BY occurredAt DESC")
    fun observeShopMovements(accountKey: String, shopId: String): Flow<List<LedgerMovementEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMovements(items: List<LedgerMovementEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMovement(item: LedgerMovementEntity)

    @Query("DELETE FROM ledger_movements WHERE accountKey = :accountKey AND syncState = 'synced'")
    suspend fun clearSyncedMovements(accountKey: String)

    @Query("DELETE FROM ledger_movements WHERE accountKey = :accountKey AND operationId IN (:operationIds)")
    suspend fun deleteMovementsByOperationIds(accountKey: String, operationIds: List<String>)

    @Transaction
    suspend fun replaceSyncedShopsAndMovements(
        accountKey: String,
        shops: List<GroceryShopEntity>?,
        movements: List<LedgerMovementEntity>?
    ) {
        if (shops != null) {
            clearSyncedShops(accountKey)
            upsertShops(shops)
        }
        if (movements != null) {
            clearSyncedMovements(accountKey)
            val opIds = movements.map { it.operationId }.filter { it.isNotBlank() }.distinct()
            if (opIds.isNotEmpty()) {
                // Remove any local 'pending' copy whose server record has the same operationId
                // (even when older server rows had a Postgres-generated id != operationId).
                opIds.chunked(500).forEach { chunk ->
                    deleteMovementsByOperationIds(accountKey, chunk)
                }
            }
            upsertMovements(movements)
        }
    }

    @Query("DELETE FROM ledger_movements WHERE accountKey = :accountKey AND (id = :movementId OR operationId = :operationId)")
    suspend fun deleteMovementByIdOrOp(accountKey: String, movementId: String, operationId: String)

    @Query("SELECT * FROM ledger_movements WHERE accountKey = :accountKey AND groceryId = :shopId ORDER BY occurredAt ASC")
    suspend fun getShopMovementsAsc(accountKey: String, shopId: String): List<LedgerMovementEntity>

    @Transaction
    suspend fun deleteOfflineShopMovement(
        accountKey: String,
        shopId: String,
        movementId: String,
        operationId: String,
        outboxOp: OutboxOpEntity
    ) {
        deleteMovementByIdOrOp(accountKey, movementId, operationId)
        val remaining = getShopMovementsAsc(accountKey, shopId)
        var runningBalance = 0L
        val recalculated = remaining.map { m ->
            runningBalance += when (m.kind) {
                "credit", "return" -> -m.amountMinor
                else -> m.amountMinor
            }
            m.copy(balanceAfterMinor = runningBalance)
        }
        if (recalculated.isNotEmpty()) {
            upsertMovements(recalculated)
        }
        val shop = getShop(accountKey, shopId)
        if (shop != null) {
            upsertShop(shop.copy(balanceMinor = runningBalance, syncState = "pending"))
        }
        enqueueOutbox(outboxOp)
    }

    @Query("SELECT * FROM grocery_orders WHERE accountKey = :accountKey ORDER BY createdAt DESC")
    fun observeOrders(accountKey: String): Flow<List<GroceryOrderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOrders(items: List<GroceryOrderEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOrder(item: GroceryOrderEntity)

    @Query("DELETE FROM grocery_orders WHERE accountKey = :accountKey AND syncState = 'synced'")
    suspend fun clearSyncedOrders(accountKey: String)

    @Query("SELECT * FROM remittances WHERE accountKey = :accountKey ORDER BY createdAt DESC")
    fun observeRemittances(accountKey: String): Flow<List<RemittanceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRemittances(items: List<RemittanceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRemittance(item: RemittanceEntity)

    @Query("DELETE FROM remittances WHERE accountKey = :accountKey AND syncState = 'synced'")
    suspend fun clearSyncedRemittances(accountKey: String)

    @Query("SELECT * FROM expenses WHERE accountKey = :accountKey ORDER BY expenseDate DESC, createdAt DESC")
    fun observeExpenses(accountKey: String): Flow<List<ExpenseEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpenses(items: List<ExpenseEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpense(item: ExpenseEntity)

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun deleteExpense(id: String)

    @Query("DELETE FROM expenses WHERE accountKey = :accountKey AND syncState = 'synced'")
    suspend fun clearSyncedExpenses(accountKey: String)

    @Query("SELECT * FROM incentives WHERE accountKey = :accountKey ORDER BY dateTo DESC")
    fun observeIncentives(accountKey: String): Flow<List<IncentiveEntity>>

    @Query("DELETE FROM incentives WHERE accountKey = :accountKey")
    suspend fun clearIncentives(accountKey: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIncentives(items: List<IncentiveEntity>)

    @Query("SELECT * FROM outbox_ops WHERE accountKey = :accountKey ORDER BY createdAt ASC")
    fun observeOutbox(accountKey: String): Flow<List<OutboxOpEntity>>

    @Query("SELECT * FROM outbox_ops WHERE accountKey = :accountKey ORDER BY createdAt ASC")
    suspend fun getOutbox(accountKey: String): List<OutboxOpEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueOutbox(op: OutboxOpEntity)

    @Query("DELETE FROM outbox_ops WHERE operationId IN (:operationIds)")
    suspend fun deleteOutboxOps(operationIds: List<String>)

    @Query("UPDATE outbox_ops SET status = 'failed', errorMessage = :err WHERE operationId = :opId")
    suspend fun markOutboxError(opId: String, err: String)

    @Query("SELECT * FROM router_profiles ORDER BY isDefault DESC, name ASC")
    fun observeRouterProfiles(): Flow<List<RouterProfileEntity>>

    @Query("SELECT * FROM router_profiles WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefaultRouterProfile(): RouterProfileEntity?

    @Query("UPDATE router_profiles SET isDefault = 0")
    suspend fun clearDefaultRouterProfile()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRouterProfile(profile: RouterProfileEntity)

    @Query("DELETE FROM router_profiles WHERE id = :id")
    suspend fun deleteRouterProfile(id: String)

    @Transaction
    suspend fun recordOfflineShopMovement(
        shop: GroceryShopEntity,
        movement: LedgerMovementEntity,
        deliveredVoucherIds: List<String>,
        outboxOp: OutboxOpEntity
    ) {
        upsertShop(shop)
        upsertMovement(movement)
        if (deliveredVoucherIds.isNotEmpty()) {
            updateVoucherStatus(deliveredVoucherIds, "delivered", shop.id, System.currentTimeMillis())
        }
        enqueueOutbox(outboxOp)
    }
}
