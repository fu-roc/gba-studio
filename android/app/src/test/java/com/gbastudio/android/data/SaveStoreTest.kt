package com.gbastudio.android.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SaveStoreTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val sha = "b".repeat(64)

    private fun store(root: File): SaveStore = SaveStore(StoragePaths(root), sha)

    @Test
    fun `battery round trips through a temp file`() {
        val store = store(temporary.root)
        val data = byteArrayOf(1, 2, 3, 4)
        assertTrue(store.writeBattery(data))
        assertArrayEquals(data, store.readBattery())
        // The temporary file must not survive a successful write.
        assertFalse(File(temporary.root, "saves/" + sha + "/battery.sav.tmp").exists())
    }

    @Test
    fun `second write rotates the previous battery to backup`() {
        val store = store(temporary.root)
        val first = byteArrayOf(1, 1, 1)
        val second = byteArrayOf(2, 2, 2)
        store.writeBattery(first)
        store.writeBattery(second)
        assertArrayEquals(second, store.readBattery())
        assertTrue(store.hasBackup())
        assertArrayEquals(first, File(temporary.root, "saves/" + sha + "/battery.bak").readBytes())
    }

    @Test
    fun `read falls back to the backup when the primary is empty`() {
        val store = store(temporary.root)
        store.writeBattery(byteArrayOf(9, 9))
        store.writeBattery(byteArrayOf(8, 8))
        // Simulate a crash that left a zero-length primary behind.
        File(temporary.root, "saves/" + sha + "/battery.sav").writeBytes(ByteArray(0))
        assertArrayEquals(byteArrayOf(9, 9), store.readBattery())
    }

    @Test
    fun `identical writes and empty primaries leave the good backup intact`() {
        val store = store(temporary.root)
        val first = byteArrayOf(1)
        val second = byteArrayOf(2)
        val backup = StoragePaths(temporary.root).batteryBackupFile(sha)
        assertTrue(store.writeBattery(first))
        assertTrue(store.writeBattery(second))
        assertTrue(store.writeBattery(second))
        assertArrayEquals(first, backup.readBytes())
        StoragePaths(temporary.root).batteryFile(sha).writeBytes(ByteArray(0))
        assertTrue(store.writeBattery(second))
        assertArrayEquals(first, backup.readBytes())
    }

    @Test
    fun `reading with no files at all yields null`() {
        assertNull(store(temporary.root).readBattery())
    }

    @Test
    fun `empty battery is refused rather than written`() {
        assertFalse(store(temporary.root).writeBattery(ByteArray(0)))
    }

    @Test
    fun `state round trips and reports its info`() {
        val store = store(temporary.root)
        val payload = ByteArray(32) { (it * 3).toByte() }
        assertTrue(store.writeState(2, "gba", payload))
        assertArrayEquals(payload, store.readState(2))
        val info = store.stateInfo(2)
        assertNotNull(info)
        assertEquals("gba", info!!.platform)
        assertNull(store.readState(3))
    }

    @Test
    fun `state for another rom is not returned`() {
        val store = store(temporary.root)
        store.writeState(1, "gba", byteArrayOf(1, 2, 3))
        val other = SaveStore(StoragePaths(temporary.root), "c".repeat(64))
        assertNull(other.readState(1))
    }

    @Test
    fun `corrupted state file reads as null instead of throwing`() {
        val store = store(temporary.root)
        store.writeState(1, "gba", byteArrayOf(1, 2, 3))
        File(temporary.root, "saves/" + sha + "/slot-1.state").writeBytes(byteArrayOf(7, 7, 7, 7))
        assertNull(store.readState(1))
        assertNull(store.stateInfo(1))
    }

    @Test
    fun `deleteAll removes every save for the game`() {
        val store = store(temporary.root)
        store.writeBattery(byteArrayOf(1))
        store.writeState(1, "gba", byteArrayOf(2))
        store.deleteAll()
        assertFalse(File(temporary.root, "saves/" + sha).exists())
        assertNull(store.readBattery())
    }
}
