package com.saba.portal

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.saba.portal.data.local.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PortalDatabaseTest {

    private lateinit var db: PortalDatabase
    private lateinit var dao: PortalDao

    @Before
    fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, PortalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.portalDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun appNameIsSingleLanguageArabic() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("بوابة هران", ctx.getString(R.string.app_name))
    }

    @Test
    fun offlineDeliveryUpdatesBalanceMarksVouchersAndEnqueuesOutboxAtomically() = runTest {
        val accKey = "distributor:d1"
        val shop = GroceryShopEntity(
            id = "s1",
            accountKey = accKey,
            name = "بقالة النور",
            balanceMinor = 10_000L
        )
        dao.upsertShop(shop)
        dao.upsertVouchers(
            listOf(
                VoucherItemEntity(id = "v1", accountKey = accKey, planName = "100", username = "u1", status = "available"),
                VoucherItemEntity(id = "v2", accountKey = accKey, planName = "100", username = "u2", status = "available")
            )
        )

        val taken = dao.takeAvailableVouchers(accKey, "100", 1)
        assertEquals(1, taken.size)

        val movement = LedgerMovementEntity(
            id = "m1",
            accountKey = accKey,
            groceryId = "s1",
            groceryName = "بقالة النور",
            kind = "delivery",
            amountMinor = 10_000L,
            balanceAfterMinor = 20_000L,
            occurredAt = "2026-12-24T04:00:00Z",
            operationId = "op1",
            syncState = "pending"
        )
        val op = OutboxOpEntity(
            operationId = "op1",
            accountKey = accKey,
            action = "shop.delivery",
            payloadJson = "{}",
            createdAt = 100L
        )

        dao.recordOfflineShopMovement(
            shop = shop.copy(balanceMinor = 20_000L, syncState = "pending"),
            movement = movement,
            deliveredVoucherIds = taken.map { it.id },
            outboxOp = op
        )

        val updatedShop = dao.getShop(accKey, "s1")!!
        assertEquals(20_000L, updatedShop.balanceMinor)
        assertEquals(1, dao.getOutbox(accKey).size)
        val remainingAvailable = dao.observeVouchers(accKey).first().count { it.status == "available" }
        assertEquals(1, remainingAvailable)
    }

    @Test
    fun shopPersistsNotifyChannelAndIsObservableById() = runTest {
        val accKey = "distributor:d1"
        val shop = GroceryShopEntity(
            id = "s-notify",
            accountKey = accKey,
            name = "بقالة الهدى",
            phone = "771234567",
            notifyChannel = "whatsapp"
        )
        dao.upsertShop(shop)
        val loaded = dao.observeShop(accKey, "s-notify").first()
        assertNotNull(loaded)
        assertEquals("whatsapp", loaded!!.notifyChannel)
        assertEquals("771234567", loaded.phone)

        dao.upsertShop(loaded.copy(notifyChannel = "sms"))
        assertEquals("sms", dao.getShop(accKey, "s-notify")!!.notifyChannel)
    }

    @Test
    fun snapshotReplacesPendingMovementWithSameOperationIdAndSeparatesShops() = runTest {
        val accKey = "distributor:d1"
        val shopA = GroceryShopEntity(id = "shop-a", accountKey = accKey, name = "الل", phone = "771234885", balanceMinor = 800_000L, syncState = "pending")
        val shopB = GroceryShopEntity(id = "shop-b", accountKey = accKey, name = "فففف", phone = "771234885", balanceMinor = 58_800L, syncState = "pending")
        dao.upsertShops(listOf(shopA, shopB))

        // Local pending rows created with id = opId
        dao.upsertMovements(
            listOf(
                LedgerMovementEntity(
                    id = "op-a-1",
                    accountKey = accKey,
                    groceryId = "shop-a",
                    groceryName = "الل",
                    kind = "payment",
                    amountMinor = 800_000L,
                    balanceAfterMinor = 800_000L,
                    note = "تىا",
                    occurredAt = "2026-12-24T21:26:16Z",
                    operationId = "op-a-1",
                    syncState = "pending"
                ),
                LedgerMovementEntity(
                    id = "op-b-1",
                    accountKey = accKey,
                    groceryId = "shop-b",
                    groceryName = "فففف",
                    kind = "payment",
                    amountMinor = 58_800L,
                    balanceAfterMinor = 58_800L,
                    note = "اااا",
                    occurredAt = "2026-12-24T21:26:05Z",
                    operationId = "op-b-1",
                    syncState = "pending"
                )
            )
        )

        // Server snapshot returns DIFFERENT primary keys (legacy Postgres gen_random_uuid) with SAME operationId
        dao.replaceSyncedShopsAndMovements(
            accountKey = accKey,
            shops = listOf(shopA.copy(syncState = "synced"), shopB.copy(syncState = "synced")),
            movements = listOf(
                LedgerMovementEntity(
                    id = "server-uuid-a",
                    accountKey = accKey,
                    groceryId = "shop-a",
                    groceryName = "الل",
                    kind = "payment",
                    amountMinor = 800_000L,
                    balanceAfterMinor = 800_000L,
                    note = "تىا",
                    occurredAt = "2026-12-24T21:26:16Z",
                    operationId = "op-a-1",
                    syncState = "synced"
                ),
                LedgerMovementEntity(
                    id = "server-uuid-b",
                    accountKey = accKey,
                    groceryId = "shop-b",
                    groceryName = "فففف",
                    kind = "payment",
                    amountMinor = 58_800L,
                    balanceAfterMinor = 58_800L,
                    note = "اااا",
                    occurredAt = "2026-12-24T21:26:05Z",
                    operationId = "op-b-1",
                    syncState = "synced"
                )
            )
        )

        val movesA = dao.observeShopMovements(accKey, "shop-a").first()
        val movesB = dao.observeShopMovements(accKey, "shop-b").first()
        assertEquals(1, movesA.size)
        assertEquals("server-uuid-a", movesA[0].id)
        assertEquals(800_000L, movesA[0].amountMinor)
        assertEquals("synced", movesA[0].syncState)

        assertEquals(1, movesB.size)
        assertEquals("server-uuid-b", movesB[0].id)
        assertEquals(58_800L, movesB[0].amountMinor)
        assertEquals("synced", movesB[0].syncState)
    }

    @Test
    fun deleteOfflineShopMovementRecalculatesBalanceAndKeepsOtherShopsUntouched() = runTest {
        val accKey = "distributor:d1"
        val shopA = GroceryShopEntity(id = "shop-a", accountKey = accKey, name = "بقالة أ", balanceMinor = 700_000L, syncState = "synced")
        val shopB = GroceryShopEntity(id = "shop-b", accountKey = accKey, name = "بقالة ب", balanceMinor = 150_000L, syncState = "synced")
        dao.upsertShops(listOf(shopA, shopB))

        dao.upsertMovements(
            listOf(
                LedgerMovementEntity(
                    id = "m-a1",
                    accountKey = accKey,
                    groceryId = "shop-a",
                    groceryName = "بقالة أ",
                    kind = "payment",
                    amountMinor = 500_000L,
                    balanceAfterMinor = 500_000L,
                    occurredAt = "2026-12-24T10:00:00Z",
                    operationId = "op-a1",
                    syncState = "synced"
                ),
                LedgerMovementEntity(
                    id = "m-a2",
                    accountKey = accKey,
                    groceryId = "shop-a",
                    groceryName = "بقالة أ",
                    kind = "payment",
                    amountMinor = 300_000L,
                    balanceAfterMinor = 800_000L,
                    occurredAt = "2026-12-24T11:00:00Z",
                    operationId = "op-a2",
                    syncState = "synced"
                ),
                LedgerMovementEntity(
                    id = "m-a3",
                    accountKey = accKey,
                    groceryId = "shop-a",
                    groceryName = "بقالة أ",
                    kind = "credit",
                    amountMinor = 100_000L,
                    balanceAfterMinor = 700_000L,
                    occurredAt = "2026-12-24T12:00:00Z",
                    operationId = "op-a3",
                    syncState = "synced"
                ),
                LedgerMovementEntity(
                    id = "m-b1",
                    accountKey = accKey,
                    groceryId = "shop-b",
                    groceryName = "بقالة ب",
                    kind = "payment",
                    amountMinor = 150_000L,
                    balanceAfterMinor = 150_000L,
                    occurredAt = "2026-12-24T12:30:00Z",
                    operationId = "op-b1",
                    syncState = "synced"
                )
            )
        )

        dao.deleteOfflineShopMovement(
            accountKey = accKey,
            shopId = "shop-a",
            movementId = "stale-or-server-id",
            operationId = "op-a2",
            outboxOp = OutboxOpEntity(
                operationId = "op-del-a2",
                accountKey = accKey,
                action = "shop.movement.delete",
                payloadJson = """{"shopId":"shop-a","movementId":"m-a2","targetOperationId":"op-a2"}""",
                createdAt = 999L
            )
        )

        val movesAAsc = dao.getShopMovementsAsc(accKey, "shop-a")
        assertEquals(2, movesAAsc.size)
        assertEquals("op-a1", movesAAsc[0].operationId)
        assertEquals(500_000L, movesAAsc[0].balanceAfterMinor)
        assertEquals("op-a3", movesAAsc[1].operationId)
        assertEquals(400_000L, movesAAsc[1].balanceAfterMinor)

        val updatedA = dao.getShop(accKey, "shop-a")!!
        assertEquals(400_000L, updatedA.balanceMinor)
        assertEquals("pending", updatedA.syncState)

        val untouchedB = dao.getShop(accKey, "shop-b")!!
        assertEquals(150_000L, untouchedB.balanceMinor)
        assertEquals("synced", untouchedB.syncState)
        assertEquals(1, dao.getShopMovementsAsc(accKey, "shop-b").size)

        val outbox = dao.getOutbox(accKey)
        assertEquals(1, outbox.size)
        assertEquals("shop.movement.delete", outbox[0].action)
    }
}
