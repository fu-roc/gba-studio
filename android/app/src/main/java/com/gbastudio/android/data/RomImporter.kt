package com.gbastudio.android.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import com.gbastudio.android.session.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Result of a single ROM import attempt. */
sealed interface ImportResult {
    data class Imported(val sha256: String, val displayName: String, val alreadyPresent: Boolean) : ImportResult
    data object Cancelled : ImportResult
    data class Rejected(val reason: ImportFailure) : ImportResult
    data class Failed(val message: String) : ImportResult
}

enum class ImportFailure { UNSUPPORTED_EXTENSION, TOO_LARGE, NOT_ENOUGH_SPACE, UNREADABLE }

/**
 * Streams a SAF URI into the private library while hashing it, then commits the
 * file atomically. The hash is computed over the exact ROM bytes, so it is
 * stable across renames and re-imports.
 */
class RomImporter(
    private val context: Context,
    private val paths: StoragePaths,
    private val dao: GameDao,
) {
    companion object {
        const val MAX_ROM_BYTES = 32L * 1024L * 1024L
        private val ALLOWED_EXTENSIONS = setOf("gba", "gb", "gbc")
    }

    suspend fun import(uri: Uri): ImportResult = withContext(Dispatchers.IO) { importFromProvider(uri) }

    private suspend fun importFromProvider(uri: Uri): ImportResult {
        val displayName = queryDisplayName(uri) ?: "rom"
        val extension = displayName.substringAfterLast('.', "").lowercase()
        if (extension !in ALLOWED_EXTENSIONS) {
            return ImportResult.Rejected(ImportFailure.UNSUPPORTED_EXTENSION)
        }
        val declaredSize = querySize(uri)
        if (declaredSize != null && declaredSize > MAX_ROM_BYTES) {
            return ImportResult.Rejected(ImportFailure.TOO_LARGE)
        }
        // The space check has to run after the directories exist: File.usableSpace
        // reports 0 for a path that is not there yet, which on a fresh install
        // reads as a full disk.
        paths.ensureDirectories()
        if (declaredSize != null && paths.incomingDir.usableSpace < declaredSize * 2) {
            return ImportResult.Rejected(ImportFailure.NOT_ENOUGH_SPACE)
        }
        val temp = paths.incomingFile(UUID.randomUUID().toString())
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        try {
            val input: InputStream = context.contentResolver.openInputStream(uri)
                ?: return ImportResult.Rejected(ImportFailure.UNREADABLE)
            input.use { source ->
                temp.outputStream().use { sink ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = source.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_ROM_BYTES) {
                            temp.delete()
                            return ImportResult.Rejected(ImportFailure.TOO_LARGE)
                        }
                        digest.update(buffer, 0, read)
                        sink.write(buffer, 0, read)
                    }
                    sink.flush()
                    sink.fd.sync()
                }
            }
        } catch (e: SecurityException) {
            temp.delete()
            return ImportResult.Rejected(ImportFailure.UNREADABLE)
        } catch (e: Exception) {
            temp.delete()
            return ImportResult.Failed(e.message ?: "read failed")
        }
        if (total == 0L) {
            temp.delete()
            return ImportResult.Rejected(ImportFailure.UNREADABLE)
        }

        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        val target = paths.romFile(sha)
        if (dao.find(sha) != null && target.exists()) {
            temp.delete()
            return ImportResult.Imported(sha, displayName, alreadyPresent = true)
        }
        val platform = when (NativeBridge.nativeProbeRom(temp.absolutePath)) {
            1 -> "GBA"
            2 -> "GB"
            3 -> "GBC"
            else -> {
                temp.delete()
                return ImportResult.Rejected(ImportFailure.UNREADABLE)
            }
        }
        try {
            Files.move(temp.toPath(), target.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: java.io.IOException) {
            temp.delete()
            return ImportResult.Failed(e.message ?: "ROM import failed")
        }
        dao.insert(
            GameEntity(
                romSha256 = sha,
                displayName = displayName,
                platform = platform,
                extension = extension,
                sizeBytes = total,
                importedAt = System.currentTimeMillis(),
            ),
        )
        return ImportResult.Imported(sha, displayName, alreadyPresent = false)
    }

    private fun queryDisplayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index < 0) null else cursor.getString(index)
            }

    private fun querySize(uri: Uri): Long? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (index < 0 || cursor.isNull(index)) null else cursor.getLong(index)
            }
}
