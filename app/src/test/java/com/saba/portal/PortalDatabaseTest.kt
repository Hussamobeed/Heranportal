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
}
