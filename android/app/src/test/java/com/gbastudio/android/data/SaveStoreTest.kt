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
        val paths = StoragePaths(temporary.root)
        store.writeBattery(byteArrayOf(1))
        store.writeState(1, "gba", byteArrayOf(2))
        store.writeQuickState("gba", byteArrayOf(3))
        File(paths.saveDir(sha), "slot-quick.state.tmp").writeBytes(byteArrayOf(4))
        store.deleteAll()
        assertFalse(File(temporary.root, "saves/" + sha).exists())
        assertNull(store.readBattery())
        assertNull(store.readQuickState())
        assertNull(store.quickStateInfo())
    }

    @Test
    fun `quick state round trips through atomic write and reports info`() {
        val store = store(temporary.root)
        val payload = ByteArray(48) { (it * 5).toByte() }
        assertTrue(store.writeQuickState("GBA", payload))
        assertArrayEquals(payload, store.readQuickState())
        val info = store.quickStateInfo()
        assertNotNull(info)
        assertEquals("GBA", info!!.platform)
        assertFalse(File(temporary.root, "saves/" + sha + "/slot-quick.state.tmp").exists())
    }

    @Test
    fun `quick state enforces rom isolation and core build id`() {
        val paths = StoragePaths(temporary.root)
        val store = SaveStore(paths, sha)
        val payload = byteArrayOf(10, 20, 30, 40)
        assertTrue(store.writeQuickState("GBA", payload, coreBuildId = "core-v1"))
        assertArrayEquals(payload, store.readQuickState(expectedCoreBuildId = "core-v1"))
        assertNull(store.readQuickState(expectedCoreBuildId = "core-v2"))

        // Copy quick state into another game's directory: ROM SHA guard must reject it.
        val otherSha = "c".repeat(64)
        paths.saveDir(otherSha).mkdirs()
        paths.quickStateFile(sha).copyTo(paths.quickStateFile(otherSha), overwrite = true)
        val otherStore = SaveStore(paths, otherSha)
        assertNull(otherStore.readQuickState(expectedCoreBuildId = "core-v1"))
    }

    @Test
    fun `corrupted quick state reads as null instead of throwing`() {
        val store = store(temporary.root)
        store.writeQuickState("GBA", byteArrayOf(1, 2, 3))
        StoragePaths(temporary.root).quickStateFile(sha).writeBytes(byteArrayOf(0, 1, 2, 3))
        assertNull(store.readQuickState())
        assertNull(store.quickStateInfo())
    }

    @Test
    fun `gameSaveSummary reports battery fallback, valid slots, and quick state`() {
        val paths = StoragePaths(temporary.root)
        val emptySummary = SaveStore.gameSaveSummary(paths, sha)
        assertFalse(emptySummary.hasBatterySave)
        assertNull(emptySummary.batteryModifiedAt)
        assertEquals(0, emptySummary.stateCount)
        assertFalse(emptySummary.hasQuickState)

        val store = SaveStore(paths, sha)
        assertTrue(store.writeBattery(byteArrayOf(1, 2, 3)))
        assertTrue(store.writeState(1, "GBA", byteArrayOf(10, 11)))
        assertTrue(store.writeState(5, "GBA", byteArrayOf(12, 13)))
        // Write a corrupt state into slot 3; it must not be counted.
        paths.stateFile(sha, 3).writeBytes(byteArrayOf(9, 9, 9, 9))
        assertTrue(store.writeQuickState("GBA", byteArrayOf(21, 22)))

        val fullSummary = store.gameSaveSummary()
        assertTrue(fullSummary.hasBatterySave)
        assertNotNull(fullSummary.batteryModifiedAt)
        assertEquals(2, fullSummary.stateCount)
        assertTrue(fullSummary.hasQuickState)

        // Backup fallback when primary battery is zero-length.
        assertTrue(store.writeBattery(byteArrayOf(4, 5, 6)))
        paths.batteryFile(sha).writeBytes(ByteArray(0))
        val fallbackSummary = SaveStore.gameSaveSummary(paths, sha)
        assertTrue(fallbackSummary.hasBatterySave)
        assertNotNull(fallbackSummary.batteryModifiedAt)
    }

    @Test
    fun `storageSummary totals roms and saves across games`() {
        val paths = StoragePaths(temporary.root)
        assertEquals(StorageSummary(0L, 0L, 0), SaveStore.storageSummary(paths))

        paths.ensureDirectories()
        val sha1 = "a".repeat(64)
        val sha2 = "d".repeat(64)
        paths.romFile(sha1).writeBytes(ByteArray(1024))
        paths.romFile(sha2).writeBytes(ByteArray(2048))
        val store1 = SaveStore(paths, sha1)
        val store2 = SaveStore(paths, sha2)
        assertTrue(store1.writeBattery(ByteArray(512) { 1 }))
        assertTrue(store2.writeQuickState("GBA", ByteArray(64) { 2 }))

        val summary = SaveStore.storageSummary(paths)
        assertEquals(2, summary.romCount)
        assertEquals(3072L, summary.romBytes)
        val expectedSaveBytes = paths.batteryFile(sha1).length() + paths.quickStateFile(sha2).length()
        assertEquals(expectedSaveBytes, summary.saveBytes)
    }
}
