package com.saba.portal

import android.content.Intent
import android.os.Looper
import android.view.View
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.textfield.TextInputEditText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = SabaPortalApp::class)
class MainActivityStartupTest {

    @Test
    fun mainActivityInflatesDistributorAccountingEntryWithoutCrashing() {
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        val activity = controller.setup().visible().get()
        assertNotNull(activity)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val toolbar = activity.findViewById<MaterialToolbar>(R.id.mainToolbar)
        assertEquals("بوابة هران", toolbar.title.toString())

        val endpoint = activity.findViewById<TextInputEditText>(R.id.etDistEndpoint)
        assertTrue(endpoint.text.toString().contains("jvexyrhpqofmqqisigpr.supabase.co"))

        val decor = activity.window.decorView
        val widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        decor.measure(widthSpec, heightSpec)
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

        val fab = activity.findViewById<View>(R.id.fabAddMovement)
        assertNotNull(fab)
        val decor = activity.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, 1080, 2400)
        assertTrue(decor.measuredWidth > 0)
    }
}
