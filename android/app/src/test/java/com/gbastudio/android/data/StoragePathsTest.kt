package com.gbastudio.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StoragePathsTest {

    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `paths follow the documented layout`() {
        val paths = StoragePaths(temporary.root)
        val sha = "d".repeat(64)
        assertEquals(File(temporary.root, "library/roms/" + sha + ".rom"), paths.romFile(sha))
        assertEquals(File(temporary.root, "library/incoming/abc.part"), paths.incomingFile("abc"))
        assertEquals(File(temporary.root, "saves/" + sha + "/battery.sav"), paths.batteryFile(sha))
        assertEquals(File(temporary.root, "saves/" + sha + "/battery.bak"), paths.batteryBackupFile(sha))
        assertEquals(File(temporary.root, "saves/" + sha + "/slot-4.state"), paths.stateFile(sha, 4))
        assertEquals(File(temporary.root, "saves/" + sha + "/slot-quick.state"), paths.quickStateFile(sha))
    }

    @Test
    fun `ensureDirectories creates the three roots`() {
        val paths = StoragePaths(temporary.root)
        paths.ensureDirectories()
        assertTrue(paths.romsDir.isDirectory)
        assertTrue(paths.incomingDir.isDirectory)
        assertTrue(paths.savesDir.isDirectory)
    }

    @Test
    fun `clearIncoming removes partial imports only`() {
        val paths = StoragePaths(temporary.root)
        paths.ensureDirectories()
        val partial = paths.incomingFile("leftover")
        partial.writeBytes(byteArrayOf(1, 2, 3))
        val rom = paths.romFile("e".repeat(64))
        rom.writeBytes(byteArrayOf(4, 5, 6))

        paths.clearIncoming()

        assertFalse(partial.exists())
        assertTrue(rom.exists())
    }
}
