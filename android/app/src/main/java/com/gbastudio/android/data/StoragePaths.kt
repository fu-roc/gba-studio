package com.gbastudio.android.data

import android.content.Context
import java.io.File

/**
 * Every file the app owns lives under the private files directory:
 *
 *   library/roms/<romSha256>.rom
 *   library/incoming/<randomId>.part
 *   saves/<romSha256>/battery.sav
 *   saves/<romSha256>/battery.bak
 *   saves/<romSha256>/slot-1..8.state
 *   saves/<romSha256>/slot-quick.state
 */
class StoragePaths(private val filesDir: File) {

    constructor(context: Context) : this(context.filesDir)

    val libraryDir = File(filesDir, "library")
    val romsDir = File(libraryDir, "roms")
    val incomingDir = File(libraryDir, "incoming")
    val savesDir = File(filesDir, "saves")

    fun romFile(sha: String): File = File(romsDir, "$sha.rom")

    fun saveDir(sha: String): File = File(savesDir, sha)

    fun batteryFile(sha: String): File = File(saveDir(sha), "battery.sav")

    fun batteryBackupFile(sha: String): File = File(saveDir(sha), "battery.bak")

    fun stateFile(sha: String, slot: Int): File = File(saveDir(sha), "slot-$slot.state")

    fun quickStateFile(sha: String): File = File(saveDir(sha), "slot-quick.state")

    fun incomingFile(id: String): File = File(incomingDir, "$id.part")

    fun ensureDirectories() {
        romsDir.mkdirs()
        incomingDir.mkdirs()
        savesDir.mkdirs()
    }

    /** Removes leftovers from an import that was killed before it committed. */
    fun clearIncoming() {
        incomingDir.listFiles()?.forEach { it.delete() }
    }
}
