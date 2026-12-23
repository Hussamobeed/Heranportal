package com.saba.portal.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "saved_accounts")
data class SavedAccountEntity(
    @PrimaryKey val accountKey: String,
    val role: String, // "distributor" | "grocery"
    val endpoint: String,
    val accountId: String,
    val accountCode: String,
    val displayName: String,
    val networkName: String,
    val currency: String = "ر.ي",
    val lastSyncAt: Long = 0L,
    val isActive: Boolean = false
)

@Entity(tableName = "distributor_summary")
data class DistributorSummaryEntity(
    @PrimaryKey val accountKey: String,
    val distributorId: String,
    val accountCode: String,
    val name: String,
    val currency: String,
    val totalCustodyMinor: Long,
    val shopCollectionsMinor: Long,
    val remittedToOwnerMinor: Long,
    val shopBalancesMinor: Long,
    val remainingToOwnerMinor: Long,
    val grossProfitMinor: Long,
    val remainingStockValueMinor: Long,
    val previousDebtMinor: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "custody_batches",
    indices = [Index("accountKey")]
)
data class CustodyBatchEntity(
    @PrimaryKey val id: String,
    val accountKey: String,
    val custodyNumber: Int,
    val status: String, // "open" | "closed"
    val occurredAt: String,
    val closedAt: String? = null,
    val notes: String = "",
    val totalCards: Int = 0,
    val soldCards: Int = 0,
    val remainingCards: Int = 0,
    val totalValueMinor: Long = 0L
)

@Entity(
    tableName = "custody_plans",
    indices = [Index("accountKey"), Index("custodyId")]
)
data class CustodyPlanEntity(
    @PrimaryKey val id: String,
    val accountKey: String,
    val custodyId: String,
    val planName: String,
    val system: String, // "hotspot" | "usermanager"
    val addedQty: Int,
    val soldQty: Int,
    val remainingQty: Int,
    val unitPriceMinor: Long
)

@Entity(
    tableName = "vouchers",
    indices = [Index("accountKey"), Index("custodyId"), Index("status"), Index("planName")]
)
data class VoucherItemEntity(
    @PrimaryKey val id: String,
    val accountKey: String,
    val custodyId: String = "",
    val batchId: String = "",
    val routerKey: String = "",
    val system: String = "usermanager",
    val planName: String,
    val username: String,
    val password: String = "",
    val serialNumber: String = "",
    val status: String = "available", // "available" | "delivered" | "sold" | "returned"
    val deliveredToShopId: String? = null,
    val priceMinor: Long = 0L,
    val updatedAt: Long = 0L
)

@Entity(
    tableName = "grocery_shops",
    indices = [Index("accountKey")]
)
data class GroceryShopEntity(
    @PrimaryKey val id: String,
    val accountKey: String,
    val name: String,
    val phone: String = "",
    val currency: String = "ر.ي",
    val active: Boolean = true,
    val balanceMinor: Long = 0L, // positive = shop owes distributor/owner
    val accountCode: String = "",
    val inviteCode: String = "",
    val collectionDueDate: String? = null,
    val collectionNote: String = "",
    val notes: String = "",
    @ColumnInfo(defaultValue = "none")
    val notifyChannel: String = "none", // "none" | "sms" | "whatsapp"
    val syncState: String = "synced"
)

@Entity(
    tableName = "grocery_prices",
    indices = [Index("accountKey"), Index("groceryId")]
)
data class GroceryPriceEntity(
    @PrimaryKey val id: String,
    val accountKey: String,
    val groceryId: String, // "" when representing supplier catalogue for grocery portal
    val planName: String,
    val system: String,
    val unitPriceMinor: Long,
    val giftThreshold: Int = 0,
    val giftQuantity: Int = 0
)

@Entity(
    tableName = "ledger_movements",
    indices = [Index("accountKey"), Index("groceryId"), Index("custodyId"), Index("occurredAt")]
)
data class LedgerMovementEntity(
    @PrimaryKey val id: String,
    val accountKey: String,
    val groceryId: String? = null,
    val groceryName: String = "",
    val custodyId: String? = null,
    val kind: String, // "delivery" | "payment" | "credit" | "opening" | "adjustment" | "settlement" | "return" | "remittance"
    val amountMinor: Long,
    val balanceAfterMinor: Long = 0L,
    val note: String = "",
    val occurredAt: String,
    val linesJson: String = "[]",
    val operationId: String,
    val syncState: String = "synced"
)

@Entity(
    tableName = "grocery_orders",
    indices = [Index("accountKey"), Index("groceryId"), Index("status")]
)
data class GroceryOrderEntity(
    @PrimaryKey val id: String,
    val accountKey: String,
    val groceryId: String,
    val groceryName: String = "",
    val status: String, // "pending" | "read" | "accepted" | "preparing" | "delivered" | "rejected"
    val totalMinor: Long,
    val note: String = "",
    val rejectionReason: String = "",
    val itemsJson: String = "[]",
    val createdAt: String,
    val updatedAt: String,
    val operationId: String,
    val syncState: String = "synced"
)

@Entity(
    tableName = "remittances",
    indices = [Index("accountKey")]
)
data class RemittanceEntity(
    @PrimaryKey val id: String,
    val accountKey: String,
    val custodyId: String? = null,
    val amountMinor: Long,
    val provider: String,
    val reference: String,
    val note: String = "",
    val status: String = "pending", // "pending" | "approved" | "rejected"
    val rejectionReason: String = "",
    val createdAt: String,
    val operationId: String,
    val syncState: String = "synced"
)

@Entity(
    tableName = "expenses",
    indices = [Index("accountKey"), Index("bucket")]
)
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val accountKey: String,
    val bucket: String, // "owner" | "personal"
    val amountMinor: Long,
    val note: String,
    val expenseDate: String,
    val status: String = "local", // "local" | "pending" | "synced" | "submitted" | "settled"
    val createdAt: String,
    val operationId: String,
    val syncState: String = "synced"
)

@Entity(
    tableName = "incentives",
    indices = [Index("accountKey")]
)
data class IncentiveEntity(
    @PrimaryKey val id: String,
    val accountKey: String,
    val targetKind: String, // "distributor" | "grocery"
    val targetName: String = "",
    val title: String,
    val planName: String,
    val dateFrom: String,
    val dateTo: String,
    val targetQuantity: Int,
    val achievedQuantity: Int,
    val rewardMinor: Long,
    val status: String, // "upcoming" | "active" | "eligible" | "paid" | "cancelled"
    val paidAt: String? = null,
    val note: String = ""
)

@Entity(
    tableName = "outbox_ops",
    indices = [Index("accountKey"), Index("createdAt")]
)
data class OutboxOpEntity(
    @PrimaryKey val operationId: String,
    val accountKey: String,
    val action: String,
    val payloadJson: String,
    val status: String = "pending", // "pending" | "failed"
    val errorMessage: String = "",
    val createdAt: Long
)

@Entity(tableName = "router_profiles")
data class RouterProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val host: String,
    val port: Int = 8728,
    val username: String,
    val useTls: Boolean = false,
    val preferredSystem: String = "auto", // "auto" | "hotspot" | "usermanager"
    val isDefault: Boolean = false
)
