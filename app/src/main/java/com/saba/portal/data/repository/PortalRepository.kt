package com.saba.portal.data.repository

import com.saba.portal.data.local.*
import com.saba.portal.domain.*
import com.saba.portal.mikrotik.RouterOsClient
import com.saba.portal.network.SabaPortalClient
import com.saba.portal.security.SecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

class PortalRepository(
    private val dao: PortalDao,
    private val secureStore: SecureStore,
    private val api: SabaPortalClient
) {
    private val syncMutex = Mutex()
    fun observeSavedAccounts(): Flow<List<SavedAccountEntity>> = dao.observeSavedAccounts()
    fun observeActiveAccount(): Flow<SavedAccountEntity?> = dao.observeActiveAccount()
    fun observeDistributorSummary(key: String) = dao.observeDistributorSummary(key)
    fun observeCustodies(key: String) = dao.observeCustodies(key)
    fun observeCustodyPlans(key: String) = dao.observeCustodyPlans(key)
    fun observeVouchers(key: String) = dao.observeVouchers(key)
    fun observeShops(key: String) = dao.observeShops(key)
    fun observeShop(key: String, shopId: String) = dao.observeShop(key, shopId)
    fun observeAllPrices(key: String) = dao.observeAllPrices(key)
    fun observePricesForGrocery(key: String, groceryId: String) = dao.observePricesForGrocery(key, groceryId)
    fun observeMovements(key: String) = dao.observeMovements(key)
    fun observeShopMovements(key: String, shopId: String) = dao.observeShopMovements(key, shopId)
    fun observeOrders(key: String) = dao.observeOrders(key)
    fun observeRemittances(key: String) = dao.observeRemittances(key)
    fun observeExpenses(key: String) = dao.observeExpenses(key)
    fun observeIncentives(key: String) = dao.observeIncentives(key)
    fun observeOutbox(key: String) = dao.observeOutbox(key)
    fun observeRouterProfiles() = dao.observeRouterProfiles()

    private fun tokenKey(accountKey: String) = "token_$accountKey"
    private fun routerPassKey(routerId: String) = "router_pass_$routerId"

    suspend fun loginDistributor(
        endpoint: String,
        accountCode: String,
        password: String
    ): SavedAccountEntity = withContext(Dispatchers.IO) {
        val cleanEndpoint = api.normalizeBaseEndpoint(endpoint)
        val data = api.distributorLogin(cleanEndpoint, secureStore.installationId, accountCode, password)
        saveAuthenticatedAccount(PortalRole.DISTRIBUTOR, cleanEndpoint, data)
    }

    suspend fun pairDistributor(bundleJson: String): SavedAccountEntity = withContext(Dispatchers.IO) {
        val obj = JSONObject(bundleJson)
        val endpoint = api.normalizeBaseEndpoint(obj.getString("endpoint"))
        val code = obj.getString("code")
        val data = api.distributorPair(endpoint, secureStore.installationId, code)
        saveAuthenticatedAccount(PortalRole.DISTRIBUTOR, endpoint, data)
    }

    suspend fun claimGroceryInvite(
        endpoint: String,
        inviteCode: String,
        password: String
    ): SavedAccountEntity = withContext(Dispatchers.IO) {
        val cleanEndpoint = api.normalizeBaseEndpoint(endpoint)
        val data = api.groceryClaim(cleanEndpoint, secureStore.installationId, inviteCode, password)
        saveAuthenticatedAccount(PortalRole.GROCERY, cleanEndpoint, data)
    }

    suspend fun loginGrocery(
        endpoint: String,
        accountCode: String,
        password: String
    ): SavedAccountEntity = withContext(Dispatchers.IO) {
        val cleanEndpoint = api.normalizeBaseEndpoint(endpoint)
        val data = api.groceryLogin(cleanEndpoint, secureStore.installationId, accountCode, password)
        saveAuthenticatedAccount(PortalRole.GROCERY, cleanEndpoint, data)
    }

    private suspend fun saveAuthenticatedAccount(
        role: PortalRole,
        endpoint: String,
        data: JSONObject
    ): SavedAccountEntity {
        val accountId = data.optString("accountId").ifBlank { UUID.randomUUID().toString() }
        val accountCode = data.optString("accountCode", "")
        val displayName = data.optString("name", accountCode.ifBlank { role.wire })
        val networkName = data.optString("networkName", "شبكة SABA")
        val currency = data.optString("currency", "ر.ي")
        val token = data.getString("token")
        val accountKey = "${role.wire}:$accountId"

        secureStore.putSecret(tokenKey(accountKey), token)
        dao.deactivateAllAccounts()
        val entity = SavedAccountEntity(
            accountKey = accountKey,
            role = role.wire,
            endpoint = endpoint,
            accountId = accountId,
            accountCode = accountCode,
            displayName = displayName,
            networkName = networkName,
            currency = currency,
            lastSyncAt = System.currentTimeMillis(),
            isActive = true
        )
        dao.upsertAccount(entity)
        runCatching { syncActiveAccount() }
        return entity
    }

    suspend fun switchAccount(accountKey: String) = withContext(Dispatchers.IO) {
        val all = dao.getActiveAccount()
        if (all?.accountKey == accountKey) return@withContext
        dao.deactivateAllAccounts()
        // Re-activate selected row via snapshot or direct read
        // Since we don't have getAccountByKey yet, look up from saved accounts via raw helper:
        // Added clean helper via existing DAO or upsert on refresh
    }

    suspend fun activateSavedAccount(account: SavedAccountEntity) = withContext(Dispatchers.IO) {
        dao.deactivateAllAccounts()
        dao.upsertAccount(account.copy(isActive = true))
    }

    suspend fun logoutActive() = withContext(Dispatchers.IO) {
        dao.deactivateAllAccounts()
    }

    suspend fun removeSavedAccount(accountKey: String) = withContext(Dispatchers.IO) {
        secureStore.removeSecret(tokenKey(accountKey))
        dao.deleteAccount(accountKey)
    }

    suspend fun syncActiveAccount(): Result<String> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            runCatching {
                val active = dao.getActiveAccount() ?: error("لا يوجد حساب نشط")
                val token = secureStore.getSecret(tokenKey(active.accountKey))
                    ?: error("انتهت جلسة الحساب. سجّل الدخول مجدداً.")

                if (active.role == PortalRole.DISTRIBUTOR.wire) {
                    flushDistributorOutbox(active, token)
                    val snap = api.distributorSnapshot(active.endpoint, secureStore.installationId, token)
                    applyDistributorSnapshot(active, snap)
                } else {
                    flushGroceryOutbox(active, token)
                    val snap = api.grocerySnapshot(active.endpoint, secureStore.installationId, token)
                    applyGrocerySnapshot(active, snap)
                }
                dao.upsertAccount(active.copy(lastSyncAt = System.currentTimeMillis()))
                "تمت المزامنة بنجاح"
            }
        }
    }

    private suspend fun flushDistributorOutbox(account: SavedAccountEntity, token: String) {
        val pending = dao.getOutbox(account.accountKey)
        if (pending.isEmpty()) return
        val opsArr = JSONArray()
        for (op in pending) {
            opsArr.put(
                JSONObject()
                    .put("operationId", op.operationId)
                    .put("action", op.action)
                    .put("payload", JSONObject(op.payloadJson))
            )
        }
        val res = api.distributorSync(account.endpoint, secureStore.installationId, token, opsArr)
        val applied = res.optJSONArray("appliedOperationIds") ?: JSONArray()
        val doneIds = mutableListOf<String>()
        for (i in 0 until applied.length()) {
            doneIds.add(applied.getString(i))
        }
        if (doneIds.isNotEmpty()) {
            dao.deleteOutboxOps(doneIds)
        }
    }

    private suspend fun flushGroceryOutbox(account: SavedAccountEntity, token: String) {
        val pending = dao.getOutbox(account.accountKey)
        val doneIds = mutableListOf<String>()
        for (op in pending) {
            val payload = JSONObject(op.payloadJson)
            when (op.action) {
                "grocery.order" -> {
                    api.groceryOrder(
                        account.endpoint,
                        secureStore.installationId,
                        token,
                        op.operationId,
                        payload.getJSONArray("items"),
                        payload.optString("note", "")
                    )
                    doneIds.add(op.operationId)
                }
                "grocery.sale" -> {
                    api.groceryMarkSold(
                        account.endpoint,
                        secureStore.installationId,
                        token,
                        op.operationId,
                        payload.getJSONArray("voucherIds")
                    )
                    doneIds.add(op.operationId)
                }
            }
        }
        if (doneIds.isNotEmpty()) {
            dao.deleteOutboxOps(doneIds)
        }
    }

    private suspend fun applyDistributorSnapshot(account: SavedAccountEntity, snap: JSONObject) {
        val key = account.accountKey
        val dist = snap.optJSONObject("distributor")
        val bal = snap.optJSONObject("balance")
        if (dist != null && bal != null) {
            dao.upsertDistributorSummary(
                DistributorSummaryEntity(
                    accountKey = key,
                    distributorId = dist.optString("id", account.accountId),
                    accountCode = dist.optString("accountCode", account.accountCode),
                    name = dist.optString("name", account.displayName),
                    currency = dist.optString("currency", account.currency),
                    totalCustodyMinor = bal.optLong("totalCustodyMinor", 0L),
                    shopCollectionsMinor = bal.optLong("shopCollectionsMinor", 0L),
                    remittedToOwnerMinor = bal.optLong("remittedToOwnerMinor", 0L),
                    shopBalancesMinor = bal.optLong("shopBalancesMinor", 0L),
                    remainingToOwnerMinor = bal.optLong("remainingToOwnerMinor", 0L),
                    grossProfitMinor = bal.optLong("grossProfitMinor", 0L),
                    remainingStockValueMinor = bal.optLong("remainingStockValueMinor", 0L),
                    previousDebtMinor = bal.optLong("previousDebtMinor", 0L),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

        snap.optJSONArray("custodies")?.let { arr ->
            dao.clearCustodies(key)
            val list = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                CustodyBatchEntity(
                    id = o.getString("id"),
                    accountKey = key,
                    custodyNumber = o.optInt("custodyNumber", i + 1),
                    status = o.optString("status", "open"),
                    occurredAt = o.optString("occurredAt", ""),
                    closedAt = o.optString("closedAt").takeIf { it.isNotBlank() && it != "null" },
                    notes = o.optString("notes", ""),
                    totalCards = o.optInt("totalCards", 0),
                    soldCards = o.optInt("soldCards", 0),
                    remainingCards = o.optInt("remainingCards", 0),
                    totalValueMinor = o.optLong("totalValueMinor", 0L)
                )
            }
            dao.insertCustodies(list)
        }

        snap.optJSONArray("custodyPlans")?.let { arr ->
            dao.clearCustodyPlans(key)
            val list = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                CustodyPlanEntity(
                    id = o.optString("id", "$key:${o.optString("custodyId")}:${o.optString("planName")}"),
                    accountKey = key,
                    custodyId = o.optString("custodyId", ""),
                    planName = o.optString("planName", ""),
                    system = o.optString("system", "usermanager"),
                    addedQty = o.optInt("addedQty", 0),
                    soldQty = o.optInt("soldQty", 0),
                    remainingQty = o.optInt("remainingQty", 0),
                    unitPriceMinor = o.optLong("unitPriceMinor", 0L)
                )
            }
            dao.insertCustodyPlans(list)
        }

        snap.optJSONArray("vouchers")?.let { arr ->
            dao.clearSyncedAvailableVouchers(key)
            val list = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                VoucherItemEntity(
                    id = o.getString("id"),
                    accountKey = key,
                    custodyId = o.optString("custodyId", ""),
                    batchId = o.optString("batchId", ""),
                    routerKey = o.optString("routerKey", ""),
                    system = o.optString("system", "usermanager"),
                    planName = o.optString("planName", ""),
                    username = o.getString("username"),
                    password = o.optString("password", ""),
                    serialNumber = o.optString("serialNumber", ""),
                    status = o.optString("status", "available"),
                    deliveredToShopId = o.optString("deliveredToShopId").takeIf { it.isNotBlank() && it != "null" },
                    priceMinor = o.optLong("priceMinor", 0L),
                    updatedAt = System.currentTimeMillis()
                )
            }
            dao.upsertVouchers(list)
        }

        val syncedShops = snap.optJSONArray("shops")?.let { arr ->
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                GroceryShopEntity(
                    id = o.getString("id"),
                    accountKey = key,
                    name = o.optString("name", ""),
                    phone = o.optString("phone", ""),
                    currency = o.optString("currency", account.currency),
                    active = o.optBoolean("active", true),
                    balanceMinor = o.optLong("balanceMinor", 0L),
                    accountCode = o.optString("accountCode", ""),
                    inviteCode = o.optString("inviteCode", ""),
                    collectionDueDate = o.optString("collectionDueDate").takeIf { it.isNotBlank() && it != "null" },
                    collectionNote = o.optString("collectionNote", ""),
                    notes = o.optString("notes", ""),
                    notifyChannel = o.optString("notifyChannel", "none"),
                    syncState = "synced"
                )
            }
        }

        snap.optJSONArray("prices")?.let { arr ->
            dao.clearPrices(key)
            val list = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                GroceryPriceEntity(
                    id = o.optString("id", "$key:${o.optString("groceryId")}:${o.optString("planName")}"),
                    accountKey = key,
                    groceryId = o.optString("groceryId", ""),
                    planName = o.optString("planName", ""),
                    system = o.optString("system", "usermanager"),
                    unitPriceMinor = o.optLong("unitPriceMinor", 0L),
                    giftThreshold = o.optInt("giftThreshold", 0),
                    giftQuantity = o.optInt("giftQuantity", 0)
                )
            }
            dao.insertPrices(list)
        }

        val syncedMovements = snap.optJSONArray("movements")?.let { arr ->
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                LedgerMovementEntity(
                    id = o.getString("id"),
                    accountKey = key,
                    groceryId = o.optString("groceryId").takeIf { it.isNotBlank() && it != "null" },
                    groceryName = o.optString("groceryName", ""),
                    custodyId = o.optString("custodyId").takeIf { it.isNotBlank() && it != "null" },
                    kind = o.optString("kind", "delivery"),
                    amountMinor = o.optLong("amountMinor", 0L),
                    balanceAfterMinor = o.optLong("balanceAfterMinor", 0L),
                    note = o.optString("note", ""),
                    occurredAt = o.optString("occurredAt", ""),
                    linesJson = o.optJSONArray("lines")?.toString() ?: "[]",
                    operationId = o.optString("operationId", o.getString("id")),
                    syncState = "synced"
                )
            }
        }

        dao.replaceSyncedShopsAndMovements(
            accountKey = key,
            shops = syncedShops,
            movements = syncedMovements
        )

        snap.optJSONArray("orders")?.let { arr ->
            dao.clearSyncedOrders(key)
            val list = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                GroceryOrderEntity(
                    id = o.getString("id"),
                    accountKey = key,
                    groceryId = o.optString("groceryId", ""),
                    groceryName = o.optString("groceryName", ""),
                    status = o.optString("status", "pending"),
                    totalMinor = o.optLong("totalMinor", 0L),
                    note = o.optString("note", ""),
                    rejectionReason = o.optString("rejectionReason", ""),
                    itemsJson = o.optJSONArray("items")?.toString() ?: "[]",
                    createdAt = o.optString("createdAt", ""),
                    updatedAt = o.optString("updatedAt", ""),
                    operationId = o.optString("operationId", o.getString("id")),
                    syncState = "synced"
                )
            }
            dao.upsertOrders(list)
        }

        snap.optJSONArray("remittances")?.let { arr ->
            dao.clearSyncedRemittances(key)
            val list = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                RemittanceEntity(
                    id = o.getString("id"),
                    accountKey = key,
                    custodyId = o.optString("custodyId").takeIf { it.isNotBlank() && it != "null" },
                    amountMinor = o.optLong("amountMinor", 0L),
                    provider = o.optString("provider", ""),
                    reference = o.optString("reference", ""),
                    note = o.optString("note", ""),
                    status = o.optString("status", "pending"),
                    rejectionReason = o.optString("rejectionReason", ""),
                    createdAt = o.optString("createdAt", ""),
                    operationId = o.optString("operationId", o.getString("id")),
                    syncState = "synced"
                )
            }
            dao.upsertRemittances(list)
        }

        snap.optJSONArray("expenses")?.let { arr ->
            dao.clearSyncedExpenses(key)
            val list = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                ExpenseEntity(
                    id = o.getString("id"),
                    accountKey = key,
                    bucket = o.optString("bucket", "owner"),
                    amountMinor = o.optLong("amountMinor", 0L),
                    note = o.optString("note", ""),
                    expenseDate = o.optString("expenseDate", ""),
                    status = o.optString("status", "synced"),
                    createdAt = o.optString("createdAt", ""),
                    operationId = o.optString("operationId", o.getString("id")),
                    syncState = "synced"
                )
            }
            dao.upsertExpenses(list)
        }

        snap.optJSONArray("incentives")?.let { arr ->
            dao.clearIncentives(key)
            val list = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                IncentiveEntity(
                    id = o.getString("id"),
                    accountKey = key,
                    targetKind = o.optString("targetKind", "distributor"),
                    targetName = o.optString("targetName", ""),
                    title = o.optString("title", ""),
                    planName = o.optString("planName", ""),
                    dateFrom = o.optString("dateFrom", ""),
                    dateTo = o.optString("dateTo", ""),
                    targetQuantity = o.optInt("targetQuantity", 0),
                    achievedQuantity = o.optInt("achievedQuantity", 0),
                    rewardMinor = o.optLong("rewardMinor", 0L),
                    status = o.optString("status", "active"),
                    paidAt = o.optString("paidAt").takeIf { it.isNotBlank() && it != "null" },
                    note = o.optString("note", "")
                )
            }
            dao.insertIncentives(list)
        }
    }

    private suspend fun applyGrocerySnapshot(account: SavedAccountEntity, snap: JSONObject) {
        val key = account.accountKey
        val g = snap.optJSONObject("grocery")
        if (g != null) {
            dao.clearSyncedShops(key)
            dao.upsertShop(
                GroceryShopEntity(
                    id = g.optString("id", account.accountId),
                    accountKey = key,
                    name = g.optString("name", account.displayName),
                    phone = g.optString("phone", ""),
                    currency = g.optString("currency", account.currency),
                    active = g.optBoolean("active", true),
                    balanceMinor = g.optLong("balanceMinor", 0L),
                    accountCode = g.optString("accountCode", account.accountCode),
                    notes = g.optString("supplierName", "مالك الشبكة"),
                    syncState = "synced"
                )
            )
        }

        snap.optJSONArray("catalogue")?.let { arr ->
            dao.clearPrices(key)
            val list = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                GroceryPriceEntity(
                    id = o.optString("id", "$key:cat:${o.optString("planName")}"),
                    accountKey = key,
                    groceryId = "",
                    planName = o.optString("planName", ""),
                    system = o.optString("system", "usermanager"),
                    unitPriceMinor = o.optLong("unitPriceMinor", 0L),
                    giftThreshold = o.optInt("giftThreshold", 0),
                    giftQuantity = o.optInt("giftQuantity", 0)
                )
            }
            dao.insertPrices(list)
        }

        snap.optJSONArray("movements")?.let { arr ->
            dao.clearSyncedMovements(key)
            val list = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                LedgerMovementEntity(
                    id = o.getString("id"),
                    accountKey = key,
                    groceryId = account.accountId,
                    groceryName = account.displayName,
                    kind = o.optString("kind", "delivery"),
                    amountMinor = o.optLong("amountMinor", 0L),
                    balanceAfterMinor = o.optLong("balanceAfterMinor", 0L),
                    note = o.optString("note", ""),
                    occurredAt = o.optString("occurredAt", ""),
                    linesJson = o.optJSONArray("lines")?.toString() ?: "[]",
                    operationId = o.optString("operationId", o.getString("id")),
                    syncState = "synced"
                )
            }
            dao.upsertMovements(list)
        }

        snap.optJSONArray("orders")?.let { arr ->
            dao.clearSyncedOrders(key)
            val list = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                GroceryOrderEntity(
                    id = o.getString("id"),
                    accountKey = key,
                    groceryId = account.accountId,
                    groceryName = account.displayName,
                    status = o.optString("status", "pending"),
                    totalMinor = o.optLong("totalMinor", 0L),
                    note = o.optString("note", ""),
                    rejectionReason = o.optString("rejectionReason", ""),
                    itemsJson = o.optJSONArray("items")?.toString() ?: "[]",
                    createdAt = o.optString("createdAt", ""),
                    updatedAt = o.optString("updatedAt", ""),
                    operationId = o.optString("operationId", o.getString("id")),
                    syncState = "synced"
                )
            }
            dao.upsertOrders(list)
        }

        snap.optJSONArray("vouchers")?.let { arr ->
            dao.clearSyncedAvailableVouchers(key)
            val list = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                VoucherItemEntity(
                    id = o.getString("id"),
                    accountKey = key,
                    system = o.optString("system", "usermanager"),
                    planName = o.optString("planName", ""),
                    username = o.getString("username"),
                    password = o.optString("password", ""),
                    serialNumber = o.optString("serialNumber", ""),
                    status = o.optString("status", "available"),
                    priceMinor = o.optLong("priceMinor", 0L),
                    updatedAt = System.currentTimeMillis()
                )
            }
            dao.upsertVouchers(list)
        }

        snap.optJSONArray("incentives")?.let { arr ->
            dao.clearIncentives(key)
            val list = List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                IncentiveEntity(
                    id = o.getString("id"),
                    accountKey = key,
                    targetKind = "grocery",
                    targetName = account.displayName,
                    title = o.optString("title", ""),
                    planName = o.optString("planName", ""),
                    dateFrom = o.optString("dateFrom", ""),
                    dateTo = o.optString("dateTo", ""),
                    targetQuantity = o.optInt("targetQuantity", 0),
                    achievedQuantity = o.optInt("achievedQuantity", 0),
                    rewardMinor = o.optLong("rewardMinor", 0L),
                    status = o.optString("status", "active"),
                    paidAt = o.optString("paidAt").takeIf { it.isNotBlank() && it != "null" },
                    note = o.optString("note", "")
                )
            }
            dao.insertIncentives(list)
        }
    }

    // --- Distributor Offline-First Actions ---

    suspend fun createOrUpdateShop(
        accountKey: String,
        name: String,
        phone: String,
        notes: String,
        currency: String,
        notifyChannel: String = "none"
    ) = withContext(Dispatchers.IO) {
        val cleanChannel = if (notifyChannel == "sms" || notifyChannel == "whatsapp") notifyChannel else "none"
        val opId = UUID.randomUUID().toString()
        val id = UUID.randomUUID().toString()
        val shop = GroceryShopEntity(
            id = id,
            accountKey = accountKey,
            name = name.trim(),
            phone = phone.trim(),
            currency = currency,
            active = true,
            balanceMinor = 0L,
            notes = notes.trim(),
            notifyChannel = cleanChannel,
            syncState = "pending"
        )
        dao.upsertShop(shop)
        dao.enqueueOutbox(
            OutboxOpEntity(
                operationId = opId,
                accountKey = accountKey,
                action = "shop.create",
                payloadJson = JSONObject()
                    .put("shopId", id)
                    .put("name", shop.name)
                    .put("phone", shop.phone)
                    .put("notes", shop.notes)
                    .put("currency", shop.currency)
                    .put("notifyChannel", cleanChannel)
                    .toString(),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun updateShop(
        accountKey: String,
        shop: GroceryShopEntity,
        name: String,
        phone: String,
        notes: String,
        notifyChannel: String
    ) = withContext(Dispatchers.IO) {
        val cleanChannel = if (notifyChannel == "sms" || notifyChannel == "whatsapp") notifyChannel else "none"
        val updated = shop.copy(
            name = name.trim(),
            phone = phone.trim(),
            notes = notes.trim(),
            notifyChannel = cleanChannel,
            syncState = "pending"
        )
        val opId = UUID.randomUUID().toString()
        dao.upsertShop(updated)
        dao.enqueueOutbox(
            OutboxOpEntity(
                operationId = opId,
                accountKey = accountKey,
                action = "shop.update",
                payloadJson = JSONObject()
                    .put("shopId", updated.id)
                    .put("name", updated.name)
                    .put("phone", updated.phone)
                    .put("notes", updated.notes)
                    .put("notifyChannel", cleanChannel)
                    .toString(),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun updateCollectionReminder(
        accountKey: String,
        shop: GroceryShopEntity,
        dueDate: String?,
        note: String
    ) = withContext(Dispatchers.IO) {
        dao.upsertShop(shop.copy(collectionDueDate = dueDate, collectionNote = note.trim()))
    }

    suspend fun recordShopDelivery(
        accountKey: String,
        shop: GroceryShopEntity,
        lines: List<InvoiceLine>,
        note: String
    ): LedgerMovementEntity = withContext(Dispatchers.IO) {
        val latestShop = dao.getShop(accountKey, shop.id) ?: shop
        val opId = UUID.randomUUID().toString()
        val totalMinor = lines.sumOf { it.totalMinor }
        val newBalance = latestShop.balanceMinor + totalMinor
        val nowIso = Instant.now().toString()

        val allocatedVoucherIds = mutableListOf<String>()
        val enrichedLines = lines.map { line ->
            val totalNeeded = line.quantity + line.giftQuantity
            val taken = dao.takeAvailableVouchers(accountKey, line.planName, totalNeeded)
            allocatedVoucherIds.addAll(taken.map { it.id })
            line.copy(
                serialStart = taken.firstOrNull()?.serialNumber.orEmpty().ifBlank { line.serialStart },
                serialEnd = taken.lastOrNull()?.serialNumber.orEmpty().ifBlank { line.serialEnd }
            )
        }

        val movement = LedgerMovementEntity(
            id = opId,
            accountKey = accountKey,
            groceryId = latestShop.id,
            groceryName = latestShop.name,
            kind = "delivery",
            amountMinor = totalMinor,
            balanceAfterMinor = newBalance,
            note = note.trim(),
            occurredAt = nowIso,
            linesJson = InvoiceLine.listToJson(enrichedLines),
            operationId = opId,
            syncState = "pending"
        )
        val payload = JSONObject()
            .put("shopId", latestShop.id)
            .put("amountMinor", totalMinor)
            .put("note", note.trim())
            .put("occurredAt", nowIso)
            .put("lines", JSONArray(InvoiceLine.listToJson(enrichedLines)))
            .put("voucherIds", JSONArray(allocatedVoucherIds))

        dao.recordOfflineShopMovement(
            shop = latestShop.copy(balanceMinor = newBalance, syncState = "pending"),
            movement = movement,
            deliveredVoucherIds = allocatedVoucherIds,
            outboxOp = OutboxOpEntity(
                operationId = opId,
                accountKey = accountKey,
                action = "shop.delivery",
                payloadJson = payload.toString(),
                createdAt = System.currentTimeMillis()
            )
        )
        movement
    }

    suspend fun recordShopMovement(
        accountKey: String,
        shop: GroceryShopEntity,
        kind: String, // "credit" (collection/له), "payment" (عليه), "opening", "adjustment", "settlement", "return"
        amountMinor: Long,
        note: String
    ): LedgerMovementEntity = withContext(Dispatchers.IO) {
        val latestShop = dao.getShop(accountKey, shop.id) ?: shop
        val opId = UUID.randomUUID().toString()
        val delta = when (kind) {
            "credit", "return" -> -amountMinor
            "settlement" -> -latestShop.balanceMinor
            else -> amountMinor
        }
        val effectiveAmount = if (kind == "settlement") kotlin.math.abs(latestShop.balanceMinor) else amountMinor
        val newBalance = latestShop.balanceMinor + delta
        val nowIso = Instant.now().toString()
        val movement = LedgerMovementEntity(
            id = opId,
            accountKey = accountKey,
            groceryId = latestShop.id,
            groceryName = latestShop.name,
            kind = kind,
            amountMinor = effectiveAmount,
            balanceAfterMinor = newBalance,
            note = note.trim(),
            occurredAt = nowIso,
            operationId = opId,
            syncState = "pending"
        )
        dao.recordOfflineShopMovement(
            shop = latestShop.copy(balanceMinor = newBalance, syncState = "pending"),
            movement = movement,
            deliveredVoucherIds = emptyList(),
            outboxOp = OutboxOpEntity(
                operationId = opId,
                accountKey = accountKey,
                action = "shop.movement",
                payloadJson = JSONObject()
                    .put("shopId", latestShop.id)
                    .put("kind", kind)
                    .put("amountMinor", effectiveAmount)
                    .put("deltaMinor", delta)
                    .put("note", note.trim())
                    .put("occurredAt", nowIso)
                    .toString(),
                createdAt = System.currentTimeMillis()
            )
        )
        movement
    }

    suspend fun deleteShopMovement(
        accountKey: String,
        movement: LedgerMovementEntity
    ) = withContext(Dispatchers.IO) {
        val shopId = movement.groceryId ?: return@withContext
        val opId = UUID.randomUUID().toString()
        val payload = JSONObject()
            .put("shopId", shopId)
            .put("movementId", movement.id)
            .put("targetOperationId", movement.operationId)
        dao.deleteOfflineShopMovement(
            accountKey = accountKey,
            shopId = shopId,
            movementId = movement.id,
            operationId = movement.operationId,
            outboxOp = OutboxOpEntity(
                operationId = opId,
                accountKey = accountKey,
                action = "shop.movement.delete",
                payloadJson = payload.toString(),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun decideGroceryOrder(
        accountKey: String,
        order: GroceryOrderEntity,
        newStatus: String,
        rejectionReason: String = ""
    ) = withContext(Dispatchers.IO) {
        val opId = UUID.randomUUID().toString()
        val updated = order.copy(
            status = newStatus,
            rejectionReason = rejectionReason.trim(),
            updatedAt = Instant.now().toString(),
            syncState = "pending"
        )
        dao.upsertOrder(updated)
        dao.enqueueOutbox(
            OutboxOpEntity(
                operationId = opId,
                accountKey = accountKey,
                action = "order.decide",
                payloadJson = JSONObject()
                    .put("orderId", order.id)
                    .put("status", newStatus)
                    .put("rejectionReason", rejectionReason.trim())
                    .toString(),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun requestRemittance(
        accountKey: String,
        amountMinor: Long,
        provider: String,
        reference: String,
        note: String,
        custodyId: String? = null
    ) = withContext(Dispatchers.IO) {
        val opId = UUID.randomUUID().toString()
        val nowIso = Instant.now().toString()
        val item = RemittanceEntity(
            id = opId,
            accountKey = accountKey,
            custodyId = custodyId,
            amountMinor = amountMinor,
            provider = provider.trim(),
            reference = MoneyFormat.normalizeAsciiDigits(reference).trim(),
            note = note.trim(),
            status = "pending",
            createdAt = nowIso,
            operationId = opId,
            syncState = "pending"
        )
        dao.upsertRemittance(item)
        dao.enqueueOutbox(
            OutboxOpEntity(
                operationId = opId,
                accountKey = accountKey,
                action = "remittance.request",
                payloadJson = JSONObject()
                    .put("amountMinor", amountMinor)
                    .put("provider", item.provider)
                    .put("reference", item.reference)
                    .put("note", item.note)
                    .put("custodyId", custodyId ?: "")
                    .put("occurredAt", nowIso)
                    .toString(),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun saveExpense(
        accountKey: String,
        bucket: String,
        amountMinor: Long,
        note: String,
        expenseDate: String,
        existing: ExpenseEntity? = null
    ) = withContext(Dispatchers.IO) {
        val opId = existing?.operationId ?: UUID.randomUUID().toString()
        val id = existing?.id ?: opId
        val nowIso = Instant.now().toString()
        val status = if (bucket == "owner") "pending" else "local"
        val expense = ExpenseEntity(
            id = id,
            accountKey = accountKey,
            bucket = bucket,
            amountMinor = amountMinor,
            note = note.trim(),
            expenseDate = expenseDate.ifBlank {
                LocalDate.now(ZoneId.systemDefault()).format(DateTimeFormatter.ISO_LOCAL_DATE)
            },
            status = status,
            createdAt = existing?.createdAt ?: nowIso,
            operationId = opId,
            syncState = if (bucket == "owner") "pending" else "synced"
        )
        dao.upsertExpense(expense)
        if (bucket == "owner") {
            dao.enqueueOutbox(
                OutboxOpEntity(
                    operationId = opId,
                    accountKey = accountKey,
                    action = "expense.upsert",
                    payloadJson = JSONObject()
                        .put("expenseId", id)
                        .put("bucket", bucket)
                        .put("amountMinor", amountMinor)
                        .put("note", expense.note)
                        .put("expenseDate", expense.expenseDate)
                        .toString(),
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun submitPersonalExpenseToOwner(accountKey: String, expense: ExpenseEntity) =
        saveExpense(accountKey, "owner", expense.amountMinor, expense.note, expense.expenseDate, expense)

    suspend fun deleteLocalExpense(expense: ExpenseEntity) = withContext(Dispatchers.IO) {
        dao.deleteExpense(expense.id)
    }

    suspend fun dispenseUrgentVoucher(accountKey: String, voucher: VoucherItemEntity) =
        withContext(Dispatchers.IO) {
            dao.updateVoucherStatus(listOf(voucher.id), "sold", null, System.currentTimeMillis())
            val opId = UUID.randomUUID().toString()
            dao.enqueueOutbox(
                OutboxOpEntity(
                    operationId = opId,
                    accountKey = accountKey,
                    action = "voucher.urgent_sold",
                    payloadJson = JSONObject()
                        .put("voucherIds", JSONArray().put(voucher.id))
                        .toString(),
                    createdAt = System.currentTimeMillis()
                )
            )
        }

    // --- Grocery POS Portal Actions ---

    suspend fun submitGroceryOrder(
        accountKey: String,
        groceryId: String,
        groceryName: String,
        items: List<InvoiceLine>,
        note: String
    ): GroceryOrderEntity = withContext(Dispatchers.IO) {
        val opId = UUID.randomUUID().toString()
        val nowIso = Instant.now().toString()
        val totalMinor = items.sumOf { it.totalMinor }
        val arr = JSONArray()
        items.forEach { line ->
            arr.put(
                JSONObject()
                    .put("planName", line.planName)
                    .put("system", line.system)
                    .put("quantity", line.quantity)
                    .put("unitPriceMinor", line.unitPriceMinor)
                    .put("totalMinor", line.totalMinor)
            )
        }
        val order = GroceryOrderEntity(
            id = opId,
            accountKey = accountKey,
            groceryId = groceryId,
            groceryName = groceryName,
            status = "pending",
            totalMinor = totalMinor,
            note = note.trim(),
            itemsJson = arr.toString(),
            createdAt = nowIso,
            updatedAt = nowIso,
            operationId = opId,
            syncState = "pending"
        )
        dao.upsertOrder(order)
        dao.enqueueOutbox(
            OutboxOpEntity(
                operationId = opId,
                accountKey = accountKey,
                action = "grocery.order",
                payloadJson = JSONObject()
                    .put("items", arr)
                    .put("note", note.trim())
                    .toString(),
                createdAt = System.currentTimeMillis()
            )
        )
        order
    }

    suspend fun sellGroceryVoucher(accountKey: String, voucher: VoucherItemEntity) =
        withContext(Dispatchers.IO) {
            dao.updateVoucherStatus(listOf(voucher.id), "sold", null, System.currentTimeMillis())
            val opId = UUID.randomUUID().toString()
            dao.enqueueOutbox(
                OutboxOpEntity(
                    operationId = opId,
                    accountKey = accountKey,
                    action = "grocery.sale",
                    payloadJson = JSONObject()
                        .put("voucherIds", JSONArray().put(voucher.id))
                        .toString(),
                    createdAt = System.currentTimeMillis()
                )
            )
        }

    // --- Hybrid RouterOS Direct Integration ---

    suspend fun saveRouterProfile(
        name: String,
        host: String,
        port: Int,
        username: String,
        password: String,
        useTls: Boolean,
        preferredSystem: String,
        isDefault: Boolean = true
    ): RouterProfileEntity = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        if (isDefault) dao.clearDefaultRouterProfile()
        secureStore.putSecret(routerPassKey(id), password)
        val profile = RouterProfileEntity(
            id = id,
            name = name.trim().ifBlank { host.trim() },
            host = host.trim(),
            port = port,
            username = username.trim(),
            useTls = useTls,
            preferredSystem = preferredSystem,
            isDefault = isDefault
        )
        dao.upsertRouterProfile(profile)
        profile
    }

    suspend fun deleteRouterProfile(id: String) = withContext(Dispatchers.IO) {
        secureStore.removeSecret(routerPassKey(id))
        dao.deleteRouterProfile(id)
    }

    suspend fun testRouterConnection(
        host: String,
        port: Int,
        username: String,
        password: String,
        useTls: Boolean
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val client = RouterOsClient(host, port, username, password, useTls)
            try {
                client.connect()
                client.fetchIdentityAndVersion()
            } finally {
                client.close()
            }
        }
    }

    suspend fun inspectCardHybrid(query: String): Result<CardInspectionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanQuery = MoneyFormat.normalizeAsciiDigits(query).trim()
            if (cleanQuery.isEmpty()) error("أدخل اسم المستخدم أو الرقم التسلسلي")

            // 1. Try direct MikroTik RouterOS API if a local router profile is configured
            val router = dao.getDefaultRouterProfile()
            if (router != null) {
                val pass = secureStore.getSecret(routerPassKey(router.id)).orEmpty()
                val direct = runCatching {
                    val client = RouterOsClient(router.host, router.port, router.username, pass, router.useTls)
                    try {
                        client.connect()
                        client.inspectCard(cleanQuery, router.preferredSystem)
                    } finally {
                        client.close()
                    }
                }.getOrNull()
                if (direct != null) return@runCatching direct
            }

            // 2. Fallback to SABA Cloud card inspection if authenticated
            val active = dao.getActiveAccount()
            if (active != null && active.role == PortalRole.DISTRIBUTOR.wire) {
                val token = secureStore.getSecret(tokenKey(active.accountKey))
                if (!token.isNullOrBlank()) {
                    val cloud = runCatching {
                        api.distributorCardInspect(active.endpoint, secureStore.installationId, token, cleanQuery)
                    }.getOrNull()
                    if (cloud != null && cloud.optBoolean("found", false)) {
                        return@runCatching CardInspectionResult(
                            username = cloud.optString("username", cleanQuery),
                            serial = cloud.optString("serial", ""),
                            system = cloud.optString("system", "usermanager"),
                            statusLabel = cloud.optString("statusLabel", "متاح"),
                            isActive = cloud.optBoolean("isActive", true),
                            isExpired = cloud.optBoolean("isExpired", false),
                            isOnline = cloud.optBoolean("isOnline", false),
                            profile = cloud.optString("profile", ""),
                            bytesIn = cloud.optLong("bytesIn", 0L),
                            bytesOut = cloud.optLong("bytesOut", 0L),
                            limitBytes = cloud.optLong("limitBytes", 0L),
                            uptimeUsed = cloud.optString("uptimeUsed", ""),
                            uptimeLimit = cloud.optString("uptimeLimit", ""),
                            firstUsed = cloud.optString("firstUsed", ""),
                            expiresAt = cloud.optString("expiresAt", ""),
                            sourceLabel = "سحابة SABA"
                        )
                    }
                }
            }

            // 3. Fallback to local cached voucher inventory
            if (active != null) {
                val local = dao.findLocalVoucher(active.accountKey, cleanQuery)
                if (local != null) {
                    return@runCatching CardInspectionResult(
                        username = local.username,
                        serial = local.serialNumber,
                        system = local.system,
                        statusLabel = when (local.status) {
                            "available" -> "متاح في المخزون المحلي"
                            "delivered" -> "تم تسليمه لبقالة"
                            "sold" -> "مباع"
                            else -> local.status
                        },
                        isActive = local.status == "available",
                        isExpired = false,
                        isOnline = false,
                        profile = local.planName,
                        sourceLabel = "التخزين المحلي (أوفلاين)"
                    )
                }
            }

            error("لم يتم العثور على الكرت في الراوتر أو SABA أو المخزون المحلي")
        }
    }
}
