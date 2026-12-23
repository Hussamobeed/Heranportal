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
}
