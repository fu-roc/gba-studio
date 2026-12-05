package com.gbastudio.android.data

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Battery and savestate files for one game.
 *
 * Battery writes go to a sibling temporary file, are fsynced and then atomically
 * renamed over the primary, with the previous primary kept as battery.bak.
 */
class SaveStore(private val paths: StoragePaths, private val sha: String) {

    fun readBattery(): ByteArray? {
        return readBatteryFile(paths.batteryFile(sha)) ?: readBatteryFile(paths.batteryBackupFile(sha))
    }

    private fun readBatteryFile(file: File): ByteArray? = runCatching {
        if (file.length() !in 1L..MAX_BATTERY_BYTES.toLong()) null
        else file.inputStream().use(::readBatteryBytes)
    }.getOrNull()

    fun hasBackup(): Boolean = paths.batteryBackupFile(sha).exists()

    @Synchronized
    fun writeBattery(bytes: ByteArray): Boolean {
        if (bytes.size !in 1..MAX_BATTERY_BYTES) return false
        paths.saveDir(sha).mkdirs()
        val primary = paths.batteryFile(sha)
        val temp = File(primary.parentFile, "battery.sav.tmp")
        return try {
            val previous = readBatteryFile(primary)
            if (previous != null && previous.contentEquals(bytes)) return true
            if (previous != null) {
                val backup = paths.batteryBackupFile(sha)
                if (!writeAtomically(backup, previous)) return false
            }
            writeAtomically(primary, bytes)
        } catch (e: Exception) {
            temp.delete()
            false
        }
    }

    fun readState(slot: Int): ByteArray? {
        val file = paths.stateFile(sha, slot)
        if (!file.exists()) return null
        return try {
            val container = SavestateContainer.parse(file.readBytes())
            if (container == null || container.romSha256 != sha) null else container.payload
        } catch (e: Exception) {
            null
        }
    }

    fun stateInfo(slot: Int): SavestateInfo? {
        val file = paths.stateFile(sha, slot)
        if (!file.exists()) return null
        return try {
            SavestateContainer.info(file.readBytes())
        } catch (e: Exception) {
            null
        }
    }

    @Synchronized
    fun writeState(slot: Int, platform: String, payload: ByteArray): Boolean {
        paths.saveDir(sha).mkdirs()
        val target = paths.stateFile(sha, slot)
        val bytes = SavestateContainer.build(
            romSha256 = sha,
            platform = platform,
            payload = payload,
            coreBuildId = SavestateContainer.currentCoreBuildId(),
        )
        return writeAtomically(target, bytes)
    }

    fun replaceSyncedState(slot: Int, payload: ByteArray): Boolean {
        val target = paths.stateFile(sha, slot)
        if (target.exists() && !writeAtomically(File(target.parentFile, "${target.name}.sync.bak"), target.readBytes())) {
            return false
        }
        return writeState(slot, "GBA", payload)
    }

    private fun writeAtomically(target: File, bytes: ByteArray): Boolean {
        val temp = File(target.parentFile, "${target.name}.tmp")
        return try {
            FileOutputStream(temp).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
            Files.move(
                temp.toPath(), target.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE,
            )
            true
        } catch (e: Exception) {
            temp.delete()
            false
        }
    }

    fun deleteAll() {
        paths.saveDir(sha).deleteRecursively()
    }

    companion object {
        const val MAX_BATTERY_BYTES = 256 * 1024
        val gbaBatterySizes = setOf(512, 8192, 32768, 65536, 131072)

        fun readBatteryBytes(input: InputStream): ByteArray? {
            val buffer = ByteArray(MAX_BATTERY_BYTES + 1)
            var length = 0
            while (length < buffer.size) {
                val count = input.read(buffer, length, buffer.size - length)
                if (count <= 0) break
                length += count
            }
            return if (length in 1..MAX_BATTERY_BYTES) buffer.copyOf(length) else null
        }
    }
}

data class SavestateInfo(val savedAtEpochMs: Long, val platform: String)

/**
 * Savestate container v1:
 *   4 bytes  ASCII "GBAS"
 *   4 bytes  little-endian JSON header length
 *   N bytes  UTF-8 JSON header
 *   M bytes  native payload
 */
object SavestateContainer {
    private const val MAGIC = "GBAS"
    private const val MAX_HEADER = 16 * 1024

    @Volatile
    private var buildId: String = "unknown"

    fun currentCoreBuildId(): String = buildId

    fun setCoreBuildId(value: String) {
        buildId = value
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun build(romSha256: String, platform: String, payload: ByteArray, coreBuildId: String): ByteArray {
        val header = buildString {
            append("{")
            append("\"formatVersion\":1,")
            append("\"coreBuildId\":\"").append(coreBuildId).append("\",")
            append("\"romSha256\":\"").append(romSha256).append("\",")
            append("\"platform\":\"").append(platform).append("\",")
            append("\"savedAtEpochMs\":").append(System.currentTimeMillis()).append(",")
            append("\"payloadLength\":").append(payload.size).append(",")
            append("\"payloadSha256\":\"").append(sha256Hex(payload)).append("\"")
            append("}")
        }.toByteArray(Charsets.UTF_8)
        val out = ByteBuffer.allocate(8 + header.size + payload.size).order(ByteOrder.LITTLE_ENDIAN)
        out.put(MAGIC.toByteArray(Charsets.US_ASCII))
        out.putInt(header.size)
        out.put(header)
        out.put(payload)
        return out.array()
    }

    data class Parsed(val romSha256: String, val platform: String, val payload: ByteArray)

    fun parse(bytes: ByteArray): Parsed? {
        val header = headerOf(bytes) ?: return null
        val romSha = field(header, "romSha256") ?: return null
        val platform = field(header, "platform") ?: return null
        val payloadLength = field(header, "payloadLength")?.toIntOrNull() ?: return null
        if (field(header, "formatVersion") != "1") return null
        val sourceCore = field(header, "coreBuildId")
        val currentCore = currentCoreBuildId()
        val legacyCore = sourceCore == "mGBA-0.10.5+gba-studio-android-1" &&
            currentCore == "mGBA-0.11-134f589+gba-studio-android-1" && platform in setOf("GBA", "GB", "GBC")
        if (sourceCore != currentCore && !legacyCore) return null
        val expected = field(header, "payloadSha256") ?: return null
        val offset = 8 + headerLength(bytes)!!
        if (payloadLength <= 0 || payloadLength != bytes.size - offset) return null
        val payload = bytes.copyOfRange(offset, bytes.size)
        if (sha256Hex(payload) != expected) return null
        return Parsed(romSha, platform, payload)
    }

    fun info(bytes: ByteArray): SavestateInfo? {
        val header = headerOf(bytes) ?: return null
        val savedAt = field(header, "savedAtEpochMs")?.toLongOrNull() ?: return null
        val platform = field(header, "platform") ?: return null
        return SavestateInfo(savedAt, platform)
    }

    private fun headerLength(bytes: ByteArray): Int? {
        if (bytes.size < 8) return null
        if (String(bytes, 0, 4, Charsets.US_ASCII) != MAGIC) return null
        val length = ByteBuffer.wrap(bytes, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        if (length <= 0 || length > MAX_HEADER || 8 + length > bytes.size) return null
        return length
    }

    private fun headerOf(bytes: ByteArray): String? {
        val length = headerLength(bytes) ?: return null
        return String(bytes, 8, length, Charsets.UTF_8)
    }

    /** Minimal JSON field reader: the header is a flat object of scalars. */
    private fun field(json: String, name: String): String? {
        val key = "\"" + name + "\":"
        val start = json.indexOf(key)
        if (start < 0) return null
        var index = start + key.length
        while (index < json.length && json[index] == ' ') index++
        if (index >= json.length) return null
        return if (json[index] == '"') {
            val end = json.indexOf('"', index + 1)
            if (end < 0) null else json.substring(index + 1, end)
        } else {
            var end = index
            while (end < json.length && json[end] != ',' && json[end] != '}') end++
            json.substring(index, end).trim()
        }
    }
}
