package com.saba.portal

import android.content.Intent
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.saba.portal.data.local.GroceryShopEntity
import com.saba.portal.data.local.SavedAccountEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = SabaPortalApp::class)
class MainActivityStartupTest {

    @Before
    fun resetState() {
        val app = ApplicationProvider.getApplicationContext<SabaPortalApp>()
        runBlocking {
            app.database.portalDao().deactivateAllAccounts()
        }
    }

    @After
    fun cleanupState() {
        val app = ApplicationProvider.getApplicationContext<SabaPortalApp>()
        runBlocking {
            app.database.portalDao().deactivateAllAccounts()
        }
    }

    @Test
    fun mainActivityInflatesDistributorAccountingEntryWithoutApiField() {
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        val activity = controller.setup().visible().get()
        assertNotNull(activity)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val toolbar = activity.findViewById<MaterialToolbar>(R.id.mainToolbar)
        assertEquals("بوابة هران", toolbar.title.toString())

        assertNotNull(activity.findViewById<View>(R.id.etDistCode))
        assertNotNull(activity.findViewById<View>(R.id.etDistPassword))
        assertNotNull(activity.findViewById<View>(R.id.btnDistLogin))

        val decor = activity.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, 1080, 2400)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(decor.measuredWidth > 0)
    }

    @Test
    fun shopDetailActivityInflatesAndMeasuresWithoutCrashing() {
        val intent = Intent().putExtra(ShopDetailActivity.EXTRA_SHOP_ID, "shop-test-1")
        val controller = Robolectric.buildActivity(ShopDetailActivity::class.java, intent)
        val activity = controller.setup().visible().get()
        assertNotNull(activity)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertNotNull(activity.findViewById<View>(R.id.fabAddMovement))
        val decor = activity.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, 1080, 2400)
        assertTrue(decor.measuredWidth > 0)
    }

    @Test
    fun loggedInMainActivityShowsThreeButtonHomeAndDetailedMovementsTab() {
        val app = ApplicationProvider.getApplicationContext<SabaPortalApp>()
        val dao = app.database.portalDao()
        runBlocking {
            dao.deactivateAllAccounts()
            dao.upsertAccount(
                SavedAccountEntity(
                    accountKey = "distributor:d1",
                    role = "distributor",
                    endpoint = "https://jvexyrhpqofmqqisigpr.supabase.co/functions/v1/api",
                    accountId = "d1",
                    accountCode = "DIST-100001",
                    displayName = "أحمد الموزع",
                    networkName = "شبكة هران",
                    currency = "ر.ي",
                    isActive = true
                )
            )
            dao.upsertShop(
                GroceryShopEntity(
                    id = "s1",
                    accountKey = "distributor:d1",
                    name = "بقالة النور",
                    phone = "771234567",
                    balanceMinor = 50000L,
                    notifyChannel = "whatsapp"
                )
            )
        }

        val controller = Robolectric.buildActivity(MainActivity::class.java)
        val activity = controller.setup().visible().get()
        val deadline = System.currentTimeMillis() + 3000L
        while (activity.findViewById<View>(R.id.viewDistHome).visibility != View.VISIBLE &&
            System.currentTimeMillis() < deadline
        ) {
            Thread.sleep(25)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }

        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.viewDistHome).visibility)
        assertNotNull(activity.findViewById<View>(R.id.tvDistNetBalance))
        assertNotNull(activity.findViewById<View>(R.id.tvTotalReceivable))
        assertNotNull(activity.findViewById<View>(R.id.tvTotalPayable))
        assertNotNull(activity.findViewById<View>(R.id.btnQuickDebit))
        assertNotNull(activity.findViewById<View>(R.id.btnQuickCredit))
        assertNotNull(activity.findViewById<View>(R.id.btnQuickReturn))

        val bottomNav = activity.findViewById<BottomNavigationView>(R.id.bottomNav)
        bottomNav.selectedItemId = R.id.nav_dist_shops
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.viewDistShops).visibility)

        bottomNav.selectedItemId = R.id.nav_dist_movements
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.viewMovements).visibility)

        bottomNav.selectedItemId = R.id.nav_dist_settings
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.viewSettings).visibility)
    }

    @Test
    fun accountingEntryAndConfirmDialogsInflateCleanly() {
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        val activity = controller.setup().visible().get()
        val entryView = activity.layoutInflater.inflate(R.layout.dialog_accounting_entry, null)
        val picker = entryView.findViewById<com.google.android.material.textfield.MaterialAutoCompleteTextView>(R.id.actvShopPicker)
        assertNotNull(picker)
        assertEquals("", picker.text.toString())

        val confirmView = activity.layoutInflater.inflate(R.layout.dialog_confirm_movement, null)
        assertNotNull(confirmView.findViewById<View>(R.id.confirmHeaderBanner))
        assertNotNull(confirmView.findViewById<View>(R.id.tvConfirmBalanceChange))
    }

    @Test
    fun shopDetailActivityIsolatesEachShopAndItsTotals() {
        val app = ApplicationProvider.getApplicationContext<SabaPortalApp>()
        val dao = app.database.portalDao()
        runBlocking {
            dao.deactivateAllAccounts()
            dao.upsertAccount(
                SavedAccountEntity(
                    accountKey = "distributor:d1",
                    role = "distributor",
                    endpoint = "https://jvexyrhpqofmqqisigpr.supabase.co/functions/v1/api",
                    accountId = "d1",
                    accountCode = "DIST-100001",
                    displayName = "أحمد الموزع",
                    networkName = "شبكة هران",
                    currency = "ر.ي",
                    isActive = true
                )
            )
            dao.upsertShops(
                listOf(
                    GroceryShopEntity(id = "shop-a", accountKey = "distributor:d1", name = "الل", phone = "771234885", balanceMinor = 800_000L),
                    GroceryShopEntity(id = "shop-b", accountKey = "distributor:d1", name = "فففف", phone = "771234885", balanceMinor = 58_800L)
                )
            )
            dao.upsertMovements(
                listOf(
                    com.saba.portal.data.local.LedgerMovementEntity(
                        id = "m-a", accountKey = "distributor:d1", groceryId = "shop-a", groceryName = "الل",
                        kind = "payment", amountMinor = 800_000L, balanceAfterMinor = 800_000L, note = "تىا",
                        occurredAt = "2026-12-24T21:26:16Z", operationId = "op-a"
                    ),
                    com.saba.portal.data.local.LedgerMovementEntity(
                        id = "m-b", accountKey = "distributor:d1", groceryId = "shop-b", groceryName = "فففف",
                        kind = "payment", amountMinor = 58_800L, balanceAfterMinor = 58_800L, note = "اااا",
                        occurredAt = "2026-12-24T21:26:05Z", operationId = "op-b"
                    )
                )
            )
        }

        val actA = Robolectric.buildActivity(
            ShopDetailActivity::class.java,
            Intent().putExtra(ShopDetailActivity.EXTRA_SHOP_ID, "shop-a")
        ).setup().visible().get()
        val deadlineA = System.currentTimeMillis() + 3000L
        while (actA.findViewById<android.widget.TextView>(R.id.tvShopTotalDebit).text.toString().contains(": 0") &&
            System.currentTimeMillis() < deadlineA
        ) {
            Thread.sleep(25)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        assertEquals("الل", actA.findViewById<MaterialToolbar>(R.id.shopToolbar).title.toString())
        assertTrue(actA.findViewById<android.widget.TextView>(R.id.tvShopTotalDebit).text.toString().contains("8,000"))
        assertTrue(!actA.findViewById<android.widget.TextView>(R.id.tvShopTotalDebit).text.toString().contains("588"))

        val actB = Robolectric.buildActivity(
            ShopDetailActivity::class.java,
            Intent().putExtra(ShopDetailActivity.EXTRA_SHOP_ID, "shop-b")
        ).setup().visible().get()
        val deadlineB = System.currentTimeMillis() + 3000L
        while (actB.findViewById<android.widget.TextView>(R.id.tvShopTotalDebit).text.toString().contains(": 0") &&
            System.currentTimeMillis() < deadlineB
        ) {
            Thread.sleep(25)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        assertEquals("فففف", actB.findViewById<MaterialToolbar>(R.id.shopToolbar).title.toString())
        assertTrue(actB.findViewById<android.widget.TextView>(R.id.tvShopTotalDebit).text.toString().contains("588"))
        assertTrue(!actB.findViewById<android.widget.TextView>(R.id.tvShopTotalDebit).text.toString().contains("8,000"))
    }
}
