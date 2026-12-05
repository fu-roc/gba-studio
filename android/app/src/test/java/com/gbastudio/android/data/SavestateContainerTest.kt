package com.gbastudio.android.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SavestateContainerTest {

    private val sha = "a".repeat(64)
    private val payload = ByteArray(64) { it.toByte() }
    private val coreId = SavestateContainer.currentCoreBuildId()

    @Test
    fun `round trip preserves every field`() {
        val bytes = SavestateContainer.build(sha, "gba", payload, coreId)
        val parsed = SavestateContainer.parse(bytes)
        assertNotNull(parsed)
        assertEquals(sha, parsed!!.romSha256)
        assertEquals("gba", parsed.platform)
        assertArrayEquals(payload, parsed.payload)
    }

    @Test
    fun `magic and header length are little endian`() {
        val bytes = SavestateContainer.build(sha, "gba", payload, "id")
        assertEquals("GBAS", String(bytes, 0, 4, Charsets.US_ASCII))
        val length = ByteBuffer.wrap(bytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        assertTrue(length > 0)
        assertEquals(bytes.size, 8 + length + payload.size)
    }

    @Test
    fun `info reports the save timestamp and platform`() {
        val before = System.currentTimeMillis()
        val bytes = SavestateContainer.build(sha, "gbc", payload, "id")
        val info = SavestateContainer.info(bytes)
        assertNotNull(info)
        assertEquals("gbc", info!!.platform)
        assertTrue(info.savedAtEpochMs >= before)
        assertTrue(info.savedAtEpochMs <= System.currentTimeMillis())
    }

    @Test
    fun `truncated payload is rejected`() {
        val bytes = SavestateContainer.build(sha, "gba", payload, coreId)
        assertNull(SavestateContainer.parse(bytes.copyOfRange(0, bytes.size - 1)))
    }

    @Test
    fun `corrupted payload fails the checksum`() {
        val bytes = SavestateContainer.build(sha, "gba", payload, coreId)
        bytes[bytes.size - 1] = (bytes[bytes.size - 1] + 1).toByte()
        assertNull(SavestateContainer.parse(bytes))
    }

    @Test
    fun `wrong core build is rejected`() {
        val bytes = SavestateContainer.build(sha, "gba", payload, "$coreId-other")
        assertNull(SavestateContainer.parse(bytes))
    }

    @Test
    fun `wrong magic is rejected`() {
        val bytes = SavestateContainer.build(sha, "gba", payload, "id")
        bytes[0] = 'X'.code.toByte()
        assertNull(SavestateContainer.parse(bytes))
        assertNull(SavestateContainer.info(bytes))
    }

    @Test
    fun `oversized header is rejected`() {
        val bytes = ByteArray(16) { 0 }
        "GBAS".toByteArray(Charsets.US_ASCII).copyInto(bytes, 0)
        ByteBuffer.wrap(bytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(64 * 1024)
        assertNull(SavestateContainer.parse(bytes))
    }

    @Test
    fun `empty and tiny inputs are rejected`() {
        assertNull(SavestateContainer.parse(ByteArray(0)))
        assertNull(SavestateContainer.parse(ByteArray(4)))
        assertNull(SavestateContainer.parse("GBAS".toByteArray(Charsets.US_ASCII)))
    }

    @Test
    fun `unknown extra header fields do not break parsing`() {
        val header = "{\"formatVersion\":1,\"coreBuildId\":\"$coreId\",\"romSha256\":\"" + sha +
            "\",\"platform\":\"gba\",\"savedAtEpochMs\":1,\"payloadLength\":" + payload.size +
            ",\"payloadSha256\":\"" + sha256(payload) + "\",\"futureField\":\"ignored\"}"
        val headerBytes = header.toByteArray(Charsets.UTF_8)
        val out = ByteBuffer.allocate(8 + headerBytes.size + payload.size).order(ByteOrder.LITTLE_ENDIAN)
        out.put("GBAS".toByteArray(Charsets.US_ASCII))
        out.putInt(headerBytes.size)
        out.put(headerBytes)
        out.put(payload)
        val parsed = SavestateContainer.parse(out.array())
        assertNotNull(parsed)
        assertArrayEquals(payload, parsed!!.payload)
    }

    private fun sha256(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it) }
}
