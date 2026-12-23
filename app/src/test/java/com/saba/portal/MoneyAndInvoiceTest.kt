package com.saba.portal

import android.app.Application
import com.saba.portal.domain.InvoiceLine
import com.saba.portal.domain.MoneyFormat
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MoneyAndInvoiceTest {

    @Test
    fun parseAndFormatMinorCurrency() {
        assertEquals(15000L, MoneyFormat.parseToMinor("150"))
        assertEquals(15050L, MoneyFormat.parseToMinor("150.50"))
        assertEquals(25000L, MoneyFormat.parseToMinor("٢٥٠"))
        assertNull(MoneyFormat.parseToMinor("12.345"))
        assertNull(MoneyFormat.parseToMinor(""))
        assertEquals("150 ر.ي", MoneyFormat.formatMinor(15000L))
        assertEquals("150.50 ر.ي", MoneyFormat.formatMinor(15050L))
    }

    @Test
    fun invoiceLineJsonRoundTrip() {
        val lines = listOf(
            InvoiceLine("كرت 100", "usermanager", 20, 2, 10000L, 200000L, "1001", "1022"),
            InvoiceLine("كرت 200", "hotspot", 5, 0, 20000L, 100000L)
        )
        val encoded = InvoiceLine.listToJson(lines)
        val decoded = InvoiceLine.listFromJson(encoded)
        assertEquals(2, decoded.size)
        assertEquals("كرت 100", decoded[0].planName)
        assertEquals(2, decoded[0].giftQuantity)
        assertEquals("1001", decoded[0].serialStart)
        assertEquals("hotspot", decoded[1].system)
    }
}
