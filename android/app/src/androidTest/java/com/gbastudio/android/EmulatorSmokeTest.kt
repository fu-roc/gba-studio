package com.gbastudio.android

import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gbastudio.android.data.SavestateContainer
import com.gbastudio.android.data.StoragePaths
import com.gbastudio.android.session.InputMask
import com.gbastudio.android.session.SessionController
import com.gbastudio.android.session.SessionState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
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
    fun playsRomThroughTheNativeStack() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = File(context.filesDir, "test-rom.gba")
        assumeTrue("no test ROM at ${source.absolutePath}", source.isFile)

        val storage = StoragePaths(context)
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
            rom.delete()
            storage.saveDir(sha).deleteRecursively()
        } finally {
            controller.shutdown()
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
