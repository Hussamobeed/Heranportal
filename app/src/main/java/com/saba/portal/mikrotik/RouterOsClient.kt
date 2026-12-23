package com.saba.portal.mikrotik

import com.saba.portal.domain.CardInspectionResult
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import javax.net.ssl.SSLSocketFactory

/**
 * Direct MikroTik RouterOS Binary API Client (port 8728 TCP / 8729 TLS).
 * Supports modern plaintext login (>= 6.43) and legacy MD5 challenge-response login.
 */
class RouterOsClient(
    private val host: String,
    private val port: Int,
    private val username: String,
    private val password: String,
    private val useTls: Boolean = false,
    private val timeoutMs: Int = 10_000
) {
    data class Sentence(val reply: String, val attrs: Map<String, String>)

    class RouterOsException(message: String) : Exception(message)

    private var socket: Socket? = null
    private var input: BufferedInputStream? = null
    private var output: BufferedOutputStream? = null

    fun connect() {
        val raw = Socket()
        raw.connect(InetSocketAddress(host.trim(), port), timeoutMs)
        raw.soTimeout = timeoutMs
        val conn: Socket = if (useTls) {
            (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(
                raw,
                host.trim(),
                port,
                true
            )
        } else {
            raw
        }
        socket = conn
        input = BufferedInputStream(conn.getInputStream(), 16384)
        output = BufferedOutputStream(conn.getOutputStream(), 16384)
        login()
    }

    fun close() {
        runCatching { input?.close() }
        runCatching { output?.close() }
        runCatching { socket?.close() }
        socket = null
        input = null
        output = null
    }

    private fun login() {
        writeSentence(listOf("/login", "=name=$username", "=password=$password"))
        val first = readSentence()
        if (first.reply == "!done" && first.attrs.containsKey("ret")) {
            val challengeHex = first.attrs["ret"].orEmpty()
            val challenge = hexToBytes(challengeHex)
            val md5 = MessageDigest.getInstance("MD5")
            md5.update(0.toByte())
            md5.update(password.toByteArray(Charsets.UTF_8))
            md5.update(challenge)
            val response = "00" + bytesToHex(md5.digest())
            writeSentence(listOf("/login", "=name=$username", "=response=$response"))
            val legacyReply = readSentence()
            if (legacyReply.reply == "!trap" || legacyReply.reply == "!fatal") {
                throw RouterOsException(legacyReply.attrs["message"] ?: "فشل تسجيل الدخول إلى الراوتر")
            }
            return
        }
        if (first.reply == "!trap") {
            val msg = first.attrs["message"].orEmpty()
            if (msg.contains("cannot log in", ignoreCase = true) || msg.contains("unknown parameter", ignoreCase = true)) {
                writeSentence(listOf("/login"))
                val chal = readSentence()
                val ret = chal.attrs["ret"] ?: throw RouterOsException(msg.ifBlank { "فشل تسجيل الدخول إلى الراوتر" })
                val md5 = MessageDigest.getInstance("MD5")
                md5.update(0.toByte())
                md5.update(password.toByteArray(Charsets.UTF_8))
                md5.update(hexToBytes(ret))
                writeSentence(listOf("/login", "=name=$username", "=response=00${bytesToHex(md5.digest())}"))
                val res = readSentence()
                if (res.reply != "!done") {
                    throw RouterOsException(res.attrs["message"] ?: "بيانات دخول MikroTik غير صحيحة")
                }
                return
            }
            throw RouterOsException(msg.ifBlank { "بيانات دخول MikroTik غير صحيحة" })
        }
        if (first.reply != "!done") {
            throw RouterOsException("استجابة غير متوقعة من MikroTik: ${first.reply}")
        }
    }

    fun command(words: List<String>): List<Map<String, String>> {
        writeSentence(words)
        val rows = mutableListOf<Map<String, String>>()
        while (true) {
            val s = readSentence()
            when (s.reply) {
                "!re" -> rows.add(s.attrs)
                "!done" -> return rows
                "!trap", "!fatal" -> throw RouterOsException(s.attrs["message"] ?: "خطأ في أمر MikroTik")
            }
        }
    }

    fun fetchIdentityAndVersion(): Pair<String, String> {
        val idRows = command(listOf("/system/identity/print"))
        val resRows = command(listOf("/system/resource/print"))
        val identity = idRows.firstOrNull()?.get("name").orEmpty().ifBlank { host }
        val version = resRows.firstOrNull()?.get("version").orEmpty()
        return identity to version
    }

    fun inspectCard(query: String, preferredSystem: String = "auto"): CardInspectionResult? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null

        if (preferredSystem == "auto" || preferredSystem == "hotspot") {
            val hotspotUsers = runCatching {
                command(listOf("/ip/hotspot/user/print", "?name=$trimmed"))
            }.getOrDefault(emptyList())
            val hsRow = hotspotUsers.firstOrNull()
            if (hsRow != null) {
                val activeRows = runCatching {
                    command(listOf("/ip/hotspot/active/print", "?user=$trimmed"))
                }.getOrDefault(emptyList())
                val disabled = hsRow["disabled"] == "true" || hsRow["disabled"] == "yes"
                val bytesIn = hsRow["bytes-in"]?.toLongOrNull() ?: 0L
                val bytesOut = hsRow["bytes-out"]?.toLongOrNull() ?: 0L
                val limitBytes = hsRow["limit-bytes-total"]?.toLongOrNull() ?: 0L
                val uptime = hsRow["uptime"].orEmpty()
                val limitUptime = hsRow["limit-uptime"].orEmpty()
                val isOnline = activeRows.isNotEmpty()
                val expired = (limitBytes > 0L && bytesIn + bytesOut >= limitBytes)
                val statusLabel = when {
                    disabled -> "موقوف"
                    isOnline -> "متصل الآن"
                    expired -> "منتهي الصلاحية"
                    else -> "مفعّل"
                }
                return CardInspectionResult(
                    username = hsRow["name"].orEmpty(),
                    serial = hsRow["comment"].orEmpty(),
                    system = "hotspot",
                    statusLabel = statusLabel,
                    isActive = !disabled,
                    isExpired = expired,
                    isOnline = isOnline,
                    profile = hsRow["profile"].orEmpty(),
                    bytesIn = bytesIn,
                    bytesOut = bytesOut,
                    limitBytes = limitBytes,
                    uptimeUsed = uptime,
                    uptimeLimit = limitUptime,
                    activeAddresses = activeRows.mapNotNull { it["address"] ?: it["mac-address"] },
                    sourceLabel = "MikroTik مباشر (Hotspot)"
                )
            }
        }

        if (preferredSystem == "auto" || preferredSystem == "usermanager") {
            // Try RouterOS v7 UserManager first, then v6
            val v7Rows = runCatching {
                command(listOf("/user-manager/user/print", "?name=$trimmed"))
            }.getOrDefault(emptyList())
            val umRows = if (v7Rows.isNotEmpty()) v7Rows else runCatching {
                command(listOf("/tool/user-manager/user/print", "?username=$trimmed"))
            }.getOrDefault(emptyList())
            val umRow = umRows.firstOrNull()
            if (umRow != null) {
                val isV7 = v7Rows.isNotEmpty()
                val activeSessions = runCatching {
                    if (isV7) {
                        command(listOf("/user-manager/session/print", "?user=$trimmed", "?active=yes"))
                    } else {
                        command(listOf("/tool/user-manager/session/print", "?user=$trimmed", "?active=yes"))
                    }
                }.getOrDefault(emptyList())
                val disabled = umRow["disabled"] == "true" || umRow["disabled"] == "yes"
                val dl = umRow["download-used"]?.toLongOrNull() ?: 0L
                val ul = umRow["upload-used"]?.toLongOrNull() ?: 0L
                val uptime = umRow["uptime-used"].orEmpty()
                val endTime = umRow["end-time"].orEmpty()
                val isOnline = activeSessions.isNotEmpty()
                val stateStr = umRow["state"].orEmpty()
                val expired = stateStr.contains("expired", ignoreCase = true)
                val statusLabel = when {
                    disabled -> "موقوف"
                    isOnline -> "متصل الآن"
                    expired -> "منتهي الصلاحية"
                    else -> "مفعّل"
                }
                return CardInspectionResult(
                    username = umRow["name"] ?: umRow["username"].orEmpty(),
                    serial = umRow["comment"].orEmpty(),
                    system = "usermanager",
                    statusLabel = statusLabel,
                    isActive = !disabled,
                    isExpired = expired,
                    isOnline = isOnline,
                    profile = umRow["group"] ?: umRow["actual-profile"].orEmpty(),
                    bytesIn = dl,
                    bytesOut = ul,
                    uptimeUsed = uptime,
                    expiresAt = endTime,
                    activeAddresses = activeSessions.mapNotNull { it["user-address"] ?: it["calling-station-id"] },
                    sourceLabel = "MikroTik مباشر (UserManager ${if (isV7) "v7" else "v6"})"
                )
            }
        }

        return null
    }

    fun createHotspotVoucher(username: String, password: String, profile: String, comment: String): String {
        val words = mutableListOf(
            "/ip/hotspot/user/add",
            "=name=$username",
            "=profile=$profile"
        )
        if (password.isNotEmpty()) words.add("=password=$password")
        if (comment.isNotEmpty()) words.add("=comment=$comment")
        writeSentence(words)
        while (true) {
            val s = readSentence()
            when (s.reply) {
                "!done" -> return s.attrs["ret"].orEmpty()
                "!trap", "!fatal" -> throw RouterOsException(s.attrs["message"] ?: "تعذر إنشاء الكرت على الراوتر")
            }
        }
    }

    private fun writeSentence(words: List<String>) {
        val out = output ?: throw RouterOsException("غير متصل بالراوتر")
        for (word in words) {
            val bytes = word.toByteArray(Charsets.UTF_8)
            out.write(encodeLength(bytes.size))
            out.write(bytes)
        }
        out.write(0)
        out.flush()
    }

    private fun readSentence(): Sentence {
        val words = mutableListOf<String>()
        while (true) {
            val len = readLength()
            if (len == 0) break
            val buf = readFully(len)
            words.add(String(buf, Charsets.UTF_8))
        }
        val reply = words.firstOrNull().orEmpty()
        val attrs = linkedMapOf<String, String>()
        for (i in 1 until words.size) {
            val w = words[i]
            if (w.startsWith("=")) {
                val eq = w.indexOf('=', 1)
                if (eq > 1) {
                    attrs[w.substring(1, eq)] = w.substring(eq + 1)
                }
            }
        }
        return Sentence(reply, attrs)
    }

    private fun readLength(): Int {
        val b0 = readByte()
        if ((b0 and 0x80) == 0) return b0
        if ((b0 and 0xC0) == 0x80) {
            val b1 = readByte()
            return ((b0 and 0x3F) shl 8) or b1
        }
        if ((b0 and 0xE0) == 0xC0) {
            val b1 = readByte()
            val b2 = readByte()
            return ((b0 and 0x1F) shl 16) or (b1 shl 8) or b2
        }
        if ((b0 and 0xF0) == 0xE0) {
            val b1 = readByte()
            val b2 = readByte()
            val b3 = readByte()
            return ((b0 and 0x0F) shl 24) or (b1 shl 16) or (b2 shl 8) or b3
        }
        val b1 = readByte()
        val b2 = readByte()
        val b3 = readByte()
        val b4 = readByte()
        return (b1 shl 24) or (b2 shl 16) or (b3 shl 8) or b4
    }

    private fun readByte(): Int {
        val inp = input ?: throw EOFException("Stream closed")
        val v = inp.read()
        if (v < 0) throw EOFException("MikroTik closed connection")
        return v
    }

    private fun readFully(len: Int): ByteArray {
        val inp = input ?: throw EOFException("Stream closed")
        val buf = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = inp.read(buf, off, len - off)
            if (n < 0) throw EOFException("Unexpected EOF from MikroTik")
            off += n
        }
        return buf
    }

    companion object {
        fun encodeLength(len: Int): ByteArray {
            val out = ByteArrayOutputStream(5)
            when {
                len < 0x80 -> out.write(len)
                len < 0x4000 -> {
                    out.write((len shr 8) or 0x80)
                    out.write(len and 0xFF)
                }
                len < 0x200000 -> {
                    out.write((len shr 16) or 0xC0)
                    out.write((len shr 8) and 0xFF)
                    out.write(len and 0xFF)
                }
                len < 0x10000000 -> {
                    out.write((len shr 24) or 0xE0)
                    out.write((len shr 16) and 0xFF)
                    out.write((len shr 8) and 0xFF)
                    out.write(len and 0xFF)
                }
                else -> {
                    out.write(0xF0)
                    out.write((len shr 24) and 0xFF)
                    out.write((len shr 16) and 0xFF)
                    out.write((len shr 8) and 0xFF)
                    out.write(len and 0xFF)
                }
            }
            return out.toByteArray()
        }

        private fun hexToBytes(hex: String): ByteArray {
            val clean = hex.trim()
            val out = ByteArray(clean.length / 2)
            for (i in out.indices) {
                out[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
            return out
        }

        private fun bytesToHex(bytes: ByteArray): String =
            bytes.joinToString("") { "%02x".format(it) }
    }
}
