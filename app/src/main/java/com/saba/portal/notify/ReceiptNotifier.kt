package com.saba.portal.notify

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telephony.SmsManager
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.saba.portal.domain.MoneyFormat
import kotlin.math.abs

object ReceiptMessageFormatter {

    fun normalizePhoneForWhatsApp(rawPhone: String): String {
        val ascii = MoneyFormat.normalizeAsciiDigits(rawPhone)
        var digits = ascii.filter { it.isDigit() }
        if (digits.startsWith("00")) {
            digits = digits.drop(2)
        }
        if (digits.length == 9 && digits.startsWith("7")) {
            digits = "967$digits"
        }
        return digits
    }

    fun buildTransactionMessage(
        shopName: String,
        kind: String,
        amountMinor: Long,
        newBalanceMinor: Long,
        note: String,
        currency: String = "ر.ي"
    ): String {
        val amountText = MoneyFormat.formatMinor(amountMinor, currency)
        val actionLine = when (kind) {
            "payment", "delivery" -> "تم إضافة مبلغ $amountText على حسابكم"
            "credit" -> "تم خصم مبلغ $amountText لصالح حسابكم"
            "return" -> "تم تسجيل مرتجع كروت بمبلغ $amountText لصالح حسابكم"
            else -> "تم تسجيل حركة بمبلغ $amountText"
        }

        val lines = mutableListOf(
            "بقالة ${shopName.trim()}",
            "شبكة هران نت تحييكم",
            actionLine
        )
        val cleanNote = note.trim()
        if (cleanNote.isNotEmpty()) {
            lines.add("البيان: $cleanNote")
        }

        when {
            newBalanceMinor > 0L -> {
                lines.add("الإجمالي عليكم: ${MoneyFormat.formatMinor(newBalanceMinor, currency)}")
                lines.add("يرجى التسديد في أسرع وقت ممكن.")
            }
            newBalanceMinor < 0L -> {
                lines.add("الإجمالي لكم: ${MoneyFormat.formatMinor(abs(newBalanceMinor), currency)}")
            }
            else -> {
                lines.add("رصيدكم الحالي: 0 $currency (الحساب مصفّى)")
            }
        }
        return lines.joinToString("\n")
    }

    fun buildBalanceReminder(
        shopName: String,
        balanceMinor: Long,
        currency: String = "ر.ي"
    ): String {
        val lines = mutableListOf(
            "بقالة ${shopName.trim()}",
            "شبكة هران نت تحييكم"
        )
        when {
            balanceMinor > 0L -> {
                lines.add("تذكير بالرصيد الإجمالي عليكم: ${MoneyFormat.formatMinor(balanceMinor, currency)}")
                lines.add("يرجى التسديد في أسرع وقت ممكن.")
            }
            balanceMinor < 0L -> {
                lines.add("الرصيد الإجمالي لكم: ${MoneyFormat.formatMinor(abs(balanceMinor), currency)}")
            }
            else -> {
                lines.add("رصيدكم الحالي: 0 $currency (الحساب مصفّى)")
            }
        }
        return lines.joinToString("\n")
    }

    fun channelLabel(channel: String): String = when (channel) {
        "sms" -> "رسالة SMS"
        "whatsapp" -> "رسالة واتساب"
        else -> "بدون إشعار"
    }
}

object ReceiptSender {

    fun sendByChannel(
        activity: AppCompatActivity,
        channel: String,
        phone: String,
        message: String,
        onRequestSmsPermission: (phone: String, message: String) -> Unit
    ) {
        val cleanPhone = phone.trim()
        if (channel == "none" || cleanPhone.isEmpty()) return
        when (channel) {
            "whatsapp" -> sendWhatsApp(activity, cleanPhone, message)
            "sms" -> {
                if (ContextCompat.checkSelfPermission(activity, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
                    sendSmsNow(activity, cleanPhone, message)
                } else {
                    onRequestSmsPermission(cleanPhone, message)
                }
            }
        }
    }

    fun sendWhatsApp(context: Context, rawPhone: String, message: String) {
        val waPhone = ReceiptMessageFormatter.normalizePhoneForWhatsApp(rawPhone)
        val uri = Uri.parse("https://wa.me/$waPhone?text=${Uri.encode(message)}")
        val baseIntent = Intent(Intent.ACTION_VIEW, uri)

        val candidates = listOf("com.whatsapp", "com.whatsapp.w4b")
        for (pkg in candidates) {
            val intent = Intent(baseIntent).setPackage(pkg)
            if (intent.resolveActivity(context.packageManager) != null) {
                runCatching {
                    context.startActivity(intent)
                    return
                }
            }
        }
        runCatching {
            context.startActivity(baseIntent)
        }.onFailure {
            Toast.makeText(context, "تعذر فتح واتساب على هذا الجهاز", Toast.LENGTH_SHORT).show()
        }
    }

    @Suppress("DEPRECATION")
    fun sendSmsNow(context: Context, phone: String, message: String) {
        val cleanPhone = MoneyFormat.normalizeAsciiDigits(phone).trim()
        runCatching {
            val smsManager: SmsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
            } else {
                SmsManager.getDefault()
            }
            val parts = smsManager.divideMessage(message)
            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(cleanPhone, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(cleanPhone, null, message, null, null)
            }
            Toast.makeText(context, "تم إرسال رسالة SMS بنجاح", Toast.LENGTH_SHORT).show()
        }.onFailure {
            openSmsAppFallback(context, cleanPhone, message)
        }
    }

    fun openSmsAppFallback(context: Context, phone: String, message: String) {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:${Uri.encode(phone)}")
            putExtra("sms_body", message)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "تعذر فتح تطبيق الرسائل", Toast.LENGTH_SHORT).show()
        }
    }
}
