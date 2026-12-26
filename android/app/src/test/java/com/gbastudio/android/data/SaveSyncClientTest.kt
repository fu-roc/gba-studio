package com.gbastudio.android.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

class SaveSyncClientTest {

    private val rawKey = ByteArray(32) { (it * 7 + 3).toByte() }
    private val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(rawKey)
    private val canonicalCode = "192.168.1.42:43179/$secret"

    @Test
    fun `parseQr handles battery and instant state payloads in both directions`() {
        val toPhoneBattery = SaveSyncClient.parseQr("gba-studio-sync/1/phone/$canonicalCode")
        assertEquals(SaveSyncClient.QrTransfer(canonicalCode, toComputer = false, state = false), toPhoneBattery)

        val toDesktopBattery = SaveSyncClient.parseQr("  gba-studio-sync/1/desktop/$canonicalCode  ")
        assertEquals(SaveSyncClient.QrTransfer(canonicalCode, toComputer = true, state = false), toDesktopBattery)

        val toPhoneState = SaveSyncClient.parseQr("gba-studio-state/1/phone/$canonicalCode")
        assertEquals(SaveSyncClient.QrTransfer(canonicalCode, toComputer = false, state = true), toPhoneState)

        val toDesktopState = SaveSyncClient.parseQr("gba-studio-state/1/desktop/$canonicalCode")
        assertEquals(SaveSyncClient.QrTransfer(canonicalCode, toComputer = true, state = true), toDesktopState)
    }

    @Test
    fun `parseQr rejects malformed or non-LAN payloads`() {
        assertNull(SaveSyncClient.parseQr("https://example.com"))
        assertNull(SaveSyncClient.parseQr("gba-studio-sync/2/desktop/$canonicalCode"))
        assertNull(SaveSyncClient.parseQr("gba-studio-other/1/desktop/$canonicalCode"))
        assertNull(SaveSyncClient.parseQr("gba-studio-sync/1/cloud/$canonicalCode"))
        assertNull(SaveSyncClient.parseQr("gba-studio-sync/1/desktop/8.8.8.8:43179/$secret"))
        assertNull(SaveSyncClient.parseQr("gba-studio-sync/1/desktop/192.168.1.42:8080/$secret"))
        assertNull(SaveSyncClient.parseQr("gba-studio-sync/1/desktop/192.168.1.42:43179/short"))
    }

    @Test
    fun `parseManualPairing accepts canonical, space-separated, URL, and QR inputs`() {
        val variants = listOf(
            canonicalCode,
            "  $canonicalCode  ",
            "192.168.1.42:43179 $secret",
            "192.168.1.42:43179   $secret",
            "gbastudio://$canonicalCode",
            "gbastudio://sync/$canonicalCode",
            "gbastudio://state/$canonicalCode",
            "http://$canonicalCode",
            "https://$canonicalCode/",
            "http://$canonicalCode?source=pc",
            "192.168.1.42:43179/$secret=",
            "gba-studio-sync/1/phone/$canonicalCode",
            "gba-studio-state/1/desktop/$canonicalCode",
        )

        for (input in variants) {
            val parsed = SaveSyncClient.parseManualPairing(input)
            assertNotNull("Expected valid pairing for: $input", parsed)
            assertEquals("192.168.1.42", parsed!!.host)
            assertEquals(43179, parsed.port)
            assertEquals(secret, parsed.secret)
            assertEquals(canonicalCode, parsed.code)
            assertArrayEquals(rawKey, parsed.key)
        }
    }

    @Test
    fun `parseManualPairing accepts all RFC1918 private ranges and rejects public or invalid addresses`() {
        assertNotNull(SaveSyncClient.parseManualPairing("10.0.0.1:43179/$secret"))
        assertNotNull(SaveSyncClient.parseManualPairing("172.16.0.1:43179/$secret"))
        assertNotNull(SaveSyncClient.parseManualPairing("172.31.255.254:43179/$secret"))
        assertNotNull(SaveSyncClient.parseManualPairing("192.168.0.5:43179/$secret"))

        assertNull(SaveSyncClient.parseManualPairing(""))
        assertNull(SaveSyncClient.parseManualPairing("   "))
        assertNull(SaveSyncClient.parseManualPairing("127.0.0.1:43179/$secret"))
        assertNull(SaveSyncClient.parseManualPairing("8.8.8.8:43179/$secret"))
        assertNull(SaveSyncClient.parseManualPairing("172.15.0.1:43179/$secret"))
        assertNull(SaveSyncClient.parseManualPairing("172.32.0.1:43179/$secret"))
        assertNull(SaveSyncClient.parseManualPairing("192.168.1.256:43179/$secret"))
        assertNull(SaveSyncClient.parseManualPairing("192.168.1.42:12345/$secret"))
        assertNull(SaveSyncClient.parseManualPairing("192.168.1.42:43179/not-valid"))
        assertNull(SaveSyncClient.parseManualPairing("https://example.com/$secret"))
    }

    @Test
    fun `remember normalizes manual pairing codes and tracks per-rom digest base`() {
        val prefs = InMemorySharedPreferences()
        val client = SaveSyncClient(prefs)
        val romSha = "f".repeat(64)
        val saveBytes = byteArrayOf(1, 2, 3, 4, 5)

        assertEquals("", client.savedCode())
        assertEquals("", client.base(canonicalCode, romSha))

        client.remember("gbastudio://$canonicalCode", romSha, saveBytes)
        assertEquals(canonicalCode, client.savedCode())
        assertEquals(SaveSyncClient.digest(saveBytes), client.base("192.168.1.42:43179 $secret", romSha))

        client.clearSavedCode()
        assertEquals("", client.savedCode())
    }

    @Test
    fun `isPortableState verifies mGBA portable state size and header version`() {
        val valid = ByteArray(0x61000)
        ByteBuffer.wrap(valid).order(ByteOrder.LITTLE_ENDIAN).putInt(0x0100000B)
        assertTrue(SaveSyncClient.isPortableState(valid))

        val wrongVersion = valid.copyOf()
        ByteBuffer.wrap(wrongVersion).order(ByteOrder.LITTLE_ENDIAN).putInt(0x01000006)
        assertFalse(SaveSyncClient.isPortableState(wrongVersion))

        assertFalse(SaveSyncClient.isPortableState(ByteArray(16)))
    }
}
