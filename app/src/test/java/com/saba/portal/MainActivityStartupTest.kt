package com.saba.portal

import android.os.Looper
import android.view.View
import android.widget.Button
import com.google.android.material.appbar.MaterialToolbar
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
    fun mainActivityInflatesXmlViewsAndNavigatesWithoutCrashing() {
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        val activity = controller.setup().visible().get()
        assertNotNull(activity)
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val toolbar = activity.findViewById<MaterialToolbar>(R.id.mainToolbar)
        assertNotNull(toolbar)
        assertEquals("بوابة هران", toolbar.title.toString())

        val btnGrocery = activity.findViewById<Button>(R.id.btnModeGrocery)
        btnGrocery.performClick()
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.cardGroceryAuth).visibility)

        val btnTools = activity.findViewById<Button>(R.id.btnOpenStandaloneTools)
        btnTools.performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val decor = activity.window.decorView
        val widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        decor.measure(widthSpec, heightSpec)
        decor.layout(0, 0, 1080, 2400)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(decor.measuredWidth > 0)
    }
}
