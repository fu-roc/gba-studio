package com.gbastudio.android

import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.util.Base64
import android.view.Surface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.gbastudio.android.data.SavestateContainer
import com.gbastudio.android.data.SaveSyncClient
import com.gbastudio.android.data.StoragePaths
import com.gbastudio.android.session.InputMask
import com.gbastudio.android.session.NativeBridge
import com.gbastudio.android.session.SessionController
import com.gbastudio.android.session.SessionState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Drives a real ROM through the whole native stack on a device: open, attach a
 * Surface, run, render, capture and restore a savestate, then close.
 *
 * The ROM is not part of the repository. Push one before running:
 *
 *   adb push <rom>.gba /data/local/tmp/test-rom.gba
 *   adb shell run-as com.gbastudio.android.emulator \
 *       cp /data/local/tmp/test-rom.gba files/test-rom.gba
 *
 * The test skips itself when that file is absent.
 */
@RunWith(AndroidJUnit4::class)
class EmulatorSmokeTest {

    @Test
    fun identifiesRendersAndPersistsGbAndGbc() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val isolatedFiles = File(context.cacheDir, "gb-${System.nanoTime()}")
        val storage = StoragePaths(isolatedFiles)
        storage.ensureDirectories()
        try {
            val invalid = File(isolatedFiles, "invalid.gba").apply { writeText("Not a ROM") }
            assertEquals(0, NativeBridge.nativeProbeRom(invalid.absolutePath))
            for ((platform, flag, identifier) in listOf(Triple("GB", 0, 2), Triple("GBC", 0xC0, 3))) {
                val bytes = ByteBuffer.allocate(32 * 1024).apply {
                    put(0x100, 0)
                    put(0x101, 0xC3.toByte()) // jp $0150
                    put(0x102, 0x50.toByte())
                    put(0x103, 1)
                    position(0x104)
                    val logo = "CEED6666CC0D000B03730083000C000D0008111F8889000EDCCC6EE6DDDDD999BBBB67636E0EECCCDDDC999FBBB9333E"
                    put(logo.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
                    put(0x143, flag.toByte())
                    put(0x147, 0x03) // MBC1 with RAM and battery.
                    put(0x149, 0x02) // One 8 KiB RAM bank.
                    val checksum = (0x134..0x14C).fold(0) { sum, i -> sum - (get(i).toInt() and 0xFF) - 1 }
                    put(0x14D, checksum.toByte())
                    position(0x150)
                    // Enable RAM, increment its first byte and loop forever.
                    put(byteArrayOf(
                        0x3E, 0x0A, 0xEA.toByte(), 0, 0, 0xFA.toByte(), 0, 0xA0.toByte(),
                        0x3C, 0xEA.toByte(), 0, 0xA0.toByte(), 0x18, 0xFE.toByte(),
                    ))
                }.array()
                val rom = File(isolatedFiles, "$platform.rom").apply { writeBytes(bytes) }
                assertEquals(identifier, NativeBridge.nativeProbeRom(rom.absolutePath))
                val sha = sha256(rom)
                val controller = SessionController(storage)
                var previouslySaved: Int? = null
                repeat(2) {
                    val texture = SurfaceTexture(false)
                    val surface = Surface(texture)
                    val frame = CountDownLatch(1)
                    texture.setDefaultBufferSize(160, 144)
                    texture.setOnFrameAvailableListener { frame.countDown() }
                    try {
                        controller.open(rom.absolutePath, platform, sha, platform)
                        assertEquals(platform, controller.uiState.value.platform)
                        assertEquals(160, controller.uiState.value.width)
                        assertEquals(144, controller.uiState.value.height)
                        controller.attachSurface(surface)
                        controller.setMuted(true)
                        controller.setRunEnabled(true)
                        assertTrue("$platform produced no frame", frame.await(10, TimeUnit.SECONDS))
                        kotlinx.coroutines.delay(500)
                        controller.setRunEnabled(false)
                    } finally {
                        controller.close()
                        surface.release()
                        texture.release()
                    }
                    val battery = storage.batteryFile(sha).readBytes()
                    assertEquals(8192, battery.size)
                    val value = battery[0].toInt() and 0xFF
                    previouslySaved?.let { assertEquals("$platform SRAM on reopen", (it + 1) and 0xFF, value) }
                    previouslySaved = value
                }
            }
        } finally {
            isolatedFiles.deleteRecursively()
        }
        Unit
    }

    @Test
    fun batteryImportedFromRawFileIsUsedByGameAndWrittenBack() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val isolatedFiles = File(context.cacheDir, "battery-${System.nanoTime()}")
        val storage = StoragePaths(isolatedFiles)
        storage.ensureDirectories()
        val fixture = File(isolatedFiles, "sram-test.gba").apply { writeBytes(sramIncrementRom()) }
        val sha = sha256(fixture)
        val rom = fixture.copyTo(storage.romFile(sha))
        val controller = SessionController(storage)
        try {
            // Start from a raw 32 KiB battery file. The ROM increments its first byte.
            val seed = ByteArray(32768) { 0xFF.toByte() }.apply { this[0] = 42 }
            assertTrue(controller.importBatteryFor(sha, seed))
            assertArrayEquals(seed, controller.readBatteryFor(sha))
            repeat(2) { index ->
                val texture = SurfaceTexture(false)
                val surface = Surface(texture)
                val firstFrame = CountDownLatch(1)
                texture.setOnFrameAvailableListener { firstFrame.countDown() }
                try {
                    controller.open(rom.absolutePath, "SRAM test", sha, "GBA")
                    assertEquals(SessionState.PAUSED, controller.uiState.value.state)
                    controller.attachSurface(surface)
                    controller.setMuted(true)
                    controller.setRunEnabled(true)
                    assertTrue("SRAM test run $index produced no frame", firstFrame.await(10, TimeUnit.SECONDS))
                    if (index == 0) {
                        val blockedTemp = File(storage.saveDir(sha), "battery.bak.tmp").apply { mkdir() }
                        val marker = File(blockedTemp, "blocked").apply { writeText("test") }
                        assertFalse(controller.closeForPlayer())
                        assertEquals(SessionState.PAUSED, controller.uiState.value.state)
                        assertArrayEquals(seed, storage.batteryFile(sha).readBytes())
                        assertTrue(marker.delete())
                        assertTrue(blockedTemp.delete())
                        assertTrue(controller.closeForPlayer())
                    } else {
                        controller.setRunEnabled(false)
                    }
                    assertEquals(43 + index, storage.batteryFile(sha).readBytes()[0].toInt())
                } finally {
                    controller.close()
                    surface.release()
                    texture.release()
                }
                assertEquals(43 + index, controller.readBatteryFor(sha)?.get(0)?.toInt())
                assertEquals(42 + index, storage.batteryBackupFile(sha).readBytes()[0].toInt())
            }
        } finally {
            controller.close()
            isolatedFiles.deleteRecursively()
        }
    }

    private fun sramIncrementRom(): ByteArray {
        val rom = ByteBuffer.allocate(32 * 1024).order(ByteOrder.LITTLE_ENDIAN)
        rom.putInt(0, 0xEA00002E.toInt()) // Entry branches to 0xC0.
        rom.put(0xB2, 0x96.toByte())
        rom.position(0xC0)
        rom.putInt(0xE59F0010.toInt()) // ldr r0, [pc, #16]
        rom.putInt(0xE5D01000.toInt()) // ldrb r1, [r0]
        rom.putInt(0xE2811001.toInt()) // add r1, r1, #1
        rom.putInt(0xE5C01000.toInt()) // strb r1, [r0]
        rom.putInt(0xEAFFFFFE.toInt()) // b .
        rom.putInt(0)
        rom.putInt(0x0E000000) // Cartridge SRAM base.
        return rom.array()
    }

    @Test
    fun transfersBatterySaveWithWindows() = runBlocking {
        val arguments = InstrumentationRegistry.getArguments()
        val image = arguments.getString("syncQr")
        var code = arguments.getString("syncCode").orEmpty()
        val direction = arguments.getString("syncDirection")
        assumeTrue("requires the Windows sync test server", image != null || code.isNotBlank())
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val client = SaveSyncClient(context)
        if (image != null) {
            val png = Base64.decode(image, Base64.DEFAULT)
            val bitmap = BitmapFactory.decodeByteArray(png, 0, png.size)
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            bitmap.recycle()
            val payload = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels))))
            assertEquals(null, client.readQr("https://example.com"))
            assertEquals(null, client.readQr("gba-studio-sync/2/desktop/10.0.2.2"))
            val scanned = requireNotNull(client.readQr(payload.text))
            assertEquals(direction == "desktop", scanned.toComputer)
            code = scanned.code
        }
        val isolatedFiles = File(context.cacheDir, "sync-${System.nanoTime()}")
        val storage = StoragePaths(isolatedFiles)
        storage.ensureDirectories()
        val rom = sramIncrementRom()
        val sha = SaveSyncClient.digest(rom)
        storage.romFile(sha).writeBytes(rom)
        val controller = SessionController(storage)
        val seed = ByteArray(32768) { 0xFF.toByte() }.apply { this[0] = 42 }
        val next = seed.copyOf().apply { this[0] = 43 }
        try {
            if (direction == "phone") {
                assertEquals("different-rom", client.request(code, "0".repeat(64), "download").status)
                val received = client.request(code, sha, "download")
                assertEquals("ok", received.status)
                assertArrayEquals(seed, received.data)
                assertTrue(controller.importBatteryFor(sha, next))
                assertFalse(controller.importBatteryFor(sha, seed) { false })
                assertTrue(controller.importBatteryFor(sha, seed) { it?.contentEquals(next) == true })
                assertArrayEquals(seed, controller.readBatteryFor(sha))
                assertArrayEquals(next, storage.batteryBackupFile(sha).readBytes())
                assertEquals("ok", client.request(code, sha, "done", seed).status)
            } else {
                assertTrue(controller.importBatteryFor(sha, next))
                val bytes = controller.readBatteryFor(sha)
                assertArrayEquals(next, bytes)
                assertEquals("ok", client.request(code, sha, "upload", bytes).status)
            }
        } finally {
            controller.close()
            isolatedFiles.deleteRecursively()
        }
    }

    @Test
    fun restoresInstantSlotAcrossWindowsAndAndroid() = runBlocking {
        val arguments = InstrumentationRegistry.getArguments()
        val code = arguments.getString("syncCode").orEmpty()
        val direction = arguments.getString("syncDirection")
        assumeTrue("requires the Windows sync test server", code.isNotBlank())
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val isolated = File(context.cacheDir, "state-sync-${System.nanoTime()}")
        val storage = StoragePaths(isolated).also { it.ensureDirectories() }
        val rom = ByteBuffer.allocate(32768).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0, 0xEA00002E.toInt())
            put(0xB2, 0x96.toByte())
            position(0xC0)
            intArrayOf(0xE59F000C.toInt(), 0xE3A0105A.toInt(), 0xE5C01000.toInt(),
                0xEAFFFFFE.toInt(), 0, 0x02000000).forEach { putInt(it) }
        }.array()
        val sha = SaveSyncClient.digest(rom)
        val file = storage.romFile(sha).apply { writeBytes(rom) }
        val controller = SessionController(storage)
        val client = SaveSyncClient(context)
        val texture = SurfaceTexture(false)
        val surface = Surface(texture)
        try {
            controller.open(file.absolutePath, "Cross-platform fixture", sha, "GBA")
            assertEquals(SessionState.PAUSED, controller.uiState.value.state)
            if (direction == "phone") {
                assertEquals("wrong-direction", client.request(code, sha, "download").status)
                val response = client.request(code, sha, "download", state = true)
                assertEquals("ok", response.status)
                val bytes = requireNotNull(response.data)
                assertEquals(0x3C, bytes[0x21000].toInt())
                assertTrue(controller.saveState(8))
                val previous = controller.stateForSync(sha, 8)
                assertFalse(controller.installSyncedState(sha, 8, bytes, null))
                assertTrue(controller.installSyncedState(sha, 8, bytes, previous))
                assertTrue(File(storage.saveDir(sha), "slot-8.state.sync.bak").isFile)
                assertTrue(controller.loadState(8))
                assertTrue(controller.saveState(7))
                assertEquals(0x3C, controller.stateForSync(sha, 7)?.get(0x21000)?.toInt())
                assertEquals("ok", client.request(code, sha, "done", bytes, state = true).status)
            } else {
                val frame = CountDownLatch(1)
                texture.setDefaultBufferSize(240, 160)
                texture.setOnFrameAvailableListener { frame.countDown() }
                controller.attachSurface(surface)
                controller.setMuted(true)
                controller.setRunEnabled(true)
                assertTrue("No GBA frame", frame.await(10, TimeUnit.SECONDS))
                controller.setRunEnabled(false)
                assertTrue(controller.saveState(8))
                val bytes = requireNotNull(controller.stateForSync(sha, 8))
                assertEquals(0x5A, bytes[0x21000].toInt())
                assertEquals("ok", client.request(code, sha, "upload", bytes, state = true).status)
            }
        } finally {
            controller.close()
            surface.release()
            texture.release()
            isolated.deleteRecursively()
        }
    }

    @Test
    fun playsRomThroughTheNativeStack() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = File(context.filesDir, "test-rom.gba")
        assumeTrue("no test ROM at ${source.absolutePath}", source.isFile)

        val isolatedFiles = File(context.cacheDir, "smoke-${System.nanoTime()}")
        val storage = StoragePaths(isolatedFiles)
        storage.ensureDirectories()
        val sha = sha256(source)
        val rom = storage.romFile(sha)
        source.copyTo(rom, overwrite = true)

        val controller = SessionController(storage)
        try {
            runBlocking {
                controller.open(rom.absolutePath, "Test ROM", sha, "GBA")
            }
            val opened = controller.uiState.value
            assertEquals("open failed: ${opened.error}", SessionState.PAUSED, opened.state)
            assertEquals("GBA", opened.platform)
            assertEquals(240, opened.width)
            assertEquals(160, opened.height)

            // The single-argument form takes a GL texture name, which this test does not
            // own, so the detached constructor is used instead.
            val texture = SurfaceTexture(false)
            val surface = Surface(texture)
            val frames = AtomicInteger(0)
            val firstFrame = CountDownLatch(1)
            texture.setOnFrameAvailableListener {
                frames.incrementAndGet()
                firstFrame.countDown()
            }

            runBlocking {
                controller.attachSurface(surface)
                controller.setAudioFocus(true)
                controller.setRunEnabled(true)
            }

            assertTrue(
                "no frame reached the surface within 15 s",
                firstFrame.await(15, TimeUnit.SECONDS),
            )
            assertEquals(SessionState.RUNNING, controller.uiState.value.state)

            runBlocking {
                controller.setSpeed(2)
                controller.setMuted(true)
                controller.setTouchMask(InputMask.START)
            }
            Thread.sleep(500)
            runBlocking { controller.setTouchMask(0) }

            val saved = runBlocking { controller.saveState(1) }
            assertTrue("saveState failed", saved)
            val info = runBlocking { controller.stateInfo(1) }
            assertNotNull("savestate info missing", info)
            assertEquals("GBA", info!!.platform)

            val restored = runBlocking { controller.loadState(1) }
            assertTrue("loadState failed", restored)

            val container = SavestateContainer.parse(storage.stateFile(sha, 1).readBytes())
            assertNotNull("savestate container did not parse", container)
            assertEquals(sha, container!!.romSha256)
            assertEquals(sha, controller.uiState.value.romSha256)

            runBlocking { controller.setRunEnabled(false) }
            assertEquals(SessionState.PAUSED, controller.uiState.value.state)

            runBlocking {
                controller.detachSurface(surface)
                controller.close()
            }
            assertEquals(SessionState.IDLE, controller.uiState.value.state)
            assertTrue("savestate vanished on close", storage.stateFile(sha, 1).isFile)

            texture.release()
            surface.release()
        } finally {
            controller.shutdown()
            isolatedFiles.deleteRecursively()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
