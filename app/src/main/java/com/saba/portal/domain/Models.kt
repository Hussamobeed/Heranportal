package com.saba.portal.domain

import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.util.Locale

enum class PortalRole(val wire: String) {
    DISTRIBUTOR("distributor"),
    GROCERY("grocery");

    companion object {
        fun fromWire(value: String): PortalRole =
            entries.firstOrNull { it.wire == value } ?: DISTRIBUTOR
    }
}

enum class SyncState(val wire: String) {
    SYNCED("synced"),
    PENDING("pending"),
    CONFLICT("conflict");

    companion object {
        fun fromWire(value: String): SyncState =
            entries.firstOrNull { it.wire == value } ?: SYNCED
    }
}

data class InvoiceLine(
    val planName: String,
    val system: String,
    val quantity: Int,
    val giftQuantity: Int = 0,
    val unitPriceMinor: Long,
    val totalMinor: Long,
    val serialStart: String = "",
    val serialEnd: String = ""
) {
    fun toJson(): JSONObject = JSONObject()
        .put("planName", planName)
        .put("system", system)
        .put("quantity", quantity)
        .put("giftQuantity", giftQuantity)
        .put("unitPriceMinor", unitPriceMinor)
        .put("totalMinor", totalMinor)
        .put("serialStart", serialStart)
        .put("serialEnd", serialEnd)

    companion object {
        fun fromJson(o: JSONObject): InvoiceLine = InvoiceLine(
            planName = o.optString("planName"),
            system = o.optString("system", "usermanager"),
            quantity = o.optInt("quantity", 0),
            giftQuantity = o.optInt("giftQuantity", 0),
            unitPriceMinor = o.optLong("unitPriceMinor", 0L),
            totalMinor = o.optLong("totalMinor", 0L),
            serialStart = o.optString("serialStart", ""),
            serialEnd = o.optString("serialEnd", "")
        )

        fun listFromJson(raw: String): List<InvoiceLine> {
            if (raw.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                List(arr.length()) { i -> fromJson(arr.getJSONObject(i)) }
            }.getOrDefault(emptyList())
        }

        fun listToJson(lines: List<InvoiceLine>): String =
            JSONArray().apply { lines.forEach { put(it.toJson()) } }.toString()
    }
}

data class CardInspectionResult(
    val username: String,
    val serial: String = "",
    val system: String,
    val statusLabel: String,
    val isActive: Boolean,
    val isExpired: Boolean,
    val isOnline: Boolean,
    val profile: String = "",
    val bytesIn: Long = 0L,
    val bytesOut: Long = 0L,
    val limitBytes: Long = 0L,
    val uptimeUsed: String = "",
    val uptimeLimit: String = "",
    val firstUsed: String = "",
    val expiresAt: String = "",
    val activeAddresses: List<String> = emptyList(),
    val sourceLabel: String = ""
)

object MoneyFormat {
    fun formatMinor(minor: Long, currency: String = "ر.ي"): String {
        val major = minor / 100.0
        val nf = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = if (minor % 100L == 0L) 0 else 2
            maximumFractionDigits = 2
        }
        return "${nf.format(major)} $currency"
    }

    fun parseToMinor(input: String): Long? {
        val normalized = normalizeAsciiDigits(input).trim().replace(",", "")
        if (normalized.isEmpty()) return null
        val bd = normalized.toBigDecimalOrNull() ?: return null
        if (bd.scale() > 2) return null
        return bd.movePointRight(2).toLong()
    }

    fun normalizeAsciiDigits(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            when (ch) {
                in '\u0660'..'\u0669' -> sb.append(('0'.code + (ch.code - 0x0660)).toChar())
                in '\u06F0'..'\u06F9' -> sb.append(('0'.code + (ch.code - 0x06F0)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 بايت"
        val units = arrayOf("بايت", "ك.ب", "م.ب", "ج.ب", "ت.ب")
        var v = bytes.toDouble()
        var idx = 0
        while (v >= 1024.0 && idx < units.lastIndex) {
            v /= 1024.0
            idx++
        }
        return String.format(Locale.US, if (idx == 0) "%.0f %s" else "%.2f %s", v, units[idx])
    }
}
