package com.saba.portal

import com.saba.portal.notify.ReceiptMessageFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptMessageFormatterTest {

    @Test
    fun normalizePhoneHandlesYemenAndArabicDigits() {
        assertEquals("967771234567", ReceiptMessageFormatter.normalizePhoneForWhatsApp("٧٧١٢٣٤٥٦٧"))
        assertEquals("967771234567", ReceiptMessageFormatter.normalizePhoneForWhatsApp("00967 771-234-567"))
        assertEquals("967771234567", ReceiptMessageFormatter.normalizePhoneForWhatsApp("+967 771234567"))
    }

    @Test
    fun debitMessageWithNoteIncludesDescriptionAndPaymentPrompt() {
        val msg = ReceiptMessageFormatter.buildTransactionMessage(
            shopName = "النور",
            kind = "payment",
            amountMinor = 500_000L,
            newBalanceMinor = 1_200_000L,
            note = "دفعة كروت فئة 100",
            currency = "ر.ي"
        )
        assertTrue(msg.contains("بقالة النور"))
        assertTrue(msg.contains("شبكة هران نت تحييكم"))
        assertTrue(msg.contains("تم إضافة مبلغ 5,000 ر.ي على حسابكم"))
        assertTrue(msg.contains("البيان: دفعة كروت فئة 100"))
        assertTrue(msg.contains("الإجمالي عليكم: 12,000 ر.ي"))
        assertTrue(msg.contains("يرجى التسديد في أسرع وقت ممكن."))
    }

    @Test
    fun messageOmitsNoteLineWhenBlankAndFormatsCreditAndReturn() {
        val creditMsg = ReceiptMessageFormatter.buildTransactionMessage(
            shopName = "السلام",
            kind = "credit",
            amountMinor = 300_000L,
            newBalanceMinor = -100_000L,
            note = "   ",
            currency = "ر.ي"
        )
        assertFalse(creditMsg.contains("البيان:"))
        assertTrue(creditMsg.contains("تم خصم مبلغ 3,000 ر.ي لصالح حسابكم"))
        assertTrue(creditMsg.contains("الإجمالي لكم: 1,000 ر.ي"))
        assertFalse(creditMsg.contains("يرجى التسديد"))

        val returnMsg = ReceiptMessageFormatter.buildTransactionMessage(
            shopName = "السلام",
            kind = "return",
            amountMinor = 100_000L,
            newBalanceMinor = 0L,
            note = "",
            currency = "ر.ي"
        )
        assertTrue(returnMsg.contains("مرتجع كروت"))
        assertTrue(returnMsg.contains("الحساب مصفّى"))
        assertFalse(returnMsg.contains("البيان:"))
    }
}
