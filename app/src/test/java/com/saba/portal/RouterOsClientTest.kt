package com.saba.portal

import com.saba.portal.mikrotik.RouterOsClient
import org.junit.Assert.*
import org.junit.Test
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import kotlin.concurrent.thread

class RouterOsClientTest {

    @Test
    fun encodesRouterOsWordLengthsCorrectly() {
        assertArrayEquals(byteArrayOf(0x05), RouterOsClient.encodeLength(5))
        assertArrayEquals(byteArrayOf(0x80.toByte(), 0x80.toByte()), RouterOsClient.encodeLength(0x80))
        assertArrayEquals(byteArrayOf(0xC0.toByte(), 0x00, 0x40, 0x00).drop(1).toByteArray().let {
            byteArrayOf(0xC0.toByte(), 0x40, 0x00)
        }, RouterOsClient.encodeLength(0x4000))
    }

    @Test
    fun connectsLogsInAndInspectsHotspotCardOverTcp() {
        val server = ServerSocket(0)
        val port = server.localPort
        val serverThread = thread(start = true) {
            server.use { srv ->
                val sock = srv.accept()
                sock.use { s ->
                    val inp = s.getInputStream()
                    val out = s.getOutputStream()
                    // 1. /login
                    val loginWords = readSentence(inp)
                    assertEquals("/login", loginWords.first())
                    writeSentence(out, listOf("!done"))
                    // 2. /ip/hotspot/user/print
                    val hsWords = readSentence(inp)
                    assertEquals("/ip/hotspot/user/print", hsWords.first())
                    writeSentence(out, listOf("!re", "=name=123456", "=profile=500MB", "=bytes-in=1024", "=bytes-out=2048", "=disabled=false"))
                    writeSentence(out, listOf("!done"))
                    // 3. /ip/hotspot/active/print
                    val actWords = readSentence(inp)
                    assertEquals("/ip/hotspot/active/print", actWords.first())
                    writeSentence(out, listOf("!re", "=user=123456", "=address=10.5.50.12"))
                    writeSentence(out, listOf("!done"))
                }
            }
        }

        val client = RouterOsClient("127.0.0.1", port, "admin", "secret", useTls = false, timeoutMs = 5000)
        try {
            client.connect()
            val result = client.inspectCard("123456", "hotspot")
            assertNotNull(result)
            assertEquals("123456", result!!.username)
            assertEquals("500MB", result.profile)
            assertTrue(result.isOnline)
            assertEquals("متصل الآن", result.statusLabel)
            assertEquals(1024L, result.bytesIn)
            assertEquals(2048L, result.bytesOut)
            assertEquals(listOf("10.5.50.12"), result.activeAddresses)
        } finally {
            client.close()
            serverThread.join(3000)
        }
    }

    private fun readSentence(inp: InputStream): List<String> {
        val words = mutableListOf<String>()
        while (true) {
            val len = inp.read()
            if (len <= 0) break
            val buf = ByteArray(len)
            var off = 0
            while (off < len) off += inp.read(buf, off, len - off)
            words.add(String(buf, Charsets.UTF_8))
        }
        return words
    }

    private fun writeSentence(out: OutputStream, words: List<String>) {
        for (w in words) {
            val b = w.toByteArray(Charsets.UTF_8)
            out.write(RouterOsClient.encodeLength(b.size))
            out.write(b)
        }
        out.write(0)
        out.flush()
    }
}
